package fr.killian.djparties.client.ui;

import fr.killian.djparties.client.ClientState;
import fr.killian.djparties.menu.RegieMenu;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.RegiePackets;
import fr.killian.djparties.regie.Device;
import fr.killian.djparties.regie.DeviceType;
import fr.killian.djparties.regie.Mode;
import fr.killian.djparties.regie.Network;
import fr.killian.djparties.regie.RegieOp;
import fr.killian.djparties.regie.RegieSnapshot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

/**
 * Console de regie, grille virtuelle 1920 x 1080. Tout ce qui s'affiche vient du dernier etat diffuse par le serveur
 * ({@link ClientState#regie}) : un autre operateur qui change un reglage le fait changer ici dans les 100 ms.
 */
public class RegieScreen extends AbstractContainerScreen<RegieMenu> {
    private static final int EFFECTS_X = 40, EFFECTS_Y = 110, CARD_W = 200, CARD_GAP = 12, CARD_H = 306;
    private static final int LIGHTS_X = 40, LIGHTS_Y = 440, LIGHTS_W = 1060, LIGHT_ROW_H = 54;
    private static final int SCENES_X = 40, SCENES_Y = 948;
    private static final int DEV_X = 1140, DEV_Y = 110, DEV_W = 740, DEV_H = 560, DEV_ROW_H = 58;
    private static final int LOG_X = 1140, LOG_Y = 690, LOG_W = 740, LOG_H = 160;
    private static final int ACCESS_X = 1140, ACCESS_Y = 870, ACCESS_W = 740, ACCESS_H = 150;
    private static final String[] MODE_KEYS = {"off", "on", "beat", "bar", "alt", "strobe"};

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final VirtualLayout layout = new VirtualLayout();
    private final List<Hit> hits = new ArrayList<>();
    private TextField renameBox;
    private TextField guestBox;
    private TextField sceneNameBox, timeBox;
    private boolean showPanel;
    private int scenePage, showScene, showScroll;
    private String renamingId;
    private int scroll;
    private double mouseX, mouseY;
    private long armedRemoveAt;
    private String armedRemoveId;

