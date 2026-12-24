package fr.killian.djparties.client.ui;

import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.client.ClientState;
import fr.killian.djparties.client.audio.ClientTurntables;
import fr.killian.djparties.client.audio.MixSession;
import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.dj.MixPatch;
import fr.killian.djparties.dsp.DeckVoice;
import fr.killian.djparties.menu.TurntableMenu;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import fr.killian.djparties.storage.TrackInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

/**
 * Ecran de la platine : deux pistes, table de mixage au centre, bibliotheque de la cle en bas. Grille virtuelle 1920 x 1080.
 * Tout se manipule a la souris : glisser les faders et les potards (molette = pas fins, double-clic = remise a zero),
 * tourner la main sur un plateau pour scratcher, cliquer les repères, glisser un son de la bibliotheque sur une piste.
 */
public class TurntableScreen extends AbstractContainerScreen<TurntableMenu> {
    // ---- grille
    private static final int DECK_W = 650, DECK_Y = 100, DECK_H = 660;
    private static final int[] DECK_X = {30, 1240};
    private static final int MIX_X = 700, MIX_W = 520;
    private static final int LIB_Y = 780;
    private static final int[] DECK_COLOR = {0xFFF43F5E, 0xFF60A5FA};
    private static final double REV_SECONDS = 1.8;        // un tour de plateau = 1,8 s de son (33 tours/min)
    private static final int[] LOOP_BEATS = {1, 2, 4, 8, 16, 32};

    private interface DragHandler {
        void onDrag(double vx, double vy);

        default void onEnd() {}
    }

    private record Hit(int x, int y, int w, int h, Runnable press, Supplier<DragHandler> drag, DoubleConsumer wheel, Object id) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final VirtualLayout layout = new VirtualLayout();
    private final List<Hit> hits = new ArrayList<>();
    private final MixState ui = new MixState();
    private MixState baseline=new MixState();
    private record Pending(long sequence,MixPatch patch){}
    private final java.util.ArrayDeque<Pending> pending=new java.util.ArrayDeque<>();
    private long sequence;
    private int operators;
    private boolean authoritative;
    private MixSession session;
    private final boolean[] cue = new boolean[2];
    private boolean adopted;
    private int frames;
    private boolean dirty;
    private long lastSent;
    private double mx, my;
    private DragHandler drag;
    private Object lastPressId;
    private long lastPressAt;
    private Object hoverId;
    private Object activeId;

    private final double[] shownPos = new double[2];
    private final long[] seekGuardUntil = new long[2];
    private final float[] vu = new float[2];
    private final double[] jogAccum = new double[2];
    private final double[] jogLastAngle = new double[2];
    private final boolean[] jogging = new boolean[2];
    private long lastFrameNanos = System.nanoTime();

    private int libScroll;
    private String selectedPlaylist = "";
    private TextField librarySearch;
    private final fr.killian.djparties.client.audio.MidiInput midi=new fr.killian.djparties.client.audio.MidiInput();
    private int librarySort;
    private static final String[] LIB_SORTS = {"ORDER", "TITLE", "BPM", "TIME"};
    private TrackInfo libDragTrack;
    private double libDragX, libDragY, libPressX, libPressY;

    private boolean autoMix;
    private int autoFadeSeconds = 8;
    private boolean autoProMode;
    private boolean dualWave;
    private final fr.killian.djparties.client.audio.DjKeys keys=new fr.killian.djparties.client.audio.DjKeys();
    private final int[] padMode = new int[2];
    private final boolean[] slip = new boolean[2], cdj = new boolean[2];
    private final long[] slipStart = new long[2], slipPosition = new long[2], loopIn={-1,-1};
    private final boolean[] roll = new boolean[2];
    private static final String[] PAD_MODES={"HOT CUE","BEAT JUMP","ROLL","SAMPLER","LOOP FX"};
    private static final double[] ROLL_BEATS={0.25,0.5,1,2,4,8,16,32};
    private static final int[] JUMP_BEATS={-16,-8,-4,-1,1,4,8,16};
    private static final String[] SAMPLE_NAMES={"KICK","SNARE","CLAP","HAT","CHIME","BEEP","RISE","DROP"};
    private static final String[] LOOP_FX_NAMES={"IN","OUT","HALF","DOUBLE","EXIT","SHIFT","FX TIME","ECHO"};
    private float headphoneMix = 1f, headphoneLevel = 0.8f;
    private static final String[] FX_LABELS = {"FX OFF", "GATE", "REPEAT", "NOISE", "COMB"};
    private long autoMixStart;
    private float autoFrom, autoTo;
    private int autoOutgoing;

