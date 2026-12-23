package fr.killian.djparties.client.ui;

import fr.killian.djparties.client.audio.TrackPreview;
import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.client.ClientState;
import fr.killian.djparties.menu.ComputerMenu;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import fr.killian.djparties.storage.Limits;
import fr.killian.djparties.storage.TrackInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

/** Ecran de l'ordinateur : bibliotheque de la cle (liste, renommer, ordre, suppression), ajout par lien, balises. */
public class ComputerScreen extends AbstractContainerScreen<ComputerMenu> {
    // Grille virtuelle 1920 x 1080
    private static final int LIST_X = 40, LIST_Y = 110, LIST_W = 1060, LIST_H = 690;
    private static final int ROW_H = 72, HEADER_H = 56, ROWS_VISIBLE = (LIST_H - HEADER_H - 20) / ROW_H;
    private static final int SIDE_X = 1140, SIDE_W = 740;
    private static final int PLAYHEAD = 0xFFFFC857;
    private static final int WAVE_X = 80, WAVE_Y = 862, WAVE_W = 1760, WAVE_H = 100;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final VirtualLayout layout = new VirtualLayout();
    private final List<Hit> hits = new ArrayList<>();
    private TextField urlBox;
    private TextField renameBox;
    private TextField searchBox, playlistBox,artistBox,genreBox;
    private boolean metaEditing;
    private String playlist = "";
    private int sort;
    private static final String[] SORTS = {"ORDER", "TITLE", "BPM", "TIME"};
    private String renamingId;
    private String selectedId;
    private long selectedMs = -1;
    private boolean draggingWave;
    private final TrackPreview preview = new TrackPreview();
    private int scroll;
    private float shownPercent;
    private long lastFrameNs;
    private String armedDeleteId;
    private long armedDeleteAt;
    private double mouseX;
    private double mouseY;

    public ComputerScreen(ComputerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        super.init();
        urlBox = new TextField(Packets.MAX_URL, I18n.get("djparties.computer.add.placeholder"));
        renameBox = new TextField(Limits.MAX_TITLE_LENGTH, "");
        searchBox = new TextField(80, "Search...");
        playlistBox = new TextField(48, "Playlist / Favorites");
        artistBox=new TextField(48,"Artist");genreBox=new TextField(48,"Genre");
        ModNetwork.CHANNEL.sendToServer(new Packets.RequestLibrary());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        super.removed();
        preview.close();
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    // ------------------------------------------------------------------ dessin

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        layout.update(width, height);
        if (System.currentTimeMillis() < movedUntil) {
            mx = (int) movedX;
            my = (int) movedY;
        }
        mouseX = layout.toVirtualX(mx);
        mouseY = layout.toVirtualY(my);
        hits.clear();

        g.fill(0, 0, width, height, Ui.BG);
        layout.push(g);

        ClientState.Library lib = ClientState.library;
        List<TrackInfo> tracks = lib == null ? List.of() : lib.tracks();
        TrackInfo selected = find(tracks, selectedId);
        if (selected == null) {
            selectedId = null;
            selectedMs = -1;
        }
        preview.tick(selectedId);

        drawTopBar(g, lib, tracks);
        drawList(g, LibraryFilter.filter(tracks, lib == null || playlist.isBlank() ? null : lib.playlists().getOrDefault(playlist, List.of()), searchBox.value(), sort), lib);
        drawAddPanel(g);
        drawDetails(g, selected);
        drawWavePanel(g, selected, lib);

        layout.pop(g);
    }

    private void drawTopBar(GuiGraphics g, ClientState.Library lib, List<TrackInfo> tracks) {
        Ui.rect(g, 0, 0, Ui.W, 80, Ui.PANEL);
        Ui.rect(g, 0, 80, Ui.W, 2, Ui.LINE);
        Ui.rect(g, 40, 22, 12, 36, Ui.ACCENT);
        Ui.text(g, "DJParties", 68, 14, 40, Ui.TEXT);
        Ui.text(g, I18n.get("djparties.computer.subtitle"), 290, 26, 26, Ui.MUTED);
        String usb = lib == null ? "..." : lib.usbId().toString().substring(0, 8);
        String info = I18n.get("djparties.computer.usb", usb, tracks.size(), lib == null ? Limits.maxTracksPerUsb() : lib.maxTracks());
        Ui.textRight(g, info, 1500, 26, 28, Ui.TEXT);
        button(g, 1560, 14, 320, 52, I18n.get("djparties.computer.eject"), 0xFF3B2430, true,
                () -> ModNetwork.CHANNEL.sendToServer(new Packets.EjectUsb()));
    }