    public RegieScreen(RegieMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        super.init();
        renameBox = new TextField(Device.MAX_NAME, "");
        guestBox = new TextField(16, I18n.get("djparties.regie.guest.placeholder"));
        sceneNameBox = new TextField(Device.MAX_NAME,"Scene name");
        timeBox = new TextField(10,"Time (sec)");
        ClientState.regie = null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mx, int my) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}

    private void send(RegieOp op, int a, int b, String text) {
        ModNetwork.CHANNEL.sendToServer(new RegiePackets.Command(op.ordinal(), a, b, text));
    }

    private void hit(int x, int y, int w, int h, Runnable r) {
        hits.add(new Hit(x, y, w, h, r));
    }

    private boolean hover(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    // ------------------------------------------------------------------ dessin

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        layout.update(width, height);
        mouseX = layout.toVirtualX(mx);
        mouseY = layout.toVirtualY(my);
        hits.clear();
        g.fill(0, 0, width, height, Ui.BG);
        layout.push(g);
        RegieSnapshot s = ClientState.regie;
        if (s == null) {
            Ui.textCentered(g, I18n.get("djparties.regie.loading"), Ui.W / 2, Ui.H / 2 - 20, 40, Ui.MUTED);
            layout.pop(g);
            return;
        }
        drawTopBar(g, s);
        drawEffects(g, s);
        drawLights(g, s);
        drawScenes(g, s);
        if(showPanel) drawShow(g,s); else drawDevices(g,s);
        smallButton(g,DEV_X+DEV_W-158,DEV_Y+12,140,34,showPanel?"DEVICES":"SHOW",Ui.ACCENT,true,
                ()->{ showPanel=!showPanel; sceneNameBox.focused=timeBox.focused=false; });
        drawLog(g, s);
        drawAccess(g, s);
        layout.pop(g);
    }

    private void drawTopBar(GuiGraphics g, RegieSnapshot s) {
        Ui.vgrad(g,0,0,Ui.W,90,0xFF202C39,ConsoleSkin.BASE);
        Ui.rect(g, 0, 90, Ui.W, 2, Ui.LINE);
        Ui.rect(g,40,17,5,56,Ui.ACCENT);
        Ui.text(g,Ui.fit(s.name(),36,690),58,10,36,ConsoleSkin.INK);
        Ui.text(g,I18n.get("djparties.ui.stage_console"),58,51,21,ConsoleSkin.MUTED);
        // tempo : un voyant qui bat a chaque temps de la musique
        int bx = 860;
        boolean hasBeat = s.bpm() > 0;
        long now = System.currentTimeMillis();
        long sinceUpdate = now - ClientState.regieAt;
        boolean flash = hasBeat && s.beat() % 2 == 0 && sinceUpdate < 220 || hasBeat && s.beat() % 2 == 1 && sinceUpdate < 220;
        ConsoleSkin.well(g,bx-12,13,258,64);
        Ui.disc(g, bx + 20, 46, 12, flash ? Ui.ACCENT : hasBeat ? Ui.withAlpha(Ui.ACCENT, 90) : Ui.LINE);
        String tempo = hasBeat ? I18n.get("djparties.regie.bpm", Math.round(s.bpm())) : I18n.get("djparties.regie.no_beat");
        Ui.text(g, tempo, bx + 50, 28, 32, hasBeat ? Ui.TEXT : Ui.MUTED);
        Ui.text(g, I18n.get("djparties.regie.viewers", s.viewers()), 1140, 14, 26, ConsoleSkin.INK);
        if(!s.emergency())Ui.text(g,I18n.get("djparties.ui.linked",s.devices().size(),s.maxDevices()),1140,50,21,ConsoleSkin.MUTED);
        // arret d'urgence
        int x = 1500, y = 12, w = 380, h = 66;
        int color = s.emergency() ? Ui.GOOD : Ui.BAD;
        boolean over = hover(x, y, w, h);
        ConsoleSkin.key(g,x,y,w,h,color,true,true,over);
        Ui.textCentered(g, I18n.get(s.emergency() ? "djparties.regie.resume" : "djparties.regie.stop"), x + w / 2, y + 16, 34, ConsoleSkin.foreground(color));
        hit(x, y, w, h, () -> send(RegieOp.EMERGENCY, s.emergency() ? 0 : 1, 0, ""));
        if (s.emergency()) {
            Ui.text(g, Ui.fit(I18n.get("djparties.regie.locked"), 22, 340), 1140, 52, 22, Ui.BAD);
        }
    }

    private void modeBar(GuiGraphics g, int x, int y, int w, int h, Mode[] modes, Mode current, int color, int slot, RegieOp op, boolean locked) {
        int bw = w / modes.length;
        for (int i = 0; i < modes.length; i++) {
            Mode m = modes[i];
            int bx = x + i * bw;
            boolean active = m == current;
            boolean over = hover(bx, y, bw, h) && !locked;
            int bg = active ? (m == Mode.OFF ? Ui.LINE : color) : over ? Ui.PANEL_HI : 0xFF10131a;
            ConsoleSkin.key(g,bx+2,y,bw-4,h,bg,!locked,active,over);
            int fg = active ? ConsoleSkin.foreground(bg) : locked ? 0xFF8190A0 : ConsoleSkin.MUTED;
            Ui.textCentered(g, Ui.fit(I18n.get("djparties.regie.mode." + MODE_KEYS[m.ordinal()]),22,bw-12), bx + bw / 2, y + (h - 22) / 2, 22, fg);
            if (!locked) {
                hit(bx, y, bw, h, () -> send(op, slot, m.ordinal(), ""));
            }
        }
    }

    private void drawEffects(GuiGraphics g, RegieSnapshot s) {
        ConsoleSkin.section(g,I18n.get("djparties.regie.effects"),EFFECTS_X,EFFECTS_Y-4,1100,Ui.ACCENT);
        for (int i = 0; i < DeviceType.EFFECT_COUNT; i++) {
            DeviceType t = DeviceType.byOrdinal(i);
            int x = EFFECTS_X + i * (CARD_W + CARD_GAP), y = EFFECTS_Y + 40;
            int n = s.count(t);
            Mode m = s.effects()[i];
            boolean active = m != Mode.OFF && !s.emergency();
            ConsoleSkin.backplate(g,x,y,CARD_W,CARD_H-40,active?t.color:ConsoleSkin.EDGE);
            if (active) {
                Ui.rect(g,x+14,y+90,CARD_W-28,2,Ui.withAlpha(t.color,200));
            }
            Ui.disc(g,x+CARD_W/2,y+52,36,Ui.mix(ConsoleSkin.BASE,t.color,.16f));
            Ui.ring(g,x+CARD_W/2,y+52,35,38,active?t.color:ConsoleSkin.EDGE);
            icon(g, t, x + CARD_W / 2, y + 52, 26, active ? t.color : Ui.mix(t.color, Ui.BG, 0.35f));
            Ui.disc(g,x+CARD_W-18,y+18,5,active?t.color:ConsoleSkin.EDGE);
            Ui.textCentered(g, I18n.get("djparties.regie.device." + t.id), x + CARD_W / 2, y + 94, 28, Ui.TEXT);
            Ui.textCentered(g, I18n.get(n == 0 ? "djparties.regie.none_linked" : "djparties.regie.linked_count", n), x + CARD_W / 2, y + 126, 22,
                    n == 0 ? Ui.BAD : Ui.MUTED);
            // quatre modes sur deux lignes
            Mode[] ms = Mode.FOR_EFFECTS;
            int bw = (CARD_W - 28) / 2;
            for (int k = 0; k < ms.length; k++) {
                Mode mm = ms[k];
                int bx = x + 14 + (k % 2) * bw, by = y + 158 + (k / 2) * 52;
                boolean on = mm == m;
                boolean locked = s.emergency() && mm != Mode.OFF;
                int bg = on ? (mm == Mode.OFF ? Ui.LINE : t.color) : hover(bx, by, bw - 6, 44) && !locked ? Ui.PANEL_HI : 0xFF10131a;
                ConsoleSkin.key(g,bx,by,bw-6,44,bg,!locked,on,hover(bx,by,bw-6,44));
                Ui.textCentered(g, I18n.get("djparties.regie.mode." + MODE_KEYS[mm.ordinal()]), bx + (bw - 6) / 2, by + 10, 24,
                        on ? ConsoleSkin.foreground(bg) : locked ? 0xFF8190A0 : ConsoleSkin.MUTED);
                if (!locked) {
                    final int slot = i;
                    hit(bx, by, bw - 6, 44, () -> send(RegieOp.SET_EFFECT, slot, mm.ordinal(), ""));
                }
            }
        }
    }

    private void drawLights(GuiGraphics g, RegieSnapshot s) {
        ConsoleSkin.section(g,I18n.get("djparties.regie.lights"),LIGHTS_X,LIGHTS_Y-4,1100,0xFFF59E0B);
        for (int i = 0; i < Device.GROUPS; i++) {
            int y = LIGHTS_Y + 40 + i * (LIGHT_ROW_H);
            int n = s.countGroup(i);
            Mode m = s.groups()[i];
            ConsoleSkin.well(g,LIGHTS_X,y,LIGHTS_W,LIGHT_ROW_H-6);
            int lit = 0;
            for (RegieSnapshot.DeviceView d : s.devices()) {
                if (d.type() == DeviceType.LIGHT && d.group() == i && d.lit()) {
                    lit++;
                }
            }
            int dot = DeviceType.LIGHT.color;
            Ui.disc(g,LIGHTS_X+26,y+24,8,lit>0?dot:ConsoleSkin.EDGE);
            Ui.text(g,I18n.get("djparties.regie.group",i+1),LIGHTS_X+45,y+3,24,ConsoleSkin.INK);
            Ui.text(g,lit+" / "+n+ "  "+I18n.get("djparties.ui.live"),LIGHTS_X+45,y+26,18,ConsoleSkin.MUTED);
            final int group=i, style=s.styles()[i], color=style&15, intensity=(style>>4)&3, speed=(style>>6)&3;
            smallButton(g,LIGHTS_X+220,y+8,58,32,m==Mode.BASS?"LOW":m==Mode.MID?"MID":m==Mode.HIGH?"HI":"AUD",0xFFA78BFA,true,
                    ()->send(RegieOp.SET_GROUP,group, (m==Mode.BASS?Mode.MID:m==Mode.MID?Mode.HIGH:m==Mode.HIGH?Mode.OFF:Mode.BASS).ordinal(),""));
            int swatch=color==0?0xFF9D8AF8:color==8?0xFFFFFFFF:0xFF000000|net.minecraft.util.Mth.hsvToRgb((color-1)/7f,1f,1f);
            smallButton(g,LIGHTS_X+280,y+8,60,32,color==0?"RGB":color==8?"W":"C"+color,swatch,true,()->send(RegieOp.SET_STYLE,group,(style&~15)|((color+1)%9),""));
            smallButton(g,LIGHTS_X+345,y+8,60,32,Math.round(intensity*100/3f)+"%",0xFFFACC15,true,()->send(RegieOp.SET_STYLE,group,(style&~48)|(((intensity+1)%4)<<4),""));
            smallButton(g,LIGHTS_X+410,y+8,60,32,"SPD "+(speed+1),0xFF34D399,true,()->send(RegieOp.SET_STYLE,group,(style&~192)|(((speed+1)%4)<<6),""));
            modeBar(g, LIGHTS_X + 480, y + 4, LIGHTS_W - 500, LIGHT_ROW_H - 14, Mode.FOR_LIGHTS, m, dot, i, RegieOp.SET_GROUP, false);
        }
    }

    private void drawScenes(GuiGraphics g, RegieSnapshot s) {
        ConsoleSkin.section(g,I18n.get("djparties.regie.scenes"),SCENES_X,SCENES_Y-36,SCENES_X+660,Ui.GOOD);
        smallButton(g,SCENES_X+700,SCENES_Y-36,150,28,"PAGE "+(scenePage+1),Ui.ACCENT,true,()->scenePage=(scenePage+1)%(Network.SCENES/4));
        for (int card = 0; card < 4; card++) {
            int i=scenePage*4+card;
            int x = SCENES_X + card * 262, y = SCENES_Y;
            boolean saved = s.sceneSaved()[i];
            ConsoleSkin.backplate(g,x,y,250,70,saved?Ui.GOOD:ConsoleSkin.EDGE);
            Ui.text(g, s.sceneNames().get(i).isBlank() ? I18n.get("djparties.regie.scene", i + 1) : Ui.fit(s.sceneNames().get(i),26,220), x+16,y+8,26,saved?Ui.TEXT:Ui.MUTED);
            final int slot = i;
            smallButton(g, x + 14, y + 38, 110, 26, I18n.get("djparties.regie.scene.save"), Ui.ACCENT, true, () -> send(RegieOp.SCENE_SAVE, slot, 0, ""));
            smallButton(g, x + 130, y + 38, 106, 26, I18n.get("djparties.regie.scene.load"), Ui.GOOD, saved, () -> send(RegieOp.SCENE_LOAD, slot, 0, ""));
        }
    }

    private void smallButton(GuiGraphics g, int x, int y, int w, int h, String label, int color, boolean enabled, Runnable r) {
        boolean over = enabled && hover(x, y, w, h);
        ConsoleSkin.key(g,x,y,w,h,color,enabled,false,over);
        int size=22;while(size>14&&Ui.textWidth(label,size)>w-6)size--;
        Ui.textCentered(g,label,x+w/2,y+(h-size)/2,size,enabled?ConsoleSkin.foreground(color):0xFF8190A0);
        if (enabled) {
            hit(x, y, w, h, r);
        }
    }

    private void drawShow(GuiGraphics g,RegieSnapshot s) {
        ConsoleSkin.backplate(g,DEV_X,DEV_Y,DEV_W,DEV_H,Ui.ACCENT);
        Ui.text(g,I18n.get("djparties.ui.timeline"),DEV_X+24,DEV_Y+16,30,ConsoleSkin.INK);
        Ui.text(g,s.currentTrack().isBlank()?I18n.get("djparties.ui.no_playing"):I18n.get("djparties.ui.playhead",Ui.time(s.currentPosition())),DEV_X+24,DEV_Y+60,26,ConsoleSkin.MUTED);
        smallButton(g,DEV_X+24,DEV_Y+98,160,40,s.showEnabled()?"DISARM":"ARM SHOW",s.showEnabled()?Ui.BAD:Ui.GOOD,!s.emergency(),()->send(RegieOp.SHOW_ENABLE,s.showEnabled()?0:1,0,""));
        smallButton(g,DEV_X+200,DEV_Y+98,155,40,"SCENE "+(showScene+1),Ui.ACCENT,true,()->showScene=(showScene+1)%Network.SCENES);
        Ui.rrect(g,DEV_X+370,DEV_Y+98,220,40,6,0xFF0B0D12);
        sceneNameBox.render(g,DEV_X+370,DEV_Y+98,220,40,24);
        smallButton(g,DEV_X+602,DEV_Y+98,112,40,"NAME",Ui.ACCENT,s.sceneSaved()[showScene],()->send(RegieOp.SCENE_NAME,showScene,0,sceneNameBox.value()));
        Ui.rrect(g,DEV_X+24,DEV_Y+154,200,40,6,0xFF0B0D12);
        timeBox.render(g,DEV_X+24,DEV_Y+154,200,40,24);
        smallButton(g,DEV_X+240,DEV_Y+154,210,40,"ADD CUE",Ui.GOOD,!s.currentTrack().isBlank()&&s.sceneSaved()[showScene],()->{
            int ms=-1;
            if(!timeBox.value().isBlank()) try { ms=(int)Math.round(Double.parseDouble(timeBox.value())*1000); if(ms<0||ms>600000)return; } catch(NumberFormatException e){return;}
            send(RegieOp.SHOW_ADD,showScene,ms,"");
        });
        var cues=s.showCues();
        showScroll=Math.max(0,Math.min(showScroll,Math.max(0,cues.size()-6)));
        // Preview true cue positions against the current elapsed time; no guessed song duration.
        int tx=DEV_X+24,ty=DEV_Y+199,tw=DEV_W-48;
        long span=Math.max(60_000L,s.currentPosition()+10_000L);
        for(var c:cues)span=Math.max(span,c.ms()+5_000L);
        ConsoleSkin.well(g,tx,ty,tw,15);
        for(var c:cues){int p=tx+2+(int)((tw-4)*c.ms()/span);Ui.rect(g,p,ty+3,3,9,Ui.GOOD);}
        int play=tx+2+(int)((tw-4)*Math.max(0,s.currentPosition())/span);
        Ui.rect(g,play,ty+1,3,13,Ui.ACCENT);
        Ui.text(g,I18n.get("djparties.ui.time_column"),DEV_X+24,DEV_Y+220,22,ConsoleSkin.MUTED);
        Ui.text(g,I18n.get("djparties.ui.scene_column"),DEV_X+198,DEV_Y+220,22,ConsoleSkin.MUTED);
        if(cues.isEmpty()){
            Ui.textCentered(g,I18n.get("djparties.ui.no_cues"),DEV_X+DEV_W/2,DEV_Y+315,30,ConsoleSkin.INK);
            Ui.textCentered(g,I18n.get("djparties.ui.cue_help"),DEV_X+DEV_W/2,DEV_Y+359,22,ConsoleSkin.MUTED);
        }
        for(int row=0;row<6&&showScroll+row<cues.size();row++){
            var c=cues.get(showScroll+row); int y=DEV_Y+252+row*46;
            Ui.rrect(g,DEV_X+14,y,DEV_W-28,42,8,Ui.PANEL_HI);
            Ui.text(g,Ui.time(c.ms()),DEV_X+28,y+9,26,Ui.TEXT);
            String name=s.sceneNames().get(c.scene());
            Ui.text(g,name.isBlank()?"Scene "+(c.scene()+1):Ui.fit(name,26,390),DEV_X+198,y+9,26,Ui.TEXT);
            smallButton(g,DEV_X+DEV_W-80,y+5,54,30,"X",Ui.BAD,true,()->send(RegieOp.SHOW_REMOVE,0,(int)c.ms(),""));
        }
    }

    private void drawDevices(GuiGraphics g, RegieSnapshot s) {
        ConsoleSkin.backplate(g, DEV_X, DEV_Y, DEV_W, DEV_H, Ui.ACCENT);
        Ui.text(g, I18n.get("djparties.regie.devices", s.devices().size(), s.maxDevices()), DEV_X + 24, DEV_Y + 14, 30, Ui.TEXT);
        Ui.text(g, I18n.get("djparties.regie.range", s.linkRange(), s.rackRange()), DEV_X + 24, DEV_Y + 48, 22, Ui.MUTED);
        int rows = (DEV_H - 100) / DEV_ROW_H;
        int max = Math.max(0, s.devices().size() - rows);
        scroll = Math.max(0, Math.min(max, scroll));
        if (s.devices().isEmpty()) {
            Ui.text(g, I18n.get("djparties.regie.empty"), DEV_X + 24, DEV_Y + 120, 26, Ui.MUTED);
            Ui.text(g, I18n.get("djparties.regie.empty_help"), DEV_X + 24, DEV_Y + 158, 22, Ui.MUTED);
        }
        for (int r = 0; r < rows && r + scroll < s.devices().size(); r++) {
            RegieSnapshot.DeviceView d = s.devices().get(r + scroll);
            int y = DEV_Y + 90 + r * DEV_ROW_H;
            ConsoleSkin.well(g,DEV_X+14,y,DEV_W-28,DEV_ROW_H-6);
            boolean ok = d.status() == RegieSnapshot.OK;
            Ui.disc(g, DEV_X + 40, y + 24, 9, !ok ? Ui.BAD : d.active() || d.lit() ? d.type().color : Ui.mix(d.type().color, Ui.BG, 0.5f));
            String label = d.name().isEmpty() ? I18n.get("djparties.regie.device." + d.type().id) : d.name();
            String idKey = d.id().toString();
            if (idKey.equals(renamingId)) {
                Ui.rrect(g, DEV_X + 56, y + 2, 258, DEV_ROW_H - 10, 8, 0xFF0B0D12);
                renameBox.render(g, DEV_X + 60, y + 3, 250, DEV_ROW_H - 12, 24);
            } else {
                Ui.text(g, Ui.fit(label, 26, 220), DEV_X + 60, y + 6, 26, Ui.TEXT);
                int nameW = 250;
                hit(DEV_X + 60, y, nameW, DEV_ROW_H - 6, () -> startRename(d));
            }
            String where = ok ? d.pos().getX() + " " + d.pos().getY() + " " + d.pos().getZ() : I18n.get("djparties.regie.status." + d.status());
            Ui.text(g, Ui.fit(where, 20, 250), DEV_X + 60, y + 32, 20, ok ? Ui.MUTED : Ui.BAD);
            int bx = DEV_X + DEV_W - 28;
            // supprimer (deux clics), essai, groupe
            boolean armed = idKey.equals(armedRemoveId) && System.currentTimeMillis() - armedRemoveAt < 2500;
            bx -= 54;
            smallButton(g, bx, y + 12, 50, 30, armed ? "?" : "X", Ui.BAD, true, () -> removeDevice(d));
            bx -= 80;
            smallButton(g, bx, y + 12, 74, 30, I18n.get("djparties.regie.test"), Ui.ACCENT, ok && d.type() != DeviceType.RACK && d.type() != DeviceType.TURNTABLE && d.type()!=DeviceType.SPEAKER,
                    () -> send(RegieOp.TEST_DEVICE, 0, 0, idKey));
            if (d.type() == DeviceType.LIGHT || d.type()==DeviceType.SPEAKER || d.type()==DeviceType.TURNTABLE) {
                bx -= 110;
                final int next = (d.group() + 1) % Device.GROUPS;
                smallButton(g, bx, y + 12, 104, 30, d.type()==DeviceType.LIGHT?I18n.get("djparties.regie.group.short", d.group()+1):"ZONE "+(d.group()+1), d.type().color, true,
                        () -> send(RegieOp.SET_DEVICE_GROUP, next, 0, idKey));
            }
        }
        if (max > 0) {
            int trackH = rows * DEV_ROW_H, thumb = Math.max(40, trackH * rows / s.devices().size());
            int ty = DEV_Y + 90 + (trackH - thumb) * scroll / max;
            Ui.rrect(g, DEV_X + DEV_W - 10, ty, 5, thumb, 3, Ui.LINE);
        }
    }

    private void startRename(RegieSnapshot.DeviceView d) {
        renamingId = d.id().toString();
        renameBox.setValue(d.name());
        renameBox.focused = true;
        guestBox.focused = false;
    }

    private void commitRename() {
        if (renamingId != null) {
            send(RegieOp.RENAME_DEVICE, 0, 0, renamingId + "\t" + renameBox.value());
            renamingId = null;
        }
        renameBox.focused = false;
    }

    private void removeDevice(RegieSnapshot.DeviceView d) {
        String id = d.id().toString();
        if (id.equals(armedRemoveId) && System.currentTimeMillis() - armedRemoveAt < 2500) {
            send(RegieOp.REMOVE_DEVICE, 0, 0, id);
            armedRemoveId = null;
        } else {
            armedRemoveId = id;
            armedRemoveAt = System.currentTimeMillis();
        }
    }

    private void drawLog(GuiGraphics g, RegieSnapshot s) {
        ConsoleSkin.backplate(g,LOG_X,LOG_Y,LOG_W,LOG_H,0xFF60758C);
        Ui.text(g, I18n.get("djparties.regie.log"), LOG_X + 24, LOG_Y + 10, 24, Ui.MUTED);
        int n = Math.min(s.log().size(), 5);
        for (int i = 0; i < n; i++) {
            String line = s.log().get(s.log().size() - 1 - i);
            Ui.text(g, Ui.fit(describe(line), 22, LOG_W - 48), LOG_X + 24, LOG_Y + 39 + i * 22, 22, i == 0 ? Ui.TEXT : Ui.MUTED);
        }
    }

    /** Une ligne du journal : « joueur \u001f cle \u001f argument... » traduite ici. */
    static String describe(String raw) {
        String[] p = raw.split("\u001f");
        String who = p.length > 0 && !p[0].isEmpty() ? p[0] + " " : "";
        if (p.length < 2) {
            return raw;
        }
        Object[] args = new Object[p.length - 2];
        for (int i = 2; i < p.length; i++) {
            String a = p[i];
            args[i - 2] = I18n.exists("djparties.regie.device." + a) ? I18n.get("djparties.regie.device." + a)
                    : I18n.exists("djparties.regie.mode." + a.toLowerCase()) ? I18n.get("djparties.regie.mode." + a.toLowerCase()) : a;
        }
        return who + I18n.get(p[1], args);
    }

    private void drawAccess(GuiGraphics g, RegieSnapshot s) {
        ConsoleSkin.backplate(g,ACCESS_X,ACCESS_Y,ACCESS_W,ACCESS_H,Ui.GOOD);
        Ui.text(g, I18n.get("djparties.regie.owner", s.owner()), ACCESS_X + 24, ACCESS_Y + 12, 26, Ui.TEXT);
        if (!s.canManage()) {
            Ui.text(g, I18n.get(s.openAccess() ? "djparties.regie.open_access" : "djparties.regie.guest_access"), ACCESS_X + 24, ACCESS_Y + 56, 24, Ui.MUTED);
            return;
        }
        int bx = ACCESS_X + ACCESS_W - 24 - 330;
        smallButton(g, bx, ACCESS_Y + 10, 330, 34, I18n.get(s.openAccess() ? "djparties.regie.access.close" : "djparties.regie.access.open"),
                s.openAccess() ? Ui.GOOD : Ui.MUTED, true, () -> send(RegieOp.OPEN_ACCESS, s.openAccess() ? 0 : 1, 0, ""));
        Ui.rrect(g, ACCESS_X + 24, ACCESS_Y + 62, 330, 44, 10, guestBox.focused ? Ui.mix(Ui.PANEL_HI, Ui.ACCENT, 0.18f) : 0xFF0B0D12);
        guestBox.render(g, ACCESS_X + 24, ACCESS_Y + 62, 330, 44, 24);
        hit(ACCESS_X + 24, ACCESS_Y + 62, 330, 44, () -> {
            guestBox.focused = true;
            renameBox.focused = false;
        });
        smallButton(g, ACCESS_X + 362, ACCESS_Y + 66, 120, 36, I18n.get("djparties.regie.guest.add"), Ui.ACCENT, true, this::addGuest);
        int x = ACCESS_X + 24, y = ACCESS_Y + 112;
        for (RegieSnapshot.GuestView gv : s.guests()) {
            String label = Ui.fit(gv.name(), 22, 120);
            int w = Ui.textWidth(label, 22) + 52;
            if (x + w > ACCESS_X + ACCESS_W - 20) {
                break;
            }
            Ui.rrect(g, x, y, w, 34, 8, Ui.PANEL_HI);
            Ui.text(g, label, x + 12, y + 6, 22, Ui.TEXT);
            Ui.text(g, "x", x + w - 26, y + 5, 24, Ui.BAD);
            final String id = gv.id().toString();
            hit(x + w - 34, y, 34, 34, () -> send(RegieOp.REMOVE_GUEST, 0, 0, id));
            x += w + 10;
        }
    }

    private void addGuest() {
        String name = guestBox.value().strip();
        if (!name.isEmpty()) {
            send(RegieOp.ADD_GUEST, 0, 0, name);
            guestBox.setValue("");
        }
    }

    // ------------------------------------------------------------------ icones des effets

    static void icon(GuiGraphics g, DeviceType t, int cx, int cy, int r, int c) {
        switch (t) {
            case SMOKE -> {
                Ui.disc(g, cx - r * 0.55f, cy + r * 0.15f, r * 0.55f, c);
                Ui.disc(g, cx + r * 0.1f, cy - r * 0.2f, r * 0.7f, c);
                Ui.disc(g, cx + r * 0.65f, cy + r * 0.2f, r * 0.5f, c);
                Ui.rect(g, cx - r * 3 / 4, cy + r / 5, r * 2 - r / 6, r / 3, c);
            }
            case SPARK -> {
                for (int a = 0; a < 8; a++) {
                    double ang = a * Math.PI / 4, rr = a % 2 == 0 ? r : r * 0.55;
                    Ui.line(g, cx, cy, cx + (int) (Math.cos(ang) * rr), cy + (int) (Math.sin(ang) * rr), 5, c);
                }
            }
            case WATER -> {
                Ui.triangle(g, cx, cy - r, cx - r * 0.7f, cy + r * 0.2f, cx + r * 0.7f, cy + r * 0.2f, c);
                Ui.disc(g, cx, cy + r * 0.3f, r * 0.7f, c);
            }
            case FLAME -> {
                Ui.triangle(g, cx, cy - r, cx - r * 0.8f, cy + r * 0.4f, cx + r * 0.8f, cy + r * 0.4f, c);
                Ui.disc(g, cx, cy + r * 0.35f, r * 0.7f, c);
                Ui.disc(g, cx, cy + r * 0.5f, r * 0.32f, Ui.BG);
            }
            case CONFETTI -> {
                int[] cols = {0xFFFACC15, 0xFF38BDF8, c, 0xFFA3E635, 0xFFF43F5E};
                int[][] at = {{-22, -12}, {16, -22}, {2, 2}, {-10, 20}, {24, 14}};
                for (int i = 0; i < 5; i++) {
                    int s = r / 4 + 3;
                    Ui.rect(g, cx + at[i][0] * r / 30 - s / 2, cy + at[i][1] * r / 30 - s / 2, s, s, cols[i]);
                }
            }
            default -> Ui.disc(g, cx, cy, r * 0.6f, c);
        }
    }

    // ------------------------------------------------------------------ entrees

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        double vx = layout.toVirtualX(mx), vy = layout.toVirtualY(my);
        if (button == 0) {
            if(showPanel){
                boolean scene=sceneNameBox.click(vx,vy),time=timeBox.click(vx,vy);
                if(scene||time){renameBox.focused=guestBox.focused=false;return true;}
            }
            boolean wasRenaming = renamingId != null;
            boolean inRename = renameBox.click(vx, vy);
            guestBox.click(vx, vy);
            if (wasRenaming && !inRename) {
                commitRename();
            }
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (h.contains(vx, vy)) {
                    h.action().run();
                    return true;
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        double vx = layout.toVirtualX(mx), vy = layout.toVirtualY(my);
        if (vx >= DEV_X && vx < DEV_X + DEV_W && vy >= DEV_Y && vy < DEV_Y + DEV_H) {
            if(showPanel) showScroll-=(int)Math.signum(delta); else scroll -= (int) Math.signum(delta);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if(sceneNameBox.focused||timeBox.focused) {
            TextField box=sceneNameBox.focused?sceneNameBox:timeBox;
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_ESCAPE) box.focused=false;
            else box.keyPressed(key,mods);
            return true;
        }
        if (renameBox.focused) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                commitRename();
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                renamingId = null;
                renameBox.focused = false;
                return true;
            }
            return renameBox.keyPressed(key, mods);
        }
        if (guestBox.focused) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                addGuest();
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                guestBox.focused = false;
                return true;
            }
            return guestBox.keyPressed(key, mods);
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if(sceneNameBox.focused)return sceneNameBox.charTyped(c);
        if(timeBox.focused)return timeBox.charTyped(c);
        if (renameBox.focused) {
            return renameBox.charTyped(c);
        }
        if (guestBox.focused) {
            return guestBox.charTyped(c);
        }
        return super.charTyped(c, mods);
    }

    @Override
    public void removed() {
        super.removed();
        ClientState.regie = null;
    }
}