    public TurntableScreen(TurntableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        super.init();
        librarySearch = new TextField(80, "Search...");
        keys.load();
        ModNetwork.CHANNEL.sendToServer(new Packets.RequestLibrary());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    @Override
    public void onClose(){
        if(roll[0])endRoll(0);if(roll[1])endRoll(1);
        if(jogging[0]){ui.a.scratch=false;jogging[0]=false;}
        if(jogging[1]){ui.b.scratch=false;jogging[1]=false;}
        pushNow();super.onClose();
    }

    @Override
    public void removed() {
        super.removed();
        midi.close();
        if(roll[0]||roll[1]){endRoll(0);endRoll(1);pushNow();}
        if (jogging[0] || jogging[1]) {
            if(jogging[0])ui.a.scratch=false;if(jogging[1])ui.b.scratch=false;
            pushNow();
        }
        if (session != null) {
            session.demote();
        }
        cue[0] = cue[1] = false;
    }

    // ------------------------------------------------------------------ cycle d'une image

    private void adoptOrStart() {
        if (adopted) {
            return;
        }
        frames++;
        MixSession existing = ClientTurntables.get(menu.pos());
        if (existing != null && !existing.isLocal()) {
            ui.copyFrom(existing.core().state());
            for (int i = 0; i < 2; i++) {
                ui.deck(i).seekSerial /= 64;
            }
            startLocal();   // reprend la session qui joue deja (voir MixSession.promote)
        } else if (frames > 30) {
            startLocal();
        }
    }

    private void startLocal() {
        session = ClientTurntables.local(menu.pos());
        adopted = true;
        baseline=ui.copy();
        dirty = false;
        for (int i = 0; i < 2; i++) {
            if (ui.deck(i).hasTrack()) {
                ModNetwork.CHANNEL.sendToServer(new Packets.RequestWave(ui.deck(i).trackId));
            }
        }
    }

    /** Reconcile an authoritative snapshot with unacknowledged and not-yet-sent local gestures. */
    public boolean receiveSync(Packets.MixSync message){
        if(!menu.pos().equals(message.pos()))return false;
        MixState incoming=message.state();
        if(!adopted){ui.copyFrom(incoming);startLocal();}
        MixPatch unsent=MixPatch.between(baseline,ui);
        if(!authoritative||!java.util.Objects.equals(ui.usbId,incoming.usbId)||incoming.autoPlay){
            pending.clear();unsent=MixPatch.between(incoming,incoming);autoMix=false;
        }
        authoritative=true;operators=message.operators();sequence=Math.max(sequence,message.acknowledged());
        while(!pending.isEmpty()&&pending.peekFirst().sequence()<=message.acknowledged())pending.removeFirst();
        MixState merged=incoming.copy();
        for(Pending p:pending)p.patch().applyTo(merged);
        baseline=merged.copy();unsent.applyTo(merged);
        for(int i=0;i<2;i++)if(!ui.deck(i).trackId.equals(merged.deck(i).trackId)){
            jogging[i]=false;roll[i]=false;slipStart[i]=0;loopIn[i]=-1;shownPos[i]=merged.deck(i).positionMs;
            if(merged.deck(i).hasTrack())ModNetwork.CHANNEL.sendToServer(new Packets.RequestWave(merged.deck(i).trackId));
        }
        // Do not replace the deck objects: active mouse handlers capture their identity.
        ui.copyFrom(merged);dirty=!unsent.empty();
        session.update(ui,pending.isEmpty()&&unsent.empty());
        return true;
    }

    /** Read-only snapshot for UI/debug integrations. */
    public MixState displayState(){return ui.copy();}
    public int displayedOperators(){return operators;}

    private void step() {
        long nowN = System.nanoTime();
        double dt = Math.min(0.1, (nowN - lastFrameNanos) / 1e9);
        lastFrameNanos = nowN;
        long now = System.currentTimeMillis();
        adoptOrStart();
        if (session == null) {
            return;
        }
        processMidi();
        if (ui.autoPlay) {
            for (int i = 0; i < 2; i++) {
                var voice = session.core().voice(i);
                shownPos[i] = voice.hasAudio() ? voice.positionMs() : ui.deck(i).positionMs;
                vu[i] = voice.peak();
            }
            dirty = false;
            session.tick();
            return;
        }
        if(!authoritative)return;
        for (int i = 0; i < 2; i++) {
            DeckState d = ui.deck(i);
            DeckVoice voice = session.core().voice(i);
            // la lecture reelle est celle du mixeur
            if (d.hasTrack() && voice.hasAudio() && voice.loadedId().equals(d.trackId) && now > seekGuardUntil[i]) {
                d.positionMs = voice.positionMs();
            }
            if (voice.pollEnded() && d.playing && !d.loop) {
                d.playing = false;
                d.positionMs = d.durationMs;
                dirty = true;
            }
            double real = d.positionMs;
            shownPos[i] += (d.playing ? dt * 1000 * d.tempo : 0);
            shownPos[i] += (real - shownPos[i]) * Math.min(1, dt * 14);
            if (Math.abs(real - shownPos[i]) > 400 || !d.playing && !d.scratch) {
                shownPos[i] = real;
            }
            vu[i] = Math.max(vu[i] - (float) dt * 1.6f, voice.peak() * Math.min(1f, (float) Math.max(0.05, ui.master)));
            if (jogging[i]) {
                double trackSeconds = jogAccum[i] / (2 * Math.PI) * REV_SECONDS;
                double rate = dt > 0 ? trackSeconds / dt : 0;
                jogAccum[i] = 0;
                d.scratchRate = (float) (d.scratchRate * 0.5 + rate * 0.5);
                d.scratch = true;
                dirty = true;
            }
        }
        if (autoMix) {
            double t = (now - autoMixStart) / 8000.0;
            if (t >= 1) {
                ui.crossfader = autoTo;
                autoMix = false;
                DeckState out = ui.deck(autoOutgoing);
                out.playing = false;
            } else {
                double e = t * t * (3 - 2 * t);
                ui.crossfader = (float) (autoFrom + (autoTo - autoFrom) * e);
            }
            dirty = true;
        }
        if (dirty) {
            session.update(ui, false);
        }
        session.tick();
        if (dirty && now - lastSent > 90) {
            pushNow();
        }
    }

    private void processMidi(){
        if(ui.autoPlay)return;
        for(int count=0;count<64;count++){
            var c=midi.poll();if(c==null)return;
            int deck=c.channel()%2;DeckState d=ui.deck(deck);float v=c.value()/127f;int k=c.number();
            if(c.note()){
                if(midi.bound("play",k))togglePlay(deck);
                else if(midi.bound("sync",k))sync(deck);
                else for(int i=0;i<8;i++)if(midi.bound("pad"+(i+1),k)){
                    long[] cues=lib()==null?null:lib().cues().get(d.trackId);long cue=cues==null||i>=cues.length?-1:cues[i];
                    pad(deck,i,cue);if(padMode[deck]==2)endRoll(deck);
                }
            }else{
                if(midi.bound("crossfader",k)){ui.crossfader=v*2-1;autoMix=false;}
                else if(midi.bound("master",k))ui.master=v;
                else if(midi.bound("gain",k))d.gain=v;
                else if(midi.bound("tempo",k))d.tempo=DeckState.TEMPO_MIN+v*(DeckState.TEMPO_MAX-DeckState.TEMPO_MIN);
                else if(midi.bound("low",k))d.low=2*v-1;
                else if(midi.bound("mid",k))d.mid=2*v-1;
                else if(midi.bound("high",k))d.high=2*v-1;
                else if(midi.bound("filter",k))d.filter=2*v-1;
                else if(midi.bound("fx",k))d.fxAmount=v;
                else continue;
                touch();
            }
        }
    }

    private void pushNow() {
        if(!authoritative||ui.usbId==null||ui.autoPlay)return;
        MixPatch patch=MixPatch.between(baseline,ui);
        if(patch.empty()){dirty=false;return;}
        if(pending.size()>=64)return; // backpressure while a server is lagging
        dirty=false;lastSent=System.currentTimeMillis();
        long next=++sequence;pending.addLast(new Pending(next,patch));baseline=ui.copy();
        ModNetwork.CHANNEL.sendToServer(new Packets.MixUpdate(menu.containerId,next,patch));
    }

    private void touch() {
        dirty = true;
    }

    // ------------------------------------------------------------------ dessin

    @Override
    public void render(GuiGraphics g, int smx, int smy, float partialTick) {
        layout.update(width, height);
        if (System.currentTimeMillis() < movedUntil) {
            smx = (int) movedX;
            smy = (int) movedY;
        }
        mx = layout.toVirtualX(smx);
        my = layout.toVirtualY(smy);
        step();
        hits.clear();
        hoverId = null;

        g.fill(0, 0, width, height, Ui.BG);
        layout.push(g);
        drawTopBar(g);
        drawDeck(g, 0);
        drawDeck(g, 1);
        drawMixer(g);
        drawLibrary(g);
        drawDragGhost(g);
        layout.pop(g);
    }

    private ClientState.Library lib() {
        return ClientState.library;
    }

    private List<TrackInfo> tracks() {
        return lib() == null ? List.of() : lib().tracks();
    }

    private TrackInfo trackOf(String id) {
        for (TrackInfo t : tracks()) {
            if (t.id().equals(id)) {
                return t;
            }
        }
        return null;
    }

    private static String t(String key, Object... args) {
        return I18n.get(key, args);
    }

    private void drawTopBar(GuiGraphics g) {
        Ui.vgrad(g, 0, 0, Ui.W, 80, 0xFF202C39, ConsoleSkin.BASE);
        Ui.rect(g, 0, 80, Ui.W, 2, Ui.LINE);
        Ui.rect(g, 40, 22, 12, 36, Ui.ACCENT);
        Ui.text(g, "DJParties", 68, 9, 40, ConsoleSkin.INK);
        Ui.text(g,t("djparties.dj.operators")+": "+operators,335,25,26,ConsoleSkin.MUTED);
        Ui.text(g, t("djparties.ui.performance") + " / " + t("djparties.dj.subtitle"), 68, 49, 18, ConsoleSkin.MUTED);
        // Portee du son
        Ui.text(g, t("djparties.dj.range"), 640, 12, 22, Ui.MUTED);
        hSlider(g, "radius", 640, 44, 330, (ui.radius - MixState.RADIUS_MIN) / (float) (MixState.RADIUS_MAX - MixState.RADIUS_MIN), Ui.ACCENT,
                v -> {
                    ui.radius = Math.round(MixState.RADIUS_MIN + v * (MixState.RADIUS_MAX - MixState.RADIUS_MIN));
                    touch();
                });
        Ui.text(g, t("djparties.dj.range_value", ui.radius), 985, 30, 27, Ui.TEXT);
        button(g,1100,14,112,52,"DUAL",0xFF2B3345,true,dualWave,()->dualWave=!dualWave);
        // Volume general
        Ui.text(g, t("djparties.dj.master"), 1230, 12, 22, Ui.MUTED);
        hSlider(g, "master", 1230, 44, 230, ui.master, Ui.GOOD, v -> {
            ui.master = v;
            touch();
        });
        Ui.text(g, Math.round(ui.master * 100) + "%", 1480, 30, 30, Ui.TEXT);
        button(g, 1620, 14, 260, 52, t("djparties.computer.eject"), 0xFF3B2430, true, false,
                () -> ModNetwork.CHANNEL.sendToServer(new Packets.EjectUsb()));
    }

    private void drawDeck(GuiGraphics g, int i) {
        int x = DECK_X[i], y = DECK_Y;
        DeckState d = ui.deck(i);
        int color = DECK_COLOR[i];
        TrackInfo info = trackOf(d.trackId);
        DeckVoice voice = session == null ? null : session.core().voice(i);
        boolean ready = voice != null && voice.hasAudio() && voice.loadedId().equals(d.trackId);

        ConsoleSkin.backplate(g, x, y, DECK_W, DECK_H, color);
        ConsoleSkin.key(g, x + 20, y + 16, 56, 56, color, true, d.playing, false);
        Ui.textCentered(g, i == 0 ? "A" : "B", x + 48, y + 22, 44, 0xFF0B0D12);
        if (!d.hasTrack()) {
            Ui.text(g, t("djparties.dj.empty_deck"), x + 96, y + 26, 30, Ui.MUTED);
        } else {
            Ui.text(g, Ui.fit(info != null ? info.title() : "...", 32, 342), x + 96, y + 10, 32, ConsoleSkin.INK);
            long pos = Math.round(shownPos[i]);
            String time = Ui.time(pos) + "  /  -" + Ui.time(Math.max(0, d.durationMs - pos));
            Ui.text(g, ready ? time : t("djparties.dj.loading"), x + 96, y + 50, 26, ready ? Ui.MUTED : Ui.ACCENT);
            double bpm = d.bpm * d.tempo;
            Ui.textRight(g, d.bpm > 0 ? String.format(Locale.ROOT, "%.1f BPM", bpm) : "-- BPM", x + DECK_W - 20, y + 10, 34, Ui.TEXT);
            Ui.textRight(g, String.format(Locale.ROOT, "%+.1f%%", (d.tempo - 1) * 100), x + DECK_W - 20, y + 50, 26, color);
        }
        // formes d'onde
        byte[] wave = d.hasTrack() ? ClientState.WAVES.get(d.trackId) : null;
        long[] cues = d.hasTrack() && lib() != null ? lib().cues().get(d.trackId) : null;
        drawZoomWave(g, x + 20, y + 94, 610, 92, wave, cues, d, shownPos[i], color);
        drawOverview(g, x + 20, y + 192, 610, 26, wave, cues, d, shownPos[i], color);
        if (d.hasTrack()) {
            hits.add(new Hit(x + 20, y + 192, 610, 26, null, () -> overviewDrag(i, x + 20, 610), null, "ov" + i));
        }

        // plateau
        float cx = x + 330, cy = y + 375, r = 134;
        drawVinyl(g, cx, cy, r, color, shownPos[i], d);
        hits.add(new Hit((int) (cx - r), (int) (cy - r), (int) (2 * r), (int) (2 * r), null, () -> startJog(i, cx, cy), dy -> nudge(i, dy), "jog" + i));

        // boutons de gauche
        boolean canPlay = d.hasTrack() && ready;
        button(g, x + 20, y + 240, 110, 86, "", d.playing ? color : 0xFF1F7A5A, canPlay, d.playing, () -> togglePlay(i));
        int iconColor = canPlay ? 0xFFFFFFFF : 0xFF5A6072;
        if (d.playing) {
            Ui.rect(g, x + 54, y + 262, 14, 42, iconColor);
            Ui.rect(g, x + 82, y + 262, 14, 42, iconColor);
        } else {
            Ui.triangle(g, x + 56, y + 260, x + 56, y + 309, x + 100, y + 284, iconColor);
        }
        Ui.textCentered(g, d.playing ? t("djparties.dj.pause") : t("djparties.dj.play"), x + 75, y + 330, 22, ConsoleSkin.MUTED);
        DeckState other = ui.deck(1 - i);
        button(g, x + 20, y + 358, 110, 40, "SYNC", 0xFF2B3345, d.hasTrack() && d.bpm > 0 && other.hasTrack() && other.bpm > 0, false, () -> sync(i));
        Ui.text(g, t("djparties.dj.loop"), x + 20, y + 401, 20, ConsoleSkin.MUTED);
        for (int k = 0; k < LOOP_BEATS.length; k++) {
            int bx = x + 20 + (k % 2) * 58, by = y + 421 + (k / 2) * 36;
            int beats = LOOP_BEATS[k];
            boolean active = d.loop && Math.abs((d.loopEndMs - d.loopStartMs) - loopLengthMs(d, beats)) < 30;
            button(g, bx, by, 52, 32, Integer.toString(beats), 0xFF2B3345, canPlay, active, () -> toggleLoop(i, beats));
        }
        button(g, x + 20, y + 532, 110, 34, d.quantize ? "Q ON" : "Q OFF", 0xFF2B3345, canPlay, d.quantize, () -> {
            d.quantize = !d.quantize; touch();
        });

        // fader de tempo
        int fx = x + 586, fy = y + 250, fh = 248;
        Ui.text(g, "TEMPO", fx - 38, y + 222, 20, Ui.MUTED);
        Ui.textCentered(g,"B:"+d.brakeMs+"ms",fx-105,y+224,16,Ui.MUTED);
        float tv = (d.tempo - DeckState.TEMPO_MIN) / (DeckState.TEMPO_MAX - DeckState.TEMPO_MIN);
        vFader(g, "tempo" + i, fx, fy, fh, tv, color, true, v -> {
            d.tempo = DeckState.TEMPO_MIN + v * (DeckState.TEMPO_MAX - DeckState.TEMPO_MIN);
            if (Math.abs(d.tempo - 1) < 0.004) {
                d.tempo = 1;
            }
            touch();
        }, 0.5f);

        button(g, x + 510, y + 532, 120, 34, "KEY LOCK", 0xFF2B3345, canPlay, d.keyLock, () -> {
            d.keyLock = !d.keyLock; touch();
        });
        button(g,x+148,y+532,132,34,PAD_MODES[padMode[i]],0xFF2B3345,true,padMode[i]!=0,()->padMode[i]=(padMode[i]+1)%PAD_MODES.length);
        button(g,x+286,y+532,90,34,"SLIP",0xFF2B3345,canPlay,slip[i],()->slip[i]=!slip[i]);
        button(g,x+382,y+532,120,34,cdj[i]?"CDJ":"VINYL",0xFF2B3345,canPlay,cdj[i],()->cdj[i]=!cdj[i]);
        // reperes
        for (int s = 0; s < 8; s++) {
            int px = x + 20 + (s % 4) * 153, py = y + 575 + (s / 4) * 39;
            int slot = s;
            long cue = cues == null || s >= cues.length ? -1 : cues[s];
            boolean set = cue >= 0 && ready;
            int base = Ui.mix(0xFF151922, Ui.CUE_COLORS[s], set ? 0.6f : 0.12f);
            String label = switch(padMode[i]){
                case 1 -> (JUMP_BEATS[s]>0?"+":"")+JUMP_BEATS[s];
                case 2 -> ROLL_BEATS[s]<1?Double.toString(ROLL_BEATS[s]):Integer.toString((int)ROLL_BEATS[s]);
                case 3 -> SAMPLE_NAMES[s];
                case 4 -> s==6?"FX "+d.fxBeats:s==7?"E "+d.echoBeats:LOOP_FX_NAMES[s];
                default -> (s+1)+(set?" "+Ui.time(cue):" +");
            };
            boolean enabled=padMode[i]==3||canPlay;
            button(g,px,py,146,34,label,base,enabled,set&&padMode[i]==0,()->pad(i,slot,cue));
            if(padMode[i]==2&&enabled)hits.add(new Hit(px,py,146,34,null,()->{
                startRoll(i,ROLL_BEATS[slot]);
                return new DragHandler(){public void onDrag(double a,double b){} public void onEnd(){endRoll(i);}};
            },null,"roll"+i+":"+slot));
        }
    }

    private long loopLengthMs(DeckState d, double beats) {
        double bpm = d.bpm > 0 ? d.bpm : 120;
        return Math.round(beats * 60000.0 / bpm);
    }

    private void drawZoomWave(GuiGraphics g, int x, int y, int w, int h, byte[] wave, long[] cues, DeckState d, double pos, int color) {
        ConsoleSkin.well(g, x, y, w, h);
        Ui.rect(g,x+3,y+h/2,w-6,1,0xFF35465A);
        if (wave == null || wave.length == 0 || !d.hasTrack()) {
            Ui.textCentered(g,d.hasTrack()?t("djparties.dj.loading"):t("djparties.dj.empty_deck"),x+w/2,y+33,24,ConsoleSkin.MUTED);
            return;
        }
        double span = 14000;
        Ui.RectBatch batch = new Ui.RectBatch();
        int bar = 3;
        int center = y + h / 2;
        for (int px = 0; px < w; px += bar) {
            double ms = pos + (px + bar / 2.0 - w / 2.0) / w * span;
            int bin = (int) Math.floor(ms / 100.0);
            if (bin < 0 || bin >= wave.length) {
                continue;
            }
            int peak = wave[bin] & 0xFF;
            byte[] bands=ClientState.BANDS.get(d.trackId);
            int spectral=color;
            if(bands!=null&&3*bin+2<bands.length){
                int red=bands[3*bin]&255,green=bands[3*bin+1]&255,blue=bands[3*bin+2]&255;
                float norm=225f/Math.max(1,Math.max(red,Math.max(green,blue)));
                spectral=Ui.mix(0xFF000000|((int)(red*norm)<<16)|((int)(green*norm)<<8)|(int)(blue*norm),color,0.22f);
            }
            float half = Math.max(1, peak * (h / 2f - 4) / 255f);
            boolean played = ms < pos;
            batch.add(x + px, center - half, bar - 1, half * 2, played ? Ui.withAlpha(spectral,255) : Ui.withAlpha(Ui.mix(spectral,0xFF0B0D12,0.35f),255));
        }
        batch.draw(g);
        if(dualWave){
            int otherIndex=d==ui.a?1:0; DeckState other=ui.deck(otherIndex);
            byte[] second=ClientState.WAVES.get(other.trackId);
            if(second!=null&&other.hasTrack()){
                int otherColor=Ui.withAlpha(DECK_COLOR[otherIndex],160);
                for(int px=0;px<w;px+=4){
                    double offset=(px-w/2.0)/w*span*other.tempo/Math.max(0.01,d.tempo);
                    int bin=(int)Math.floor((shownPos[otherIndex]+offset)/100.0);
                    if(bin<0||bin>=second.length)continue;
                    float h2=Math.max(1,(second[bin]&255)*(h/2f-4)/255f);
                    Ui.rect(g,x+px,center-(int)h2,3,2,otherColor);Ui.rect(g,x+px,center+(int)h2,3,2,otherColor);
                }
            }
        }
        double period = fr.killian.djparties.dj.BeatGrid.period(d.bpm);
        if (period > 0) {
            long first = fr.killian.djparties.dj.BeatGrid.index(Math.round(pos - span / 2), d.bpm, d.beatOffsetMs);
            for (long beat = first; beat < first + span / period + 2; beat++) {
                double ms = d.beatOffsetMs + beat * period;
                int px = (int) Math.round((ms - pos) / span * w + w / 2.0);
                if (ms >= 0 && px >= 0 && px < w) Ui.rect(g, x + px, y, beat % 4 == 0 ? 2 : 1, h, beat % 4 == 0 ? 0x99FFFFFF : 0x44FFFFFF);
            }
        }
        if (d.loop) {
            double a = (d.loopStartMs - pos) / span * w + w / 2.0, b = (d.loopEndMs - pos) / span * w + w / 2.0;
            int la = (int) Math.max(0, a), lb = (int) Math.min(w, b);
            if (lb > la) {
                Ui.rect(g, x + la, y, lb - la, h, Ui.withAlpha(Ui.GOOD, 60));
                Ui.rect(g, x + la, y, 3, h, Ui.GOOD);
                Ui.rect(g, x + lb - 3, y, 3, h, Ui.GOOD);
            }
        }
        if (cues != null) {
            for (int s = 0; s < Math.min(cues.length, 8); s++) {
                if (cues[s] >= 0) {
                    double px = (cues[s] - pos) / span * w + w / 2.0;
                    if (px >= 0 && px < w) {
                        Ui.rect(g, x + (int) px - 1, y, 3, h, Ui.CUE_COLORS[s]);
                        Ui.rect(g, x + (int) px - 1, y, 22, 20, Ui.CUE_COLORS[s]);
                        Ui.textCentered(g, Integer.toString(s + 1), x + (int) px + 10, y - 1, 20, 0xFF0B0D12);
                    }
                }
            }
        }
        Ui.rect(g, x + w / 2 - 1, y - 4, 3, h + 8, 0xFFFFFFFF);
    }

    private void drawOverview(GuiGraphics g, int x, int y, int w, int h, byte[] wave, long[] cues, DeckState d, double pos, int color) {
        Ui.rect(g, x, y, w, h, 0xFF0B0D12);
        if (!d.hasTrack() || d.durationMs <= 0) {
            return;
        }
        if (wave != null && wave.length > 0) {
            Ui.RectBatch batch = new Ui.RectBatch();
            int cols = w / 3;
            for (int c = 0; c < cols; c++) {
                int from = (int) ((long) c * wave.length / cols), to = Math.max(from + 1, (int) ((long) (c + 1) * wave.length / cols));
                int peak = 0;
                for (int k = from; k < Math.min(to, wave.length); k++) {
                    peak = Math.max(peak, wave[k] & 0xFF);
                }
                float half = Math.max(1, peak * (h / 2f - 2) / 255f);
                boolean played = (double) c / cols < pos / d.durationMs;
                batch.add(x + c * 3, y + h / 2f - half, 2, half * 2, played ? color : Ui.mix(color, 0xFF0B0D12, 0.6f));
            }
            batch.draw(g);
        }
        if (cues != null) {
            for (int s = 0; s < Math.min(cues.length, 8); s++) {
                if (cues[s] >= 0) {
                    Ui.rect(g, x + (int) (cues[s] * w / d.durationMs) - 1, y, 3, h, Ui.CUE_COLORS[s]);
                }
            }
        }
        Ui.rect(g, x + (int) (pos * w / d.durationMs) - 1, y - 3, 3, h + 6, 0xFFFFFFFF);
    }

    private void drawVinyl(GuiGraphics g, float cx, float cy, float r, int color, double posMs, DeckState d) {
        double angle = posMs / 1000.0 / REV_SECONDS * 2 * Math.PI;
        Ui.disc(g, cx, cy, r + 12, 0xFF06090F);
        Ui.ring(g,cx,cy,r+8,r+12,0xFF43566B);
        Ui.ring(g, cx, cy, r + 4, r + 10, Ui.withAlpha(color, d.playing ? 230 : 110));
        Ui.disc(g, cx, cy, r, 0xFF171F2A);
        Ui.RectBatch ticks=new Ui.RectBatch();
        for(int tick=0;tick<48;tick++){double a=tick*Math.PI/24;float size=tick%4==0?4:2;
            ticks.add(cx+(float)Math.cos(a)*(r-5)-size/2,cy+(float)Math.sin(a)*(r-5)-size/2,size,size,tick%4==0?0xFF8293A6:0xFF344354);}
        ticks.draw(g);
        for (int k = 0; k < 9; k++) {
            float rr = r - 12 - k * 15;
            if (rr > 62) {
                Ui.ring(g, cx, cy, rr, rr + 1.6f, 0xFF1E222B);
            }
        }
        // reflets qui tournent avec le plateau
        for (int k = 0; k < 2; k++) {
            double a0 = angle + k * Math.PI;
            Ui.arc(g, cx, cy, 64, r - 6, a0 - 0.22, a0 + 0.22, 0x22FFFFFF);
        }
        Ui.disc(g, cx, cy, 62, 0xFF0C121B);
        Ui.ring(g,cx,cy,57,61,color);
        Ui.disc(g, cx, cy, 52, 0xFF172431);
        Ui.textCentered(g,t(d.playing?"djparties.ui.playing":d.hasTrack()?"djparties.ui.ready":"djparties.ui.empty"),Math.round(cx),Math.round(cy)-30,20,color);
        Ui.textCentered(g,Ui.time(Math.round(posMs)),Math.round(cx),Math.round(cy)+18,20,ConsoleSkin.INK);
        Ui.disc(g, cx, cy, 7, 0xFFE8EAF0);
        // repere de rotation
        float mxp = cx + (float) Math.cos(angle) * (r - 22), myp = cy + (float) Math.sin(angle) * (r - 22);
        Ui.disc(g, mxp, myp, 7, 0xFFFFFFFF);
        Ui.line(g, (int) (cx + Math.cos(angle) * 73), (int) (cy + Math.sin(angle) * 73), (int) (cx + Math.cos(angle) * 92), (int) (cy + Math.sin(angle) * 92), 4, 0xFFE8EAF0);
        if (d.scratch) {
            Ui.ring(g, cx, cy, r - 3, r + 1, 0xFFFFFFFF);
        }
    }

    private void drawMixer(GuiGraphics g) {
        ConsoleSkin.backplate(g, MIX_X, DECK_Y, MIX_W, DECK_H, Ui.ACCENT);
        int[] stripX = {MIX_X + 10, MIX_X + MIX_W - 10 - 235};
        for (int i = 0; i < 2; i++) {
            int xs = stripX[i];
            DeckState d = ui.deck(i);
            int color = DECK_COLOR[i];
            ConsoleSkin.well(g, xs, DECK_Y + 10, 235, 540);
            Ui.textCentered(g, "CHANNEL " + (i == 0 ? "A" : "B"), xs + 117, DECK_Y + 16, 27, color);
            int c1 = xs + 70, c2 = xs + 170;
            if (session != null) {
                session.core().setCue(i, cue[i]);
            }
            final int deckIndex = i;
            button(g, xs + 20, DECK_Y + 52, 195, 38, t("djparties.dj.cue"), 0xFF2B3345, true, cue[i], () -> cue[deckIndex] = !cue[deckIndex]);
            int[] rows = {DECK_Y + 132, DECK_Y + 218, DECK_Y + 304, DECK_Y + 390};
            knob(g, "hi" + i, c1, rows[0], 25, "HI", d.high, -1, 1, 0, v -> {
                d.high = v;
                touch();
            }, 0xFFEF4444);
            knob(g, "mid" + i, c1, rows[1], 25, "MID", d.mid, -1, 1, 0, v -> {
                d.mid = v;
                touch();
            }, 0xFFF59E0B);
            knob(g, "low" + i, c1, rows[2], 25, "LOW", d.low, -1, 1, 0, v -> {
                d.low = v;
                touch();
            }, 0xFF3B82F6);
            knob(g, "filter" + i, c1, rows[3], 25, "FILTER", d.filter, -1, 1, 0, v -> {
                d.filter = v;
                touch();
            }, 0xFFA78BFA);
            knob(g, "echo" + i, c2, rows[0], 25, "ECHO", d.echo, 0, 1, 0, v -> {
                d.echo = v;
                touch();
            }, 0xFF22D3EE);
            knob(g, "reverb" + i, c2, rows[1], 25, "REVERB", d.reverb, 0, 1, 0, v -> {
                d.reverb = v;
                touch();
            }, 0xFF34D399);
            knob(g, "flanger" + i, c2, rows[2], 25, "FLANGER", d.flanger, 0, 1, 0, v -> {
                d.flanger = v;
                touch();
            }, 0xFFF472B6);
            // Trim independent du fader de voie.
            knob(g, "trim" + i, xs + 170, DECK_Y + 390, 25, "TRIM", d.trim, 0, 2, 1, v -> {
                d.trim = v; touch();
            }, 0xFFFACC15);
            button(g, xs + 8, DECK_Y + 451, 110, 30, FX_LABELS[d.fxMode], 0xFF2B3345, true, d.fxMode != 0,
                    () -> { d.fxMode = (d.fxMode + 1) % FX_LABELS.length; touch(); });
            hSlider(g, "fxAmount" + i, xs + 20, DECK_Y + 500, 94, padMode[i]==3?d.sampleLevel:d.fxAmount, color,
                    v -> { if(padMode[deckIndex]==3)d.sampleLevel=v;else d.fxAmount=v; touch(); });
            // fader de voie + vu-metre
            vFader(g, "gain" + i, xs + 150, DECK_Y + 455, 85, d.gain, color, false, v -> {
                d.gain = v;
                touch();
            }, 0.8f);
            drawVu(g, xs + 205, DECK_Y + 440, 18, 100, vu[i]);
        }
        if (session != null) {
            session.core().setHeadphones(headphoneMix, headphoneLevel);
            drawVu(g, MIX_X + 250, DECK_Y + 95, 18, 245, session.core().masterPeak());
        }
        // crossfader
        Ui.text(g, "A", MIX_X + 40, DECK_Y + 620, 30, DECK_COLOR[0]);
        Ui.text(g, "B", MIX_X + MIX_W - 62, DECK_Y + 620, 30, DECK_COLOR[1]);
        hFaderCross(g, MIX_X + 90, DECK_Y + 635, MIX_W - 180);
        Ui.text(g, "HP", MIX_X + 20, DECK_Y + 554, 20, Ui.MUTED);
        hSlider(g, "hpLevel", MIX_X + 25, DECK_Y + 580, 88, headphoneLevel, 0xFF60A5FA, v -> headphoneLevel = v);
        Ui.text(g, "CUE/MIX", MIX_X + 395, DECK_Y + 554, 20, Ui.MUTED);
        hSlider(g, "hpMix", MIX_X + 407, DECK_Y + 580, 88, headphoneMix, 0xFF60A5FA, v -> headphoneMix = v);
        boolean canAuto = ui.a.hasTrack() && ui.b.hasTrack() && !ui.autoPlay;
        button(g, MIX_X + 130, DECK_Y + 558, 124, 44, "MIX", 0xFF0E7490,
                canAuto && !autoMix, autoMix, this::startAutoMix);
        button(g, MIX_X + 258, DECK_Y + 558, 132, 44, ui.autoPlay ? "SET STOP" : autoProMode ? "AUTO DJ PRO" : "SET AUTO", 0xFF0E7490,
                lib() != null && !lib().tracks().isEmpty(), ui.autoPlay, () ->
                        ModNetwork.CHANNEL.sendToServer(new Packets.AutoPlay(!ui.autoPlay, autoFadeSeconds, selectedPlaylist,autoProMode)));
        button(g,MIX_X+135,DECK_Y+606,120,24,ui.autoPlay?(ui.autoPro?"MODE PRO":"MODE AUTO"):(autoProMode?"MODE PRO":"MODE AUTO"),
                0xFF222836,!ui.autoPlay,ui.autoPlay?ui.autoPro:autoProMode,()->autoProMode=!autoProMode);
        button(g, MIX_X + 265, DECK_Y + 606, 108, 24, "FADE " + autoFadeSeconds + "s", 0xFF222836,
                !ui.autoPlay, false, () -> autoFadeSeconds = autoFadeSeconds == 4 ? 8 : autoFadeSeconds == 8 ? 16 : 4);
    }

    private void drawVu(GuiGraphics g, int x, int y, int w, int h, float level) {
        Ui.rect(g, x, y, w, h, 0xFF07080A);
        int seg = 12;
        Ui.RectBatch batch = new Ui.RectBatch();
        for (int k = 0; k < seg; k++) {
            boolean lit = level * 1.05f > (k + 0.5f) / seg;
            int base = k < 8 ? 0xFF34D399 : k < 10 ? 0xFFF59E0B : 0xFFF43F5E;
            batch.add(x + 2, y + h - (k + 1) * (h / (float) seg) + 2, w - 4, h / (float) seg - 3, lit ? base : Ui.mix(base, 0xFF07080A, 0.85f));
        }
        batch.draw(g);
    }

    private void drawLibrary(GuiGraphics g) {
        ConsoleSkin.backplate(g, 30, LIB_Y, 1860, 275, Ui.ACCENT);
        Ui.text(g, t("djparties.dj.library"), 60, LIB_Y + 8, 28, ConsoleSkin.INK);
        Ui.rrect(g, 440, LIB_Y + 5, 360, 42, 6, 0xFF0B0D12);
        librarySearch.render(g, 440, LIB_Y + 5, 360, 42, 25);
        button(g, 820, LIB_Y + 5, 160, 42, LIB_SORTS[librarySort], 0xFF222836, true, false,
                () -> { librarySort = (librarySort + 1) % 4; libScroll = 0; });
        button(g, 1000, LIB_Y + 5, 420, 42, selectedPlaylist.isBlank() ? "ALL TRACKS" : Ui.fit(selectedPlaylist, 26, 390),
                0xFF0E7490, lib() != null, false, () -> { selectedPlaylist = LibraryFilter.next(selectedPlaylist, lib().playlists()); libScroll = 0; });
        button(g,1440,LIB_Y+5,400,42,Ui.fit(midi.label(),26,370),0xFF2B3345,true,midi.active(),midi::next);
        if(ui.autoPlay)Ui.text(g,Ui.fit((ui.autoPro?"PRO "+ui.autoStatus+" / ":"")+"NEXT: "+ui.nextTitle+" ("+ui.queuedTracks+")",18,350),60,LIB_Y+32,18,Ui.ACCENT);
        List<TrackInfo> list = LibraryFilter.filter(tracks(), lib() == null || selectedPlaylist.isBlank() ? null :
                lib().playlists().getOrDefault(selectedPlaylist, List.of()), librarySearch.value(), librarySort);
        if (list.isEmpty()) {
            Ui.textCentered(g, t("djparties.dj.library_empty"), 960, LIB_Y + 120, 30, Ui.MUTED);
            return;
        }
        int visible = 5;
        libScroll = Math.max(0, Math.min(libScroll, Math.max(0, list.size() - visible)));
        for (int k = 0; k < visible && libScroll + k < list.size(); k++) {
            TrackInfo tr = list.get(libScroll + k);
            int cx = 70 + k * 350, cy = LIB_Y + 56;
            boolean hover = inside(cx, cy, 330, 200);
            ConsoleSkin.backplate(g,cx,cy,330,200,hover?Ui.ACCENT:ConsoleSkin.EDGE);
            Ui.text(g, Ui.fit(tr.title(), 27, 220), cx + 16, cy + 12, 27, ConsoleSkin.INK);
            Ui.text(g, Ui.time(tr.durationMs()) + (tr.musicalKey().isBlank()?"":"  "+tr.musicalKey()) + "  ·  " + (tr.bpm() > 0 ? String.format(Locale.ROOT, "%.0f BPM", tr.bpm()) : "-- BPM"), cx + 16, cy + 54, 24, Ui.MUTED);
            for (int dk = 0; dk < 2; dk++) {
                if (ui.deck(dk).trackId.equals(tr.id())) {
                    Ui.rrect(g, cx + 280 - dk * 36, cy + 14, 30, 30, 6, DECK_COLOR[dk]);
                    Ui.textCentered(g, dk == 0 ? "A" : "B", cx + 295 - dk * 36, cy + 14, 24, 0xFF0B0D12);
                }
            }
            Ui.text(g, t("djparties.ui.drag_deck"), cx+16,cy+88,20,ConsoleSkin.MUTED);
            for (int dk = 0; dk < 2; dk++) {
                int deck = dk;
                button(g, cx + 14 + dk * 160, cy + 120, 142, 62, t("djparties.dj.load", dk == 0 ? "A" : "B"), Ui.mix(0xFF181C26, DECK_COLOR[dk], 0.45f), true, false, () -> loadTrack(deck, tr));
            }
            hits.add(new Hit(cx, cy, 330, 110, null, () -> startLibDrag(tr), null, "card" + k));
        }
        button(g, 34, LIB_Y + 120, 32, 100, "<", 0xFF222836, libScroll > 0, false, () -> libScroll--);
        button(g, 1854, LIB_Y + 120, 32, 100, ">", 0xFF222836, libScroll + visible < list.size(), false, () -> libScroll++);
    }

    private void drawDragGhost(GuiGraphics g) {
        if (libDragTrack == null) {
            return;
        }
        int x = (int) libDragX - 150, y = (int) libDragY - 30;
        Ui.rrect(g, x, y, 300, 60, 10, Ui.withAlpha(Ui.ACCENT, 220));
        Ui.text(g, Ui.fit(libDragTrack.title(), 28, 270), x + 14, y + 14, 28, 0xFF0B0D12);
        for (int i = 0; i < 2; i++) {
            if (insideDeck(i, libDragX, libDragY)) {
                Ui.border(g, DECK_X[i], DECK_Y, DECK_W, DECK_H, 4, DECK_COLOR[i]);
            }
        }
    }

    // ------------------------------------------------------------------ composants

    private boolean inside(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void button(GuiGraphics g, int x, int y, int w, int h, String label, int base, boolean enabled, boolean active, Runnable action) {
        if (w <= 0 || h <= 0) {
            return;
        }
        boolean hover = enabled && inside(x, y, w, h);
        ConsoleSkin.key(g,x,y,w,h,base,enabled,active,hover);
        int size = h >= 100 ? 52 : h < 40 ? 24 : 28;
        while(size>16 && Ui.textWidth(label,size)>w-10)size--;
        Ui.textCentered(g, label, x + w / 2, y + (h - size) / 2 - (h >= 100 ? 4 : 0), size, enabled ? ConsoleSkin.foreground(base) : 0xFF8190A0);
        if (enabled && action != null) {
            hits.add(new Hit(x, y, w, h, action, null, null, label + x + "," + y));
        }
    }

    private void hSlider(GuiGraphics g, String id, int x, int y, int w, float value, int color, Consumer<Float> setter) {
        Ui.rrect(g, x, y + 8, w, 10, 5, 0xFF07080A);
        Ui.rrect(g, x, y + 8, Math.max(10, (int) (w * value)), 10, 5, color);
        int kx = x + (int) (w * value);
        Ui.rrect(g, kx - 12, y, 24, 26, 6, 0xFFE8EAF0);
        hits.add(new Hit(x - 14, y - 8, w + 28, 42, null, () -> (vx, vy) -> setter.accept((float) Math.max(0, Math.min(1, (vx - x) / w))), null, id));
        if (inside(x - 14, y - 8, w + 28, 42)) {
            hoverId = id;
        }
    }

    private void hFaderCross(GuiGraphics g, int x, int y, int w) {
        Ui.rrect(g, x, y - 5, w, 10, 5, 0xFF07080A);
        for (int k = 0; k <= 8; k++) {
            Ui.rect(g, x + k * w / 8, y + 12, 2, k % 4 == 0 ? 14 : 8, Ui.LINE);
        }
        float v = (ui.crossfader + 1) / 2;
        int kx = x + (int) (w * v);
        ConsoleSkin.key(g,kx-26,y-22,52,44,0xFFBAC6D0,true,false,inside(x-30,y-30,w+60,60));
        Ui.rect(g, kx - 2, y - 18, 4, 36, 0xFF0E7490);
        hits.add(new Hit(x - 30, y - 30, w + 60, 60, null, () -> (vx, vy) -> {
            ui.crossfader = (float) Math.max(-1, Math.min(1, (vx - x) / w * 2 - 1));
            if (Math.abs(ui.crossfader) < 0.03) {
                ui.crossfader = 0;
            }
            autoMix = false;
            touch();
        }, wheelDelta -> {
            ui.crossfader = (float) Math.max(-1, Math.min(1, ui.crossfader + wheelDelta * 0.05));
            autoMix = false;
            touch();
        }, "cross"));
    }

    private void vFader(GuiGraphics g, String id, int x, int y, int h, float value, int color, boolean center, Consumer<Float> setter, float def) {
        Ui.rrect(g, x - 5, y, 10, h, 5, 0xFF07080A);
        for (int k = 0; k <= 10; k++) {
            Ui.rect(g, x - 22, y + k * h / 10, k % 5 == 0 ? 14 : 8, 2, Ui.LINE);
        }
        if (center) {
            Ui.rect(g, x - 22, y + h / 2, 44, 2, Ui.withAlpha(color, 160));
        }
        int ky = y + (int) (h * (1 - value));
        ConsoleSkin.key(g,x-24,ky-15,48,30,0xFFBAC6D0,true,false,inside(x-34,y-20,68,h+40));
        Ui.rect(g, x - 20, ky - 2, 40, 4, color);
        hits.add(new Hit(x - 34, y - 20, 68, h + 40, () -> {
            if (doubleClick(id)) {
                setter.accept(def);
            }
        }, () -> (vx, vy) -> setter.accept((float) Math.max(0, Math.min(1, 1 - (vy - y) / h))),
                dy -> setter.accept((float) Math.max(0, Math.min(1, value + dy * 0.03))), id));
    }

    private boolean doubleClick(Object id) {
        long now = System.currentTimeMillis();
        boolean dbl = id.equals(lastPressId) && now - lastPressAt < 350;
        lastPressId = id;
        lastPressAt = now;
        return dbl;
    }

    private void knob(GuiGraphics g, String id, int cx, int cy, int r, String label, float value, float min, float max, float def,
                      Consumer<Float> setter, int color) {
        double start = Math.toRadians(135), sweep = Math.toRadians(270);
        float f = (value - min) / (max - min);
        boolean bipolar = min < 0;
        Ui.arc(g, cx, cy, r + 2, r + 9, start, start + sweep, 0xFF07080A);
        double a0 = bipolar ? start + sweep / 2 : start, a1 = start + sweep * f;
        if (Math.abs(a1 - a0) > 0.01) {
            Ui.arc(g, cx, cy, r + 2, r + 9, Math.min(a0, a1), Math.max(a0, a1), color);
        }
        Ui.disc(g, cx, cy, r - 2, 0xFF526477);
        Ui.disc(g, cx, cy, r - 7, 0xFF1D2A38);
        Ui.disc(g, cx - 5, cy - 6, r - 22, 0xFF222836);
        double ang = start + sweep * f;
        Ui.line(g, (int) (cx + Math.cos(ang) * 8), (int) (cy + Math.sin(ang) * 8), (int) (cx + Math.cos(ang) * (r - 9)), (int) (cy + Math.sin(ang) * (r - 9)), 5, 0xFFE8EAF0);
        Ui.textCentered(g, label, cx, cy + r + 9, 22, ConsoleSkin.MUTED);
        boolean hover = inside(cx - r - 6, cy - r - 6, 2 * r + 12, 2 * r + 46);
        if (hover || drag != null && id.equals(activeId)) {
            hoverId = id;
            String v = bipolar ? String.format(Locale.ROOT, "%+d%%", Math.round(value * 100)) : Math.round(value * 100) + "%";
            Ui.rrect(g, cx - 40, cy - r - 44, 80, 34, 8, 0xEE0B0D12);
            Ui.textCentered(g, v, cx, cy - r - 41, 26, Ui.TEXT);
        }
        final float span = max - min;
        hits.add(new Hit(cx - r - 6, cy - r - 6, 2 * r + 12, 2 * r + 46, () -> {
            if (doubleClick(id)) {
                setter.accept(def);
            }
        }, () -> {
            final double[] startY = {my};
            final float startValue = value;
            return (vx, vy) -> setter.accept(Math.max(min, Math.min(max, startValue + (float) ((startY[0] - vy) / 220.0) * span)));
        }, dy -> setter.accept(Math.max(min, Math.min(max, value + (float) dy * span / 40f))), id));
    }

    // ------------------------------------------------------------------ actions

    private void loadTrack(int i, TrackInfo tr) {
        DeckState d = ui.deck(i);
        d.trackId = tr.id();
        d.durationMs = tr.durationMs();
        d.bpm = tr.bpm();
        d.beatOffsetMs = tr.beatOffsetMs();
        d.playing = false;
        d.positionMs = 0;
        d.seekSerial++;
        d.loop = false;
        loopIn[i]=-1;slipStart[i]=0;roll[i]=false;
        d.tempo = 1f;
        if(tr.rmsDb() < -1) d.trim=(float)Math.max(0.25,Math.min(2,Math.pow(10,(-15-tr.rmsDb())/20)));
        d.scratch = false;
        shownPos[i] = 0;
        seekGuardUntil[i] = System.currentTimeMillis() + 400;
        ModNetwork.CHANNEL.sendToServer(new Packets.RequestWave(tr.id()));
        AudioCache.request(tr.id());
        touch();
    }

    private void togglePlay(int i) {
        DeckState d = ui.deck(i);
        if (d.hasTrack()) {
            d.playing = !d.playing;
            if (d.playing && d.positionMs >= d.durationMs - 50) {
                d.positionMs = 0;
                d.seekSerial++;
                seekGuardUntil[i] = System.currentTimeMillis() + 300;
            }
            touch();
        }
    }

    private void jumpTo(int i, long ms) {
        DeckState d = ui.deck(i);
        d.positionMs = Math.max(0, Math.min(ms, d.durationMs));
        d.seekSerial++;
        seekGuardUntil[i] = System.currentTimeMillis() + 300;
        shownPos[i] = d.positionMs;
        touch();
    }

    private void pad(int i,int slot,long cue) {
        DeckState d=ui.deck(i);
        switch(padMode[i]){
            case 1 -> jumpTo(i,quantized(d,d.positionMs+Math.round(JUMP_BEATS[slot]*60000.0/(d.bpm>0?d.bpm:120))));
            case 2 -> {startRoll(i,ROLL_BEATS[slot]);}
            case 3 -> {d.samplePad=slot;d.sampleSerial++;touch();}
            case 4 -> {
                switch(slot){
                    case 0 -> {loopIn[i]=quantized(d,d.positionMs);if(slip[i])markSlip(i);}
                    case 1 -> {if(loopIn[i]>=0){d.loopStartMs=loopIn[i];d.loopEndMs=quantized(d,d.positionMs);d.loop=d.loopEndMs-d.loopStartMs>=50;}}
                    case 2 -> {if(d.loop)d.loopEndMs=d.loopStartMs+Math.max(50,(d.loopEndMs-d.loopStartMs)/2);}
                    case 3 -> {if(d.loop)d.loopEndMs=Math.min(d.durationMs,d.loopStartMs+2*(d.loopEndMs-d.loopStartMs));}
                    case 4 -> {d.loop=false;if(slip[i])restoreSlip(i);}
                    case 5 -> {if(d.loop){long len=d.loopEndMs-d.loopStartMs;if(d.loopEndMs+len<=d.durationMs){d.loopStartMs+=len;d.loopEndMs+=len;jumpTo(i,d.loopStartMs);}}}
                    case 6 -> d.fxBeats=d.fxBeats>=2?0.125f:d.fxBeats*2;
                    case 7 -> d.echoBeats=d.echoBeats>=1.5f?0.125f:Math.min(2,d.echoBeats*2);
                    default -> {}
                }
                touch();
            }
            default -> {if(cue>=0)jumpTo(i,cue);else if(d.hasTrack())ModNetwork.CHANNEL.sendToServer(new Packets.SetCue(d.trackId,slot,quantized(d,d.positionMs)));}
        }
    }
    private void markSlip(int i){slipStart[i]=System.nanoTime();slipPosition[i]=ui.deck(i).positionMs;}
    private void restoreSlip(int i){
        DeckState d=ui.deck(i);
        if(slipStart[i]!=0&&d.playing)jumpTo(i,slipPosition[i]+Math.round((System.nanoTime()-slipStart[i])/1e6*d.tempo));
        slipStart[i]=0;
    }
    private void startRoll(int i,double beats){
        DeckState d=ui.deck(i);
        if(!d.hasTrack()||roll[i])return;
        markSlip(i);
        d.loopStartMs=quantized(d,d.positionMs);
        d.loopEndMs=Math.min(d.durationMs,d.loopStartMs+loopLengthMs(d,beats));
        if(d.loopEndMs-d.loopStartMs<50)return;
        roll[i]=true;d.loop=true;jumpTo(i,d.loopStartMs);touch();
    }
    private void endRoll(int i){
        if(!roll[i])return;
        roll[i]=false;ui.deck(i).loop=false;restoreSlip(i);touch();
    }

    private void toggleLoop(int i, int beats) {
        DeckState d = ui.deck(i);
        boolean active = d.loop && Math.abs((d.loopEndMs - d.loopStartMs) - loopLengthMs(d, beats)) < 30;
        if (active) {
            d.loop = false;
            if(slip[i])restoreSlip(i);
        } else {
            if(slip[i])markSlip(i);
            d.loopStartMs = quantized(d, d.positionMs);
            d.loopEndMs = Math.min(d.durationMs, d.loopStartMs + loopLengthMs(d, beats));
            d.loop = d.loopEndMs - d.loopStartMs > 100;
        }
        touch();
    }

    private long quantized(DeckState d, long ms) {
        return d.quantize ? fr.killian.djparties.dj.BeatGrid.nearest(ms, d.bpm, d.beatOffsetMs) : ms;
    }

    private void sync(int i) {
        DeckState d = ui.deck(i), o = ui.deck(1 - i);
        if (d.bpm > 0 && o.bpm > 0) {
            float t = (float) (o.bpm * o.tempo / d.bpm);
            d.tempo = Math.max(DeckState.TEMPO_MIN, Math.min(DeckState.TEMPO_MAX, t));
            if (d.quantize && o.playing && Math.abs(d.tempo - t) < 0.001f) {
                jumpTo(i, fr.killian.djparties.dj.BeatGrid.matchPhase(d.positionMs, d.bpm, d.beatOffsetMs,
                        o.positionMs, o.bpm, o.beatOffsetMs));
            }
            touch();
        }
    }

    private void startAutoMix() {
        autoFrom = ui.crossfader;
        autoTo = ui.crossfader <= 0 ? 1f : -1f;
        int incoming = autoTo > 0 ? 1 : 0;
        autoOutgoing = 1 - incoming;
        DeckState in = ui.deck(incoming);
        if (in.hasTrack() && !in.playing) {
            in.playing = true;
        }
        autoMixStart = System.currentTimeMillis();
        autoMix = true;
        touch();
    }

    private void nudge(int i, double notches) {
        DeckState d = ui.deck(i);
        if (d.hasTrack()) {
            jumpTo(i, d.positionMs + Math.round(notches * 80));
        }
    }

    private DragHandler overviewDrag(int i, int x, int w) {
        DeckState d = ui.deck(i);
        DragHandler h = (vx, vy) -> jumpTo(i, Math.round(Math.max(0, Math.min(1, (vx - x) / w)) * d.durationMs));
        h.onDrag(mx, my);
        return h;
    }

    private DragHandler startJog(int i, float cx, float cy) {
        DeckState d = ui.deck(i);
        if (!d.hasTrack()) {
            return null;
        }
        double dist = Math.hypot(mx - cx, my - cy);
        if (dist < 40) {
            return null;
        }
        if(cdj[i]){
            return new DragHandler(){
                double last=Math.atan2(my-cy,mx-cx);
                public void onDrag(double x,double y){
                    double angle=Math.atan2(y-cy,x-cx), diff=angle-last;last=angle;
                    if(diff>Math.PI)diff-=2*Math.PI;if(diff<-Math.PI)diff+=2*Math.PI;
                    if(Math.abs(diff)>0.01)jumpTo(i,d.positionMs+Math.round(diff*90));
                }
            };
        }
        if(slip[i])markSlip(i);
        jogging[i] = true;
        jogAccum[i] = 0;
        jogLastAngle[i] = Math.atan2(my - cy, mx - cx);
        d.scratch = true;
        d.scratchRate = 0;
        touch();
        return new DragHandler() {
            @Override
            public void onDrag(double vx, double vy) {
                double a = Math.atan2(vy - cy, vx - cx);
                double delta = a - jogLastAngle[i];
                while (delta > Math.PI) {
                    delta -= 2 * Math.PI;
                }
                while (delta < -Math.PI) {
                    delta += 2 * Math.PI;
                }
                jogAccum[i] += delta;
                jogLastAngle[i] = a;
            }

            @Override
            public void onEnd() {
                jogging[i] = false;
                d.scratch = false;
                if(slip[i])restoreSlip(i);
                d.scratchRate = 0;
                touch();
            }
        };
    }

    private DragHandler startLibDrag(TrackInfo tr) {
        libPressX = mx;
        libPressY = my;
        return new DragHandler() {
            @Override
            public void onDrag(double vx, double vy) {
                libDragX = vx;
                libDragY = vy;
                if (libDragTrack == null && Math.hypot(vx - libPressX, vy - libPressY) > 12) {
                    libDragTrack = tr;
                }
            }

            @Override
            public void onEnd() {
                if (libDragTrack != null) {
                    for (int i = 0; i < 2; i++) {
                        if (insideDeck(i, libDragX, libDragY)) {
                            loadTrack(i, libDragTrack);
                        }
                    }
                }
                libDragTrack = null;
            }
        };
    }

    private static boolean insideDeck(int i, double x, double y) {
        return x >= DECK_X[i] && x < DECK_X[i] + DECK_W && y >= DECK_Y && y < DECK_Y + DECK_H;
    }

    // ------------------------------------------------------------------ entrees

    private double movedX, movedY;
    private long movedUntil;

    @Override
    public void mouseMoved(double sx, double sy) {
        movedX = sx;
        movedY = sy;
        movedUntil = System.currentTimeMillis() + 250;
    }

    @Override
    public boolean mouseClicked(double sx, double sy, int button) {
        if (button != 0) {
            return true;
        }
        double vx = layout.toVirtualX(sx), vy = layout.toVirtualY(sy);
        mx = vx;
        my = vy;
        if (librarySearch.click(vx, vy)) return true;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.contains(vx, vy)) {
                activeId = h.id();
                if (h.press() != null) {
                    h.press().run();
                }
                if (h.drag() != null) {
                    drag = h.drag().get();
                    if (drag != null) {
                        drag.onDrag(vx, vy);
                    }
                }
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double sx, double sy, int button, double dx, double dy) {
        if (drag != null) {
            drag.onDrag(layout.toVirtualX(sx), layout.toVirtualY(sy));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double sx, double sy, int button) {
        if (drag != null) {
            drag.onEnd();
            drag = null;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double sx, double sy, double delta) {
        double vx = layout.toVirtualX(sx), vy = layout.toVirtualY(sy);
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.wheel() != null && h.contains(vx, vy)) {
                h.wheel().accept(delta);
                return true;
            }
        }
        if (vy >= LIB_Y) {
            libScroll -= (int) Math.signum(delta);
        }
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) { return librarySearch.focused && librarySearch.charTyped(c); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (librarySearch.focused) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) librarySearch.focused = false;
            else librarySearch.keyPressed(key, mods);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
        } else if(keys.is("playActive",key)){
            togglePlay(ui.crossfader<=0?0:1);
        } else if(keys.is("playA",key)){togglePlay(0);}
        else if(keys.is("playB",key)){togglePlay(1);}
        else if(keys.is("syncA",key)){sync(0);}
        else if(keys.is("syncB",key)){sync(1);}
        else if(keys.is("cueA",key)){cue[0]=!cue[0];}
        else if(keys.is("cueB",key)){cue[1]=!cue[1];}
        else if(keys.is("brake",key)){
            DeckState d=ui.deck(ui.crossfader<=0?0:1);d.brakeMs=d.brakeMs>=250?40:d.brakeMs<70?70:d.brakeMs<120?120:250;touch();
        } else if(keys.pad(key)>=0) {
            int i = (mods & GLFW.GLFW_MOD_SHIFT) != 0 ? 1 : 0;
            DeckState d = ui.deck(i);
            int slot=keys.pad(key);
            long[] cues = lib() == null ? null : lib().cues().get(d.trackId);
            if (d.hasTrack()) {
                if (cues != null && slot < cues.length && cues[slot] >= 0) jumpTo(i, cues[slot]);
                else ModNetwork.CHANNEL.sendToServer(new Packets.SetCue(d.trackId, slot, quantized(d, d.positionMs)));
            }
        }
        return true;
    }
}