    private void drawList(GuiGraphics g, List<TrackInfo> tracks, ClientState.Library lib) {
        Ui.rrect(g, LIST_X, LIST_Y, LIST_W, LIST_H, 12, Ui.PANEL);
        Ui.text(g, I18n.get("djparties.computer.list.title"), LIST_X + 28, LIST_Y + 12, 32, Ui.TEXT);
        Ui.rrect(g, LIST_X + 280, LIST_Y + 6, 290, 40, 6, 0xFF0B0D12);
        searchBox.render(g, LIST_X + 280, LIST_Y + 6, 290, 40, 24);
        button(g, LIST_X + 580, LIST_Y + 6, 126, 40, SORTS[sort], 0xFF222836, true, () -> { sort = (sort + 1) % 4; scroll = 0; });
        button(g, LIST_X + 714, LIST_Y + 6, 320, 40, playlist.isBlank() ? "ALL TRACKS" : Ui.fit(playlist, 26, 290),
                0xFF0E7490, lib != null, () -> { playlist = LibraryFilter.next(playlist, lib.playlists()); scroll = 0; });
        Ui.text(g, "#", LIST_X + 28, LIST_Y + 18 + 36, 22, Ui.MUTED);
        Ui.text(g, I18n.get("djparties.computer.col.title"), LIST_X + 90, LIST_Y + 18 + 36, 22, Ui.MUTED);
        Ui.textRight(g, I18n.get("djparties.computer.col.duration"), LIST_X + 700, LIST_Y + 18 + 36, 22, Ui.MUTED);
        Ui.textRight(g, "BPM", LIST_X + 790, LIST_Y + 18 + 36, 22, Ui.MUTED);

        if (tracks.isEmpty()) {
            Ui.textCentered(g, I18n.get(lib == null ? "djparties.computer.loading" : "djparties.computer.list.empty"),
                    LIST_X + LIST_W / 2, LIST_Y + 300, 32, Ui.MUTED);
            return;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, tracks.size() - ROWS_VISIBLE)));
        for (int row = 0; row < ROWS_VISIBLE && scroll + row < tracks.size(); row++) {
            int index = scroll + row;
            TrackInfo t = tracks.get(index);
            int y = LIST_Y + HEADER_H + 44 + row * ROW_H - 18;
            boolean selected = t.id().equals(selectedId);
            boolean hover = inside(LIST_X + 12, y, 840, ROW_H - 6);
            int bg = selected ? Ui.mix(Ui.PANEL_HI, Ui.ACCENT, 0.22f) : hover ? Ui.PANEL_HI : 0xFF181C26;
            Ui.rrect(g, LIST_X + 12, y, LIST_W - 24, ROW_H - 6, 8, bg);
            if (selected) {
                Ui.rect(g, LIST_X + 12, y + 8, 6, ROW_H - 22, Ui.ACCENT);
            }
            hits.add(new Hit(LIST_X + 12, y, 800, ROW_H - 6, () -> select(t.id())));

            int textY = y + (ROW_H - 6 - 30) / 2;
            Ui.text(g, Integer.toString(index + 1), LIST_X + 28, textY, 30, Ui.MUTED);
            boolean renaming = t.id().equals(renamingId);
            if (renaming) {
                Ui.rrect(g, LIST_X + 80, y + 8, 560, ROW_H - 22, 6, 0xFF0B0D12);
                Ui.border(g, LIST_X + 80, y + 8, 560, ROW_H - 22, 2, Ui.ACCENT);
                renameBox.render(g, LIST_X + 80, y + 8, 560, ROW_H - 22, 30);
            } else {
                Ui.text(g, Ui.fit(t.title(), 30, 530), LIST_X + 90, textY, 30, Ui.TEXT);
            }
            Ui.textRight(g, Ui.time(t.durationMs()), LIST_X + 700, textY, 30, Ui.TEXT);
            Ui.textRight(g, t.bpm() > 0 ? String.format("%.0f", t.bpm()) : "-", LIST_X + 790, textY, 30, Ui.MUTED);

            int by = y + 8;
            int bx = LIST_X + LIST_W - 12 - 4 * 52 - 6;
            iconButton(g, bx, by, index > 0 && sort == 0 && playlist.isBlank() && searchBox.value().isBlank(), 0xFF222836, () -> move(t.id(), index - 1),
                    (gg, cx, cy, c) -> Ui.triangleUp(gg, cx, cy, 11, c));
            iconButton(g, bx + 52, by, index < tracks.size() - 1 && sort == 0 && playlist.isBlank() && searchBox.value().isBlank(), 0xFF222836, () -> move(t.id(), index + 1),
                    (gg, cx, cy, c) -> Ui.triangleDown(gg, cx, cy, 11, c));
            iconButton(g, bx + 104, by, true, 0xFF222836, () -> startRename(t),
                    (gg, cx, cy, c) -> Ui.textCentered(gg, "Aa", cx, cy - 13, 26, c));
            boolean armed = t.id().equals(armedDeleteId) && System.currentTimeMillis() - armedDeleteAt < 3000;
            iconButton(g, bx + 156, by, true, armed ? 0xFFB91C3C : 0xFF3B2430, () -> delete(t.id()),
                    (gg, cx, cy, c) -> {
                        Ui.line(gg, cx - 9, cy - 9, cx + 9, cy + 9, 4, c);
                        Ui.line(gg, cx - 9, cy + 9, cx + 9, cy - 9, 4, c);
                    });
        }
        // Barre de defilement
        if (tracks.size() > ROWS_VISIBLE) {
            int trackH = ROWS_VISIBLE * ROW_H - 10;
            int barH = Math.max(40, trackH * ROWS_VISIBLE / tracks.size());
            int barY = LIST_Y + HEADER_H + 26 + (trackH - barH) * scroll / (tracks.size() - ROWS_VISIBLE);
            Ui.rect(g, LIST_X + LIST_W - 8, barY, 4, barH, Ui.LINE);
        }
        if (armedDeleteId != null && System.currentTimeMillis() - armedDeleteAt < 3000) {
            Ui.textRight(g, I18n.get("djparties.computer.confirm_delete"), LIST_X + LIST_W - 30, LIST_Y + 14, 26, Ui.BAD);
        }
    }

    private void drawAddPanel(GuiGraphics g) {
        Ui.rrect(g, SIDE_X, LIST_Y, SIDE_W, 330, 12, Ui.PANEL);
        Ui.text(g, I18n.get("djparties.computer.add.title"), SIDE_X + 32, LIST_Y + 12, 32, Ui.TEXT);
        Ui.text(g, I18n.get("djparties.computer.add.hint"), SIDE_X + 32, LIST_Y + 62, 24, Ui.MUTED);
        // Champ d'adresse
        int fx = SIDE_X + 32 - 12, fw = SIDE_W - 64 - 176;
        Ui.rrect(g, fx, 218, fw, 60, 8, 0xFF0B0D12);
        Ui.border(g, fx, 218, fw, 60, 2, urlBox.focused ? Ui.ACCENT : Ui.LINE);
        urlBox.render(g, fx, 218, fw, 60, 30);
        button(g, SIDE_X + SIDE_W - 32 - 160, 218, 160, 60, I18n.get("djparties.computer.add.button"), 0xFF0E7490, true, this::startDownload);

        ClientState.Status st = ClientState.status;
        if (st != null) {
            int color = st.error() ? Ui.BAD : st.done() ? Ui.GOOD : Ui.ACCENT;
            String msg = I18n.get(st.key());
            if (st.error()) {
                Ui.text(g, Ui.fit(msg, 28, SIDE_W - 64), SIDE_X + 32, 296, 28, color);
                shownPercent = 0;
            } else {
                drawProgress(g, st, msg, color);
            }
        }
        ClientState.Library lib = ClientState.library;
        long minutes = lib == null ? Limits.maxDurationMs() / 60000 : lib.maxMinutes();
        Ui.text(g, I18n.get("djparties.computer.add.limit", minutes), SIDE_X + 32, 372, 24, Ui.MUTED);
    }

    /** Barre d'avancement : etape et pourcentage au-dessus, barre qui rattrape la valeur du serveur, reflet qui glisse tant que ca travaille. */
    private void drawProgress(GuiGraphics g, ClientState.Status st, String msg, int color) {
        long now = System.nanoTime();
        float dt = lastFrameNs == 0 ? 0 : Math.min(0.1f, (now - lastFrameNs) / 1e9f);
        lastFrameNs = now;
        float target = st.done() ? 100 : st.percent();
        if (st.done()) {
            shownPercent = 100;   // « Son ajouté ! » s'affiche toujours avec 100 %, sans attendre la fin de l'animation
        }
        if (target < shownPercent - 5) {
            shownPercent = target; // un nouveau telechargement recommence a zero
        }
        shownPercent += (target - shownPercent) * Math.min(1f, dt * 8f);
        int x = SIDE_X + 32, y = 338, w = SIDE_W - 64, h = 20;
        Ui.text(g, Ui.fit(msg, 28, w - 120), x, 298, 28, color);
        Ui.textRight(g, Math.round(shownPercent) + " %", x + w, 298, 28, color);
        Ui.rrect(g, x, y, w, h, 10, 0xFF0B0D12);
        int fill = Math.max(0, Math.round(w * shownPercent / 100f));
        if (fill >= 14) {
            Ui.rrect(g, x, y, fill, h, 10, color);
            if (!st.done()) {
                float phase = (System.currentTimeMillis() % 1400) / 1400f;
                int hx = x + (int) (phase * (fill + 120)) - 120;
                int x0 = Math.max(x + 8, hx), x1 = Math.min(x + fill - 8, hx + 120);
                if (x1 > x0) {
                    Ui.rect(g, x0, y + 3, x1 - x0, h - 6, 0x55FFFFFF);
                }
            }
        }
    }

    private void drawDetails(GuiGraphics g, TrackInfo selected) {
        int y = LIST_Y + 350;
        Ui.rrect(g, SIDE_X, y, SIDE_W, LIST_H - 350, 12, Ui.PANEL);
        if (selected == null) {
            Ui.textCentered(g, I18n.get("djparties.computer.select_hint"), SIDE_X + SIDE_W / 2, y + 140, 30, Ui.MUTED);
            return;
        }
        Ui.text(g, Ui.fit(selected.title(), 36, SIDE_W - 200), SIDE_X + 32, y + 24, 36, Ui.TEXT);
        button(g,SIDE_X+590,y+20,118,40,metaEditing?"BACK":"META",0xFF0E7490,true,()->{
            metaEditing=!metaEditing;artistBox.setValue(selected.artist());genreBox.setValue(selected.genre());artistBox.focused=genreBox.focused=false;
        });
        if(metaEditing){
            Ui.text(g,"ARTIST",SIDE_X+32,y+85,24,Ui.MUTED);
            Ui.rrect(g,SIDE_X+32,y+118,670,48,8,0xFF0B0D12);artistBox.render(g,SIDE_X+32,y+118,670,48,28);
            Ui.text(g,"GENRE",SIDE_X+32,y+182,24,Ui.MUTED);
            Ui.rrect(g,SIDE_X+32,y+215,670,48,8,0xFF0B0D12);genreBox.render(g,SIDE_X+32,y+215,670,48,28);
            button(g,SIDE_X+32,y+278,210,44,"SAVE",0xFF0E7490,true,()->{
                ModNetwork.CHANNEL.sendToServer(new Packets.EditTrack(Packets.EditOp.METADATA,selected.id(),artistBox.value()+"\t"+genreBox.value(),0));
                metaEditing=false;artistBox.focused=genreBox.focused=false;
            });
            return;
        }
        Ui.text(g, selected.artist()+"  "+selected.genre(),SIDE_X+32,y+62,24,Ui.MUTED);
        Ui.text(g, I18n.get("djparties.computer.col.duration") + "  " + Ui.time(selected.durationMs()), SIDE_X + 32, y + 90, 28, Ui.MUTED);
        Ui.text(g, "BPM  " + (selected.bpm() > 0 ? String.format("%.1f", selected.bpm()) : "-")+"  KEY "+selected.musicalKey(), SIDE_X + 32, y + 130, 28, Ui.MUTED);
        Ui.text(g, I18n.get("djparties.computer.size", String.format("%.1f", selected.sizeBytes() / 1048576.0)), SIDE_X + 32, y + 170, 28, Ui.MUTED);
        Ui.text(g, "Beatgrid : " + selected.beatOffsetMs() + " ms  RMS "+String.format("%.1f",selected.rmsDb())+" dBFS", SIDE_X + 32, y + 214, 24, Ui.ACCENT);
        double bpm = selected.bpm() > 0 ? selected.bpm() : 120;
        button(g, SIDE_X + 32, y + 250, 112, 42, "BPM -", 0xFF222836, true, () -> setGrid(selected, Math.max(40, bpm - 0.1), selected.beatOffsetMs()));
        button(g, SIDE_X + 152, y + 250, 112, 42, "BPM +", 0xFF222836, true, () -> setGrid(selected, Math.min(400, bpm + 0.1), selected.beatOffsetMs()));
        button(g, SIDE_X + 272, y + 250, 220, 42, "FIRST BEAT", 0xFF0E7490, cueTarget() >= 0, () -> setGrid(selected, bpm, cueTarget()));
        Ui.rrect(g, SIDE_X + 32, y + 299, 320, 34, 6, 0xFF0B0D12);
        playlistBox.render(g, SIDE_X + 32, y + 299, 320, 34, 23);
        button(g, SIDE_X + 362, y + 299, 102, 34, "+ LIST", 0xFF0E7490, true, () -> playlistEdit(selected, true));
        button(g, SIDE_X + 474, y + 299, 102, 34, "- LIST", 0xFF3B2430, true, () -> playlistEdit(selected, false));
    }

    private void drawWavePanel(GuiGraphics g, TrackInfo selected, ClientState.Library lib) {
        Ui.rrect(g, 40, 816, 1840, 236, 12, Ui.PANEL);
        Ui.text(g, I18n.get("djparties.computer.wave.title"), 80, 826, 28, Ui.TEXT);
        String previewLabel = preview.failed() ? I18n.get("djparties.computer.preview.error")
                : preview.isLoading() ? I18n.get("djparties.computer.preview.loading")
                : preview.isPlaying() ? I18n.get("djparties.computer.preview.pause") : I18n.get("djparties.computer.preview.play");
        button(g, 1600, 824, 240, 34, previewLabel, preview.isPlaying() || preview.isLoading() ? 0xFF4A3A1C : 0xFF1F3B3A, selected != null,
                this::togglePreview);
        Ui.textRight(g, I18n.get("djparties.computer.preview.hint"), 1580, 828, 24, Ui.MUTED);
        Ui.rect(g, WAVE_X, WAVE_Y, WAVE_W, WAVE_H, 0xFF0B0D12);
        if (selected == null) {
            Ui.textCentered(g, I18n.get("djparties.computer.wave.none"), WAVE_X + WAVE_W / 2, WAVE_Y + 34, 30, Ui.MUTED);
            return;
        }
        byte[] wave = ClientState.WAVES.get(selected.id());
        int center = WAVE_Y + WAVE_H / 2;
        if (wave != null && wave.length > 0) {
            int bar = 4;
            int bars = WAVE_W / bar;
            for (int i = 0; i < bars; i++) {
                int from = (int) ((long) i * wave.length / bars);
                int to = Math.max(from + 1, (int) ((long) (i + 1) * wave.length / bars));
                int peak = 0;
                for (int k = from; k < Math.min(to, wave.length); k++) {
                    peak = Math.max(peak, wave[k] & 0xFF);
                }
                int half = Math.max(1, peak * (WAVE_H / 2 - 4) / 255);
                Ui.rect(g, WAVE_X + i * bar, center - half, bar - 1, half * 2, Ui.withAlpha(Ui.ACCENT, 200));
            }
        } else {
            Ui.textCentered(g, I18n.get("djparties.computer.loading"), WAVE_X + WAVE_W / 2, WAVE_Y + 34, 30, Ui.MUTED);
        }
        long[] cues = lib == null ? null : lib.cues().get(selected.id());
        for (int i = 0; i < Math.min(cues == null ? 0 : cues.length, 8); i++) {
            if (cues[i] >= 0) {
                int x = WAVE_X + (int) (cues[i] * WAVE_W / Math.max(1, selected.durationMs()));
                Ui.rect(g, x - 2, WAVE_Y, 4, WAVE_H, Ui.CUE_COLORS[i]);
                Ui.rect(g, x - 2, WAVE_Y - 6, 32, 30, Ui.CUE_COLORS[i]);
                Ui.textCentered(g, Integer.toString(i + 1), x + 14, WAVE_Y - 4, 26, 0xFF0B0D12);
            }
        }
        if (selectedMs >= 0) {
            int x = WAVE_X + (int) (selectedMs * WAVE_W / Math.max(1, selected.durationMs()));
            Ui.rect(g, x - 1, WAVE_Y - 8, 3, WAVE_H + 16, 0xFFFFFFFF);
            if (!preview.isPlaying()) {
                Ui.text(g, Ui.time(selectedMs), Math.min(x + 10, WAVE_X + WAVE_W - 110), WAVE_Y + WAVE_H + 4, 24, Ui.TEXT);
            }
        }
        if (preview.isPlaying()) {
            long p = preview.positionMs();
            int x = WAVE_X + (int) (p * WAVE_W / Math.max(1, selected.durationMs()));
            Ui.rect(g, x - 1, WAVE_Y - 8, 3, WAVE_H + 16, PLAYHEAD);
            Ui.text(g, Ui.time(p), Math.min(x + 10, WAVE_X + WAVE_W - 110), WAVE_Y + WAVE_H + 4, 24, PLAYHEAD);
        }
        for (int i = 0; i < 8; i++) {
            int x = WAVE_X + i * 220;
            int y = WAVE_Y + WAVE_H + 34;
            int slot = i;
            boolean set = cues != null && i < cues.length && cues[i] >= 0;
            int color = Ui.CUE_COLORS[i];
            String label = (i + 1) + "   " + (set ? Ui.time(cues[i]) : "--:--.-");
            button(g, x, y, 106, 44, label, Ui.mix(0xFF151922, color, set ? 0.45f : 0.15f), set,
                    () -> jump(cues[slot]));
            button(g, x + 110, y, 62, 44, "SET", 0xFF222836, cueTarget() >= 0,
                    () -> setCue(slot, cueTarget()));
            button(g, x + 176, y, 40, 44, "X", 0xFF3B2430, set, () -> setCue(slot, -1));
        }
    }

    // ------------------------------------------------------------------ composants

    private boolean inside(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private void button(GuiGraphics g, int x, int y, int w, int h, String label, int base, boolean enabled, Runnable action) {
        boolean hover = enabled && inside(x, y, w, h);
        int fill = hover ? Ui.mix(base, 0xFFFFFFFF, 0.16f) : base;
        Ui.rrect(g, x, y, w, h, 8, enabled ? fill : Ui.mix(base, Ui.BG, 0.6f));
        int size=28;while(size>16&&Ui.textWidth(label,size)>w-8)size--;
        Ui.textCentered(g, label, x+w/2,y+(h-size)/2,size,enabled?Ui.TEXT:0xFF5A6072);
        if (enabled) {
            hits.add(new Hit(x, y, w, h, action));
        }
    }

    private interface Icon {
        void draw(GuiGraphics g, int cx, int cy, int color);
    }

    private void iconButton(GuiGraphics g, int x, int y, boolean enabled, int base, Runnable action, Icon icon) {
        boolean hover = enabled && inside(x, y, 46, 46);
        Ui.rrect(g, x, y, 46, 46, 8, hover ? Ui.mix(base, 0xFFFFFFFF, 0.2f) : enabled ? base : Ui.mix(base, Ui.BG, 0.6f));
        icon.draw(g, x + 23, y + 23, enabled ? Ui.TEXT : 0xFF5A6072);
        if (enabled) {
            hits.add(new Hit(x, y, 46, 46, action));
        }
    }

    // ------------------------------------------------------------------ actions

    private static TrackInfo find(List<TrackInfo> tracks, String id) {
        if (id == null) {
            return null;
        }
        for (TrackInfo t : tracks) {
            if (t.id().equals(id)) {
                return t;
            }
        }
        return null;
    }

    private void select(String id) {
        cancelRename();
        if (!id.equals(selectedId)) {
            selectedId = id;
            selectedMs = -1;
            metaEditing=false;artistBox.focused=genreBox.focused=false;
            if (!ClientState.WAVES.containsKey(id)) {
                ModNetwork.CHANNEL.sendToServer(new Packets.RequestWave(id));
            }
        }
    }

    private void move(String id, int index) {
        ModNetwork.CHANNEL.sendToServer(new Packets.EditTrack(Packets.EditOp.MOVE, id, "", index));
    }

    private void delete(String id) {
        if (id.equals(armedDeleteId) && System.currentTimeMillis() - armedDeleteAt < 3000) {
            ModNetwork.CHANNEL.sendToServer(new Packets.EditTrack(Packets.EditOp.DELETE, id, "", 0));
            armedDeleteId = null;
        } else {
            armedDeleteId = id;
            armedDeleteAt = System.currentTimeMillis();
        }
    }

    private void startRename(TrackInfo t) {
        renamingId = t.id();
        renameBox.setValue(t.title());
        urlBox.focused = false;
        renameBox.focused = true;
    }

    private void commitRename() {
        if (renamingId != null && !renameBox.value().isBlank()) {
            ModNetwork.CHANNEL.sendToServer(new Packets.EditTrack(Packets.EditOp.RENAME, renamingId, renameBox.value(), 0));
        }
        cancelRename();
    }

    private void cancelRename() {
        renamingId = null;
        if (renameBox != null) {
            renameBox.focused = false;
        }
    }

    private void startDownload() {
        String url = urlBox.value().trim();
        if (!url.isEmpty()) {
            ModNetwork.CHANNEL.sendToServer(new Packets.StartDownload(url));
            urlBox.setValue("");
        }
    }

    /** Pour les essais automatiques (scenario de film). */
    public TrackPreview preview() {
        return preview;
    }

    /** Ecoute ou pause. L'ecoute part du point vise sur la forme d'onde (ou du debut) ; la pause laisse le point la ou on s'est arrete. */
    private void togglePreview() {
        if (selectedId == null) {
            return;
        }
        if (preview.isPlaying()) {
            selectedMs = preview.positionMs();
            preview.pause();
        } else if (preview.isLoading()) {
            preview.pause();
        } else {
            preview.play(Math.max(0, selectedMs));
        }
    }

    /** Le point que « Poser ici » enregistre : ce qu'on entend en ce moment, sinon le point vise. */
    private long cueTarget() {
        return preview.isPlaying() ? preview.positionMs() : selectedMs;
    }

    private void jump(long ms) {
        selectedMs = ms;
        if (preview.isPlaying()) {
            preview.seek(ms);
        }
    }

    private void playlistEdit(TrackInfo track, boolean add) {
        String name = playlistBox.value().isBlank() ? (playlist.isBlank() ? "Favorites" : playlist) : playlistBox.value();
        ModNetwork.CHANNEL.sendToServer(new Packets.EditTrack(add ? Packets.EditOp.PLAYLIST_ADD : Packets.EditOp.PLAYLIST_REMOVE, track.id(), name, 0));
    }

    private void setGrid(TrackInfo track, double bpm, long offset) {
        ModNetwork.CHANNEL.sendToServer(new Packets.EditTrack(Packets.EditOp.GRID, track.id(),
                Double.toString(bpm), (int) Math.max(0, Math.min(Integer.MAX_VALUE, offset))));
    }

    private void setCue(int slot, long ms) {
        if (selectedId != null) {
            ModNetwork.CHANNEL.sendToServer(new Packets.SetCue(selectedId, slot, ms));
        }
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
        double vx = layout.toVirtualX(sx);
        double vy = layout.toVirtualY(sy);
        if (button == 0) {
            if(metaEditing){
                boolean artist=artistBox.click(vx,vy),genre=genreBox.click(vx,vy);
                if(artist||genre){searchBox.focused=playlistBox.focused=urlBox.focused=false;cancelRename();return true;}
            }
            boolean search = searchBox.click(vx, vy);
            boolean list = selectedId != null && playlistBox.click(vx, vy);
            if (search || list) { urlBox.focused = false; cancelRename(); return true; }
            searchBox.focused = playlistBox.focused = false;
            if (renamingId != null && renameBox.click(vx, vy)) {
                return true;
            }
            if (urlBox.click(vx, vy)) {
                cancelRename();
                return true;
            }
            if (vx >= WAVE_X && vx < WAVE_X + WAVE_W && vy >= WAVE_Y - 8 && vy < WAVE_Y + WAVE_H && selectedId != null) {
                draggingWave = true;
                moveSelection(vx);
                if (preview.isPlaying()) {
                    preview.seek(selectedMs);
                }
                return true;
            }
            for (int i = hits.size() - 1; i >= 0; i--) {
                if (hits.get(i).contains(vx, vy)) {
                    hits.get(i).action().run();
                    return true;
                }
            }
            cancelRename();
            urlBox.focused = false;
        }
        return true;
    }

    private void moveSelection(double vx) {
        TrackInfo t = find(ClientState.library == null ? List.of() : ClientState.library.tracks(), selectedId);
        if (t != null) {
            double f = Math.max(0, Math.min(1, (vx - WAVE_X) / WAVE_W));
            selectedMs = Math.min(t.durationMs(), Math.round(f * t.durationMs()));
        }
    }

    @Override
    public boolean mouseDragged(double sx, double sy, int button, double dx, double dy) {
        if (draggingWave) {
            moveSelection(layout.toVirtualX(sx));
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double sx, double sy, int button) {
        if (draggingWave && preview.isPlaying() && selectedMs >= 0) {
            preview.seek(selectedMs);   // on saute une fois le doigt leve, pas a chaque pixel
        }
        draggingWave = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double sx, double sy, double delta) {
        double vx = layout.toVirtualX(sx);
        double vy = layout.toVirtualY(sy);
        if (vx >= LIST_X && vx < LIST_X + LIST_W && vy >= LIST_Y && vy < LIST_Y + LIST_H) {
            scroll -= (int) Math.signum(delta);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if(artistBox.focused||genreBox.focused){
            TextField box=artistBox.focused?artistBox:genreBox;
            if(key==GLFW.GLFW_KEY_ESCAPE||key==GLFW.GLFW_KEY_ENTER)box.focused=false;else box.keyPressed(key,mods);
            return true;
        }
        if (searchBox.focused || playlistBox.focused) {
            TextField box = searchBox.focused ? searchBox : playlistBox;
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) box.focused = false;
            else box.keyPressed(key, mods);
            return true;
        }
        if (renamingId != null && renameBox.focused) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitRename();
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                cancelRename();
            } else {
                renameBox.keyPressed(key, mods);
            }
            return true;
        }
        if (urlBox.focused) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                startDownload();
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                urlBox.focused = false;
            } else {
                urlBox.keyPressed(key, mods);
            }
            return true;
        }
        if (selectedId != null) {
            if (key == GLFW.GLFW_KEY_SPACE) {
                togglePreview();
                return true;
            }
            int slot = key - GLFW.GLFW_KEY_1;
            if (slot >= 0 && slot < 8 && cueTarget() >= 0) {
                setCue(slot, cueTarget());   // pendant l'ecoute : un repere a la volee, sur ce qu'on entend
                return true;
            }
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
        }
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if(artistBox.focused)return artistBox.charTyped(c);
        if(genreBox.focused)return genreBox.charTyped(c);
        if (searchBox.focused) return searchBox.charTyped(c);
        if (playlistBox.focused) return playlistBox.charTyped(c);
        if (renamingId != null && renameBox.focused) {
            return renameBox.charTyped(c);
        }
        return urlBox.focused && urlBox.charTyped(c);
    }
}
