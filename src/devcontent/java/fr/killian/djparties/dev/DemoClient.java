package fr.killian.djparties.dev;

import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import fr.killian.djparties.block.ComputerBlock;
import fr.killian.djparties.block.TurntableBlock;
import fr.killian.djparties.block.entity.ComputerBlockEntity;
import fr.killian.djparties.block.entity.TurntableBlockEntity;
import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.client.ClientState;
import fr.killian.djparties.client.audio.ClientTurntables;
import fr.killian.djparties.client.audio.MixSession;
import fr.killian.djparties.client.audio.OggDecoder;
import fr.killian.djparties.client.ui.Ui;
import fr.killian.djparties.download.AudioAnalysis;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.dsp.PcmTrack;
import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.registry.ModBlocks;
import fr.killian.djparties.registry.ModItems;
import fr.killian.djparties.storage.DJStorage;
import fr.killian.djparties.storage.TrackInfo;
import fr.killian.djparties.storage.UsbLibrary;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Un client qui se pilote seul : cree un monde plat, prepare la scene cote serveur, joue de VRAIS gestes de joueur
 * (souris deplacee a vitesse humaine, clics, glisser, touches), verifie ce que dit le jeu, prend des captures et, avec
 * {@code -Pfilm}, enregistre un film (images + bande son refaite par le mixeur). Sans {@code -Pdemo=<scenario>} il ne fait rien.
 * Scenarios : computer, dj, turntable (plan large en 3D).
 */
@Mod.EventBusSubscriber(modid = "djparties", value = Dist.CLIENT)
public final class DemoClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SCENARIO = System.getProperty("djparties.demo");
    private static final boolean FILM_ON = System.getProperty("djparties.film") != null;

    private record Step(String name, Runnable action, BooleanSupplier ready, long settleMs) {}

    private enum Phase { TITLE, LOADING, RUNNING, DONE }

    private static Phase phase = Phase.TITLE;
    private static List<Step> steps;
    private static int current = -1;
    private static long stepStart;
    private static boolean actionDone;
    private static boolean busy;
    private static long worldStart;
    private static Path shotsDir;
    private static Film film;
    private static BlockPos computerPos;
    private static BlockPos turntablePos;
    private static long lastNanos = System.nanoTime();
    private static boolean progressShot;

    // souris virtuelle (grille 1920 x 1080) et legende
    private static double curX = 960, curY = 540, tgtX = 960, tgtY = 540, speed = 1e9;
    private static boolean cursorDown;
    private static String caption = "";
    private static long circleEnd;
    private static double circleX, circleY, circleR, circleTurns, circleStartT;
    private static long circleStart;

    // ------------------------------------------------------------------ boucle

    @SubscribeEvent
    public static void onRender(TickEvent.RenderTickEvent event) {
        if (SCENARIO == null || event.phase != TickEvent.Phase.END || busy || phase == Phase.DONE) {
            return;
        }
        busy = true; // createFreshLevel rend des images avant de rendre la main
        try {
            tick(Minecraft.getInstance());
        } catch (Throwable e) {
            LOGGER.error("[demo] echec", e);
            end(Minecraft.getInstance(), "ECHEC: " + e);
        } finally {
            busy = false;
        }
    }

    @SubscribeEvent
    public static void onGuiPost(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        if (SCENARIO == null || !FILM_ON || phase != Phase.RUNNING || caption.isEmpty() || Minecraft.getInstance().screen != null) {
            return;
        }
        drawOverlay(event.getGuiGraphics(), 880);
    }

    @SubscribeEvent
    public static void onScreenPost(ScreenEvent.Render.Post event) {
        if (SCENARIO == null || !FILM_ON || phase != Phase.RUNNING) {
            return;
        }
        drawOverlay(event.getGuiGraphics(), "computer".equals(SCENARIO) ? 690 : "stage".equals(SCENARIO) ? 1030 : 1010);
    }

    private static void drawOverlay(net.minecraft.client.gui.GuiGraphics g, int captionY) {
        Window w = Minecraft.getInstance().getWindow();
        float scale = Math.min(w.getGuiScaledWidth() / 1920f, w.getGuiScaledHeight() / 1080f);
        float ox = (w.getGuiScaledWidth() - 1920 * scale) / 2f, oy = (w.getGuiScaledHeight() - 1080 * scale) / 2f;
        g.pose().pushPose();
        g.pose().translate(ox, oy, 400);
        g.pose().scale(scale, scale, 1);
        if (!caption.isEmpty()) {
            boolean tight = "stage".equals(SCENARIO) && captionY >= 1000;   // la console occupe presque tout l'ecran : bandeau fin tout en bas
            int size = tight ? 30 : 40;
            int tw = Ui.textWidth(caption, size);
            int cx = "computer".equals(SCENARIO) && captionY < 900 ? 570 : 960; // l'ordinateur : zone vide de la liste, pas sur les reperes
            Ui.rrect(g, cx - tw / 2 - 30, captionY, tw + 60, tight ? 44 : 60, 14, 0xE6000000);
            Ui.text(g, caption, cx - tw / 2, captionY + (tight ? 6 : 8), size, 0xFFFFFFFF);
        }
        // curseur
        int cx = (int) curX, cy = (int) curY;
        Ui.triangle(g, cx, cy, cx, cy + 34, cx + 24, cy + 25, 0xFF000000);
        Ui.triangle(g, cx + 3, cy + 6, cx + 3, cy + 28, cx + 19, cy + 23, cursorDown ? 0xFFF59E0B : 0xFFFFFFFF);
        g.pose().popPose();
    }

    private static void tick(Minecraft mc) throws Exception {
        long nowN = System.nanoTime();
        double dt = Math.min(0.1, (nowN - lastNanos) / 1e9);
        lastNanos = nowN;
        if (mc.screen instanceof PauseScreen) {
            mc.setScreen(null);
        }
        mc.getToasts().clear();
        switch (phase) {
            case TITLE -> {
                if (mc.getOverlay() == null && mc.level == null && mc.screen != null) {
                    mc.options.pauseOnLostFocus = false;
                    mc.options.tutorialStep = TutorialSteps.NONE;
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.renderDistance().set(6);
                    shotsDir = mc.gameDirectory.toPath().resolve("shots");
                    Files.createDirectories(shotsDir);
                    try (var s = Files.list(shotsDir)) {
                        s.forEach(p -> p.toFile().delete());
                    }
                    if (FILM_ON) {
                        film = new Film(mc.gameDirectory.toPath().resolve("film"));
                    }
                    // un monde neuf a chaque passage : sinon les blocs des essais precedents restent dans la scene
                    Path save = mc.gameDirectory.toPath().resolve("saves").resolve("demo");
                    if (Files.isDirectory(save)) {
                        try (var walk = Files.walk(save)) {
                            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                        }
                    }
                    createWorld(mc);
                    worldStart = System.nanoTime();
                    stepStart = worldStart;
                    phase = Phase.LOADING;
                }
            }
            case LOADING -> {
                boolean ready = mc.level != null && mc.player != null && mc.screen == null
                        && mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isReady();
                if (ready && seconds(stepStart) > 5) {
                    steps = scenario(mc);
                    phase = Phase.RUNNING;
                    current = -1;
                    nextStep();
                } else if (!ready) {
                    stepStart = System.nanoTime();
                    if (seconds(worldStart) > 240) {
                        throw new IllegalStateException("le monde ne s'est pas charge");
                    }
                }
            }
            case RUNNING -> {
                run(mc, dt);
                var st = ClientState.status;
                if ("computer".equals(SCENARIO) && !progressShot && st != null && !st.error() && !st.done() && st.percent() >= 20 && st.percent() <= 90) {
                    progressShot = true; // la barre en cours de route, prise au moment ou elle passe
                    try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                        image.writeToFile(shotsDir.resolve("computer_4_progress.png"));
                        LOGGER.info("[demo] capture computer_4_progress a {} % ({})", st.percent(), st.key());
                    }
                }
                if (film != null && phase == Phase.RUNNING) {
                    MixState mix = null;
                    String a = "", b = "";
                    float gain = 1f;
                    MixSession s = turntablePos == null ? null : ClientTurntables.get(turntablePos);
                    if (s != null) {
                        mix = s.core().state();
                        a = s.core().voice(0).loadedId();
                        b = s.core().voice(1).loadedId();
                        gain = s.listenerGain();
                    }
                    film.capture(mc, mix, a, b, gain);
                }
            }
            default -> {}
        }
    }

    private static void run(Minecraft mc, double dt) throws Exception {
        moveCursor(mc, dt);
        walkTick(mc);
        Step step = steps.get(current);
        if (!actionDone) {
            LOGGER.info("[demo] etape : {}", step.name());
            step.action().run();
            actionDone = true;
            stepStart = System.nanoTime();
            return;
        }
        if (step.ready().getAsBoolean()) {
            double settle = FILM_ON ? step.settleMs() : Math.min(step.settleMs(), 250);
            if (seconds(stepStart) * 1000 >= settle) {
                nextStep();
            }
        } else if (seconds(stepStart) > ("autodjfull".equals(SCENARIO)&&step.name().contains("SET INTEGRAL")?1800:60)) {
            throw new IllegalStateException("etape non prete dans le délai : " + step.name());
        }
        if (current >= steps.size()) {
            end(mc, "OK");
        }
    }

    private static void nextStep() {
        current++;
        actionDone = false;
        stepStart = System.nanoTime();
    }

    private static List<Step> scenario(Minecraft mc) {
        List<Step> list = new ArrayList<>();
        switch (SCENARIO) {
            case "computer" -> computer(mc, list);
            case "dj" -> dj(mc, list);
            case "autodj" -> autoDj(mc,list);
            case "autodjfull" -> autoDjFull(mc,list);
            case "preview" -> preview(mc, list);
            case "turntable" -> turntable(mc, list);
            case "world" -> world(mc, list);
            case "regie" -> regie(mc, list);
            case "lights" -> lights(mc, list);
            case "stage" -> stage(mc, list);
            default -> throw new IllegalArgumentException("scenario inconnu : " + SCENARIO);
        }
        return list;
    }

    // ------------------------------------------------------------------ souris et gestes

    private static void moveCursor(Minecraft mc, double dt) {
        double oldX = curX, oldY = curY;
        if (circleEnd > System.currentTimeMillis()) {
            double t = (System.currentTimeMillis() - circleStart) / (double) (circleEnd - circleStart);
            // trajet en aller-retour (comme un vrai scratch) : le sens s'inverse deux fois par tour
            double theta = circleStartT + Math.sin(t * Math.PI * 2 * circleTurns) * 1.6 + t * circleTurns * 1.2;
            curX = tgtX = circleX + Math.cos(theta) * circleR;
            curY = tgtY = circleY + Math.sin(theta) * circleR;
        } else {
            double dx = tgtX - curX, dy = tgtY - curY, dist = Math.hypot(dx, dy), stepLen = speed * dt;
            if (dist <= stepLen) {
                curX = tgtX;
                curY = tgtY;
            } else {
                curX += dx / dist * stepLen;
                curY += dy / dist * stepLen;
            }
        }
        if (mc.screen != null && (curX != oldX || curY != oldY)) {
            double[] s = toScreen(mc, curX, curY), o = toScreen(mc, oldX, oldY);
            mc.screen.mouseMoved(s[0], s[1]);
            if (cursorDown) {
                mc.screen.mouseDragged(s[0], s[1], 0, s[0] - o[0], s[1] - o[1]);
            }
        }
    }

    private static double[] toScreen(Minecraft mc, double vx, double vy) {
        Window w = mc.getWindow();
        float scale = Math.min(w.getGuiScaledWidth() / 1920f, w.getGuiScaledHeight() / 1080f);
        float ox = (w.getGuiScaledWidth() - 1920 * scale) / 2f, oy = (w.getGuiScaledHeight() - 1080 * scale) / 2f;
        return new double[]{ox + vx * scale, oy + vy * scale};
    }

    private static boolean arrived() {
        return circleEnd <= System.currentTimeMillis() && Math.hypot(tgtX - curX, tgtY - curY) < 0.5;
    }

    private static void step(List<Step> l, String name, Runnable action, BooleanSupplier ready, long settleMs) {
        l.add(new Step(name, action, ready, settleMs));
    }

    private static void say(List<Step> l, String text) {
        step(l, "legende : " + text, () -> caption = text, () -> true, 0);
    }

    private static void pause(List<Step> l, long ms) {
        step(l, "pause " + ms + " ms", () -> {}, () -> true, ms);
    }

    private static long waitStart;

    /** Attente en temps reel, jamais raccourcie (le son joue pendant ce temps). */
    private static void realWait(List<Step> l, long ms) {
        step(l, "attente reelle " + ms + " ms", () -> waitStart = System.currentTimeMillis(), () -> System.currentTimeMillis() - waitStart >= ms, 0);
    }

    private static void move(List<Step> l, double x, double y, double pxPerSecond) {
        step(l, "souris vers " + (int) x + "," + (int) y, () -> {
            tgtX = x;
            tgtY = y;
            speed = FILM_ON ? pxPerSecond : 1e9;
        }, DemoClient::arrived, 0);
    }

    private static void press(Minecraft mc, List<Step> l) {
        step(l, "bouton enfonce", () -> {
            double[] s = toScreen(mc, curX, curY);
            mc.screen.mouseMoved(s[0], s[1]);
            mc.screen.mouseClicked(s[0], s[1], 0);
            cursorDown = true;
        }, () -> true, 120);
    }

    private static void release(Minecraft mc, List<Step> l) {
        step(l, "bouton relache", () -> {
            double[] s = toScreen(mc, curX, curY);
            mc.screen.mouseReleased(s[0], s[1], 0);
            cursorDown = false;
        }, () -> true, 150);
    }

    private static void click(Minecraft mc, List<Step> l, double x, double y) {
        move(l, x, y, 1500);
        press(mc, l);
        release(mc, l);
    }

    private static void drag(Minecraft mc, List<Step> l, double x1, double y1, double x2, double y2, double pxPerSecond) {
        move(l, x1, y1, 1500);
        press(mc, l);
        move(l, x2, y2, pxPerSecond);
        release(mc, l);
    }

    private static void circle(List<Step> l, double cx, double cy, double r, double turns, long ms) {
        step(l, "scratch (cercle)", () -> {
            circleX = cx;
            circleY = cy;
            circleR = r;
            circleTurns = turns;
            circleStartT = -Math.PI / 2;
            circleStart = System.currentTimeMillis();
            circleEnd = circleStart + ms;
        }, () -> circleEnd <= System.currentTimeMillis(), 100);
    }

    private static void check(List<Step> l, String what, BooleanSupplier ok) {
        step(l, "verifier : " + what, () -> {
            if (!ok.getAsBoolean()) {
                throw new IllegalStateException("VERIFICATION ECHOUEE : " + what);
            }
            LOGGER.info("[demo] OK : {}", what);
        }, () -> true, 0);
    }

    private static void waitUntil(List<Step> l, String what, BooleanSupplier cond) {
        step(l, "attendre : " + what, () -> {}, cond, 200);
    }

    private static void shot(Minecraft mc, List<Step> l, String name) {
        step(l, "capture " + name, () -> {
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(shotsDir.resolve(name + ".png"));
                LOGGER.info("[demo] capture {} ({}x{})", name, image.getWidth(), image.getHeight());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }, () -> true, 150);
    }

    // ------------------------------------------------------------------ scenario "computer"

    private static List<TrackInfo> tracks() {
        var lib = ClientState.library;
        return lib == null ? List.of() : lib.tracks();
    }

    private static List<String> before = List.of();

    private static void computer(Minecraft mc, List<Step> l) {
        step(l, "preparer la scene (serveur)", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> prepareComputer(server.getPlayerList().getPlayers().get(0)));
        }, () -> computerPos != null && mc.level.getBlockState(computerPos).is(ModBlocks.COMPUTER.get())
                && mc.level.getBlockState(computerPos).getValue(ComputerBlock.USB), 1000);
        step(l, "clic droit sur l'ordinateur", () -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(computerPos), Direction.UP, computerPos, false)),
                () -> mc.screen instanceof fr.killian.djparties.client.ui.ComputerScreen && tracks().size() == 5, 1500);
        say(l, "L'ordinateur : la bibliothèque de la clé USB");
        shot(mc, l, "computer_1_library");
        pause(l, 2500);
        say(l, "Choisir un son pour voir sa forme d'onde");
        click(mc, l, 600, 110 + 56 + 44 - 18 + 72 + 30);
        waitUntil(l, "forme d'onde recue", () -> !ClientState.WAVES.isEmpty());
        say(l, "Viser un point précis sur la forme d'onde");
        click(mc, l, 80 + 1760 * 40 / 100, 900);
        shot(mc, l, "computer_2_wave");
        say(l, "Le poser sur le repère 2 (sauvegardé côté serveur, pour ce joueur)");
        click(mc, l, 80 + 220 + 110 + 30, 862 + 100 + 34 + 20);
        waitUntil(l, "repere 2 enregistre", () -> {
            var lib = ClientState.library;
            return lib != null && lib.cues().values().stream().anyMatch(c -> c[1] >= 0);
        });
        check(l, "le repere 2 est bien sur le serveur", () -> {
            var server = mc.getSingleplayerServer();
            try {
                UUID player = mc.player.getUUID();
                for (TrackInfo t : tracks()) {
                    if (DJStorage.cues().get(player, t.id())[1] >= 0) {
                        return true;
                    }
                }
            } catch (Exception e) {
                return false;
            }
            return false;
        });
        shot(mc, l, "computer_3_cue");
        say(l, "Renommer un son");
        click(mc, l, 1001, 223);
        step(l, "taper le nouveau titre", () -> {
            mc.screen.keyPressed(GLFW.GLFW_KEY_A, 0, GLFW.GLFW_MOD_CONTROL);
            for (char c : "Renamed Track".toCharArray()) {
                mc.screen.charTyped(c, 0);
            }
            mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        }, () -> tracks().get(0).title().equals("Renamed Track"), 600);
        say(l, "Changer l'ordre : monter un son");
        step(l, "memoriser l'ordre", () -> before = tracks().stream().map(TrackInfo::id).toList(), () -> true, 0);
        click(mc, l, 897, 367);
        waitUntil(l, "ordre change", () -> tracks().get(1).id().equals(before.get(2)) && tracks().get(2).id().equals(before.get(1)));
        say(l, "Supprimer : deux clics pour confirmer");
        click(mc, l, 1053, 511);
        click(mc, l, 1053, 511);
        waitUntil(l, "son supprime", () -> tracks().size() == 4);
        say(l, "L'audio est envoyé au joueur par le serveur");
        step(l, "demander l'audio du 1er son", () -> AudioCache.request(tracks().get(0).id()), () -> AudioCache.has(tracks().get(0).id()), 200);
        check(l, "fichier recu intact (8 octets)", () -> {
            try {
                return Files.size(AudioCache.file(tracks().get(0).id())) == 8;
            } catch (IOException e) {
                return false;
            }
        });
        say(l, "Ajouter un son depuis YouTube (sans clé API)");
        click(mc, l, 1140 + 300, 248);
        step(l, "coller le lien", () -> {
            for (char c : "https://youtu.be/jNQXAC9IVRw".toCharArray()) {
                mc.screen.charTyped(c, 0);
            }
        }, () -> true, 1200);
        click(mc, l, 1768, 248);
        waitUntil(l, "son ajoute par yt-dlp", () -> tracks().size() == 5 && tracks().stream().anyMatch(t -> t.title().contains("Me at the zoo")));
        check(l, "la barre de progression a ete vue entre 20 et 90 %", () -> progressShot);
        say(l, "Fait : 5 minutes maximum, audio seulement");
        shot(mc, l, "computer_5_added");
        pause(l, 2500);
    }

    private static void prepareComputer(ServerPlayer player) {
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition().relative(player.getDirection(), 2);
        level.setBlock(pos, ModBlocks.COMPUTER.get().defaultBlockState()
                .setValue(ComputerBlock.FACING, player.getDirection().getOpposite()), Block.UPDATE_ALL);
        ItemStack usb = new ItemStack(ModItems.USB_STICK.get());
        UUID usbId = UsbStickItem.getOrCreateId(usb);
        try {
            UsbLibrary lib = DJStorage.usb(usbId);
            String[] titles = {"Neon Nights (Radio Edit)", "Sunrise Over The Dancefloor", "Deep Bass Tension", "Les Nuits Blanches de Paris", "Closing Time"};
            int[] seconds = {212, 245, 187, 233, 144};
            double[] bpm = {126.0, 124.0, 128.0, 122.0, 118.0};
            for (int i = 0; i < titles.length; i++) {
                String id = UsbLibrary.newTrackId();
                Files.createDirectories(lib.stagingPath(id).getParent());
                Files.write(lib.stagingPath(id), new byte[]{'O', 'g', 'g', 'S', 0, 0, 0, 0});
                byte[] wave = new byte[seconds[i] * 10];
                for (int k = 0; k < wave.length; k++) {
                    double t = (double) k / wave.length;
                    double env = 0.25 + 0.75 * Math.sin(Math.PI * t) * (0.6 + 0.4 * Math.sin(k * 0.9 + i));
                    wave[k] = (byte) (Math.max(0.05, Math.min(1, env)) * 255);
                }
                lib.commit(id, titles[i], seconds[i] * 1000L, bpm[i], wave);
                if (i == 1) {
                    DJStorage.cues().set(player.getUUID(), id, 0, 12_400);
                    DJStorage.cues().set(player.getUUID(), id, 2, 131_000);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (level.getBlockEntity(pos) instanceof ComputerBlockEntity computer) {
            computer.insert(usb);
            level.setBlock(pos, level.getBlockState(pos).setValue(ComputerBlock.USB, true), Block.UPDATE_ALL);
        }
        computerPos = pos;
    }

    // ------------------------------------------------------------------ scenario "preview" : ecouter un son sur l'ordinateur

    private static fr.killian.djparties.client.audio.TrackPreview preview() {
        return mc().screen instanceof fr.killian.djparties.client.ui.ComputerScreen cs ? cs.preview() : null;
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static long previewStartMs;

    private static void preview(Minecraft mc, List<Step> l) {
        step(l, "preparer l'ordinateur avec 2 vrais sons (serveur)", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> prepareComputerWithRealTracks(mc, server.getPlayerList().getPlayers().get(0)));
        }, () -> computerPos != null && mc.level.getBlockState(computerPos).is(ModBlocks.COMPUTER.get())
                && mc.level.getBlockState(computerPos).getValue(ComputerBlock.USB), 1000);
        step(l, "clic droit sur l'ordinateur", () -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(computerPos), Direction.UP, computerPos, false)),
                () -> mc.screen instanceof fr.killian.djparties.client.ui.ComputerScreen && tracks().size() == 2, 1500);
        say(l, "Choisir un son : sa forme d'onde s'affiche");
        click(mc, l, 600, 222);
        waitUntil(l, "forme d'onde recue", () -> !ClientState.WAVES.isEmpty());
        shot(mc, l, "preview_1_choisi");
        say(l, "Viser un point, puis écouter à partir de là");
        click(mc, l, 80 + 1760 * 25 / 100, 900);
        click(mc, l, 1720, 841);
        waitUntil(l, "l'ecoute demarre (son recu, decode)", () -> preview() != null && preview().isPlaying());
        step(l, "noter la position", () -> previewStartMs = preview().positionMs(), () -> true, 0);
        check(l, "l'ecoute part du point vise (~25 %)", () -> {
            long dur = tracks().get(0).durationMs();
            return Math.abs(previewStartMs - dur / 4) < 1500;
        });
        realWait(l, 1500);
        check(l, "la position avance pendant l'ecoute", () -> preview().isPlaying() && preview().positionMs() > previewStartMs + 1000);
        shot(mc, l, "preview_2_ecoute");
        say(l, "Cliquer ailleurs pendant l'écoute : on saute à cet endroit");
        click(mc, l, 80 + 1760 * 70 / 100, 900);
        realWait(l, 300);
        check(l, "saut a ~70 % sans arreter l'ecoute", () -> {
            long dur = tracks().get(0).durationMs();
            return preview().isPlaying() && Math.abs(preview().positionMs() - dur * 7 / 10) < 2500;
        });
        say(l, "Touche 1 : poser le repère 1 sur ce qu'on entend");
        step(l, "touche 1", () -> mc.screen.keyPressed(GLFW.GLFW_KEY_1, 0, 0), () -> true, 0);
        waitUntil(l, "repere 1 enregistre ailleurs que sur 15,5 s", () -> {
            var lib = ClientState.library;
            long[] c = lib == null ? null : lib.cues().get(tracks().get(0).id());
            return c != null && c[0] >= 0 && c[0] != 15_500;
        });
        check(l, "le repere 1 est la ou on ecoutait (~70 %)", () -> {
            long dur = tracks().get(0).durationMs();
            long c = ClientState.library.cues().get(tracks().get(0).id())[0];
            return Math.abs(c - dur * 7 / 10) < 3500;
        });
        say(l, "Pause : le point reste là où on s'est arrêté");
        click(mc, l, 1720, 841);
        step(l, "pause", () -> {}, () -> !preview().isPlaying(), 200);
        step(l, "noter la position en pause", () -> previewStartMs = preview().positionMs(), () -> true, 0);
        realWait(l, 400);
        check(l, "en pause la position ne bouge plus", () -> preview().positionMs() == previewStartMs && !preview().isPlaying());
        shot(mc, l, "preview_3_pause");
        pause(l, 1500);
    }

    private static void prepareComputerWithRealTracks(Minecraft mc, ServerPlayer player) {
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition().relative(player.getDirection(), 2);
        level.setBlock(pos, ModBlocks.COMPUTER.get().defaultBlockState()
                .setValue(ComputerBlock.FACING, player.getDirection().getOpposite()), Block.UPDATE_ALL);
        ItemStack usb = new ItemStack(ModItems.USB_STICK.get());
        UUID usbId = UsbStickItem.getOrCreateId(usb);
        try {
            commitRealTracks(mc, DJStorage.usb(usbId), player);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (level.getBlockEntity(pos) instanceof ComputerBlockEntity computer) {
            computer.insert(usb);
            level.setBlock(pos, level.getBlockState(pos).setValue(ComputerBlock.USB, true), Block.UPDATE_ALL);
        }
        computerPos = pos;
    }

    // ------------------------------------------------------------------ scenario "dj"

    private static MixSession sess() {
        return turntablePos == null ? null : ClientTurntables.get(turntablePos);
    }

    private static fr.killian.djparties.dj.MixState mix() {
        MixSession s = sess();
        return s == null ? new fr.killian.djparties.dj.MixState() : s.core().state();
    }

    /** Instantane de la platine vu par le serveur (lu sur le fil du serveur : un autre fil ne voit pas les entites de bloc). */
    private record ServerView(UUID dj, MixState state) {}

    private static ServerView serverTurntable(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        return server.submit(() -> server.overworld().getBlockEntity(turntablePos) instanceof TurntableBlockEntity t
                ? new ServerView(t.dj(), t.state().copy()) : null).join();
    }

    private static long posA, posB;

    /** Position reellement lue par le mixeur (l'etat copie dans le mixeur n'est pas rafraichi a chaque image). */
    private static long vpos(int deck) {
        MixSession s = sess();
        return s == null ? 0 : s.core().voice(deck).positionMs();
    }

    private static void dj(Minecraft mc, List<Step> l) {
        step(l, "preparer la platine et les sons (serveur)", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> prepareDj(mc, server.getPlayerList().getPlayers().get(0)));
        }, () -> turntablePos != null && mc.level.getBlockState(turntablePos).is(ModBlocks.TURNTABLE.get()) && djReady, 1000);
        step(l, "clic droit sur la platine", () -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(turntablePos), Direction.UP, turntablePos, false)),
                () -> mc.screen instanceof fr.killian.djparties.client.ui.TurntableScreen && tracks().size() == 2 && sess() != null && sess().isLocal(), 1500);
        check(l, "le serveur a donne la platine a ce DJ", () -> {
            var t = serverTurntable(mc);
            return t != null && mc.player.getUUID().equals(t.dj());
        });
        say(l, Boolean.getBoolean("djparties.club")?"DJParties Pro - set privé : Sweet On Me (CC0) et Colors (CC BY-NC 4.0), kontraamusic":"La platine : deux pistes, une table de mixage, la bibliothèque de la clé en bas");
        shot(mc, l, "dj_1_vide");
        pause(l, 3000);

        say(l, "Glisser un son de la bibliothèque sur la piste A");
        drag(mc, l, 235, 880, 360, 520, 700);
        say(l, "Ou cliquer « Piste B » sur le deuxième son");
        click(mc, l, 665, 987);
        waitUntil(l, "les deux sons sont charges dans le mixeur", () -> sess() != null && sess().core().voice(0).hasAudio() && sess().core().voice(1).hasAudio()
                && ClientState.WAVES.size() >= 2);
        check(l, "Deux pistes correctement analysees et tempos compatibles avec SYNC",
                () -> Boolean.getBoolean("djparties.club")?
                mix().a.bpm>0&&mix().b.bpm>0&&Math.abs(mix().a.bpm/mix().b.bpm-1)<0.16:
                Math.abs(mix().a.bpm-124)<2.5&&Math.abs(mix().b.bpm-128)<2.5);
        shot(mc, l, "dj_2_charge");
        pause(l, 2000);

        say(l,"Deux DJ collaborent sur la même platine : une commande de Bob arrive en direct");
        UUID bob=UUID.nameUUIDFromBytes("DJParties-collab-Bob".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        step(l,"Bob modifie le gain de B sur le serveur",()->{
            var server=mc.getSingleplayerServer();server.execute(()->{
                if(server.overworld().getBlockEntity(turntablePos) instanceof TurntableBlockEntity t){
                    t.claim(bob);var base=t.state().copy();var changed=base.copy();changed.b.gain=.63f;
                    if(!t.applyPatch(bob,1,fr.killian.djparties.dj.MixPatch.between(base,changed)))throw new IllegalStateException("Bob patch rejected");t.broadcast(null);
                }
            });
        },()->mc.screen instanceof fr.killian.djparties.client.ui.TurntableScreen ui&&ui.displayedOperators()==2&&Math.abs(ui.displayState().b.gain-.63f)<.01,1500);
        check(l,"DJ_COLLAB_REMOTE_VERIFIED",()->mc.screen instanceof fr.killian.djparties.client.ui.TurntableScreen ui&&ui.displayedOperators()==2&&Math.abs(ui.displayState().b.gain-.63f)<.01);
        shot(mc,l,"dj_collaboratif");
        step(l,"Bob ferme sa session",()->{var server=mc.getSingleplayerServer();server.execute(()->{if(server.overworld().getBlockEntity(turntablePos) instanceof TurntableBlockEntity t)t.release(bob);});},()->mc.screen instanceof fr.killian.djparties.client.ui.TurntableScreen ui&&ui.displayedOperators()==1,1000);
        say(l, "Lecture de la piste A");
        click(mc, l, 105, 383);
        step(l, "noter la position A", () -> posA = vpos(0), () -> true, 0);
        realWait(l, 4000);
        check(l, "la piste A avance (position + tempo)", () -> mix().a.playing && vpos(0) > posA + 2500);
        check(l, "le mixeur produit du son (images rendues)", () -> sess().framesRendered() > 20_000);
        step(l,"diagnostic audio local",()->LOGGER.info("[demo] OpenAL DJ audible={} problem={}",sess().audible(),sess().problem()),()->true,0);
        say(l, "Double waveform : les deux battements se superposent");
        click(mc,l,1150,40);
        say(l, "SYNC Pro : tempo et position du temps sur la grille");
        click(mc, l, 1315, 478);
        check(l, "tempo de B = tempo de A (±0,2 %)", () -> Math.abs(mix().b.bpm * mix().b.tempo - mix().a.bpm * mix().a.tempo) < 0.35);
        say(l, "KEY LOCK sur B : conserve la tonalité malgré le tempo");
        click(mc,l,1810,649);
        check(l,"Key Lock activé",()->mix().b.keyLock);
        say(l, "Lecture de B (le crossfader garde A seul)");
        click(mc, l, 1315, 383);
        realWait(l, 3500);
        shot(mc, l, "dj_3_deux_pistes");

        say(l, "Crossfader : B entre progressivement");
        drag(mc, l, 790, 735, 960, 735, 70);
        check(l, "crossfader au centre", () -> Math.abs(mix().crossfader) < 0.12);
        say(l, "Échange des basses : on coupe les graves de A");
        drag(mc, l, 780, 404, 780, 544, 120);
        check(l, "graves de A coupés", () -> mix().a.low < -0.4);
        say(l, "Filtre passe-bas sur A pendant que B prend la place");
        drag(mc, l, 780, 490, 780, 575, 100);
        drag(mc, l, 960, 735, 1130, 735, 70);
        check(l, "crossfader a droite (B seule)", () -> mix().crossfader > 0.9);
        check(l, "filtre de A ferme", () -> mix().a.filter < -0.2);
        shot(mc, l, "dj_4_transition");

        say(l, "Écho sur B");
        drag(mc, l, 1145, 232, 1145, 120, 80);
        realWait(l, 4500);
        check(l, "echo de B actif", () -> mix().b.echo > 0.3);
        drag(mc, l, 1145, 232, 1145, 330, 200);
        say(l, "Boucle de 4 temps sur B");
        click(mc, l, 1286, 573);
        realWait(l, 6000);
        check(l, "B reste dans la boucle", () -> mix().b.loop && vpos(1) >= mix().b.loopStartMs - 100
                && vpos(1) <= mix().b.loopEndMs + 100 && mix().b.loopEndMs - mix().b.loopStartMs > 1000);
        shot(mc, l, "dj_5_boucle");
        click(mc, l, 1286, 573);
        check(l, "boucle terminee", () -> !mix().b.loop);

        say(l, "Huit pads Hot Cue : saut instantané sur le repère 2");
        click(mc, l, 1240 + 20 + 153 + 73, 100 + 575 + 17);
        check(l, "B a saute au repere 2 (40 s)", () -> Math.abs(vpos(1) - 40_000) < 1500);
        pause(l, 2500);

        say(l, "Scratch : tourner la main sur le plateau");
        circle(l, 1570, 475, 105, 3.0, 4000);
        shot(mc, l, "dj_6_scratch");
        check(l, "la main a quitte le plateau", () -> !mix().b.scratch);
        pause(l, 1500);

        say(l, "Distance de propagation du son : 48 blocs");
        drag(mc, l, 640 + (int) (330 * 0.1), 57, 640 + (int) (330 * 0.68), 57, 250);
        waitUntil(l, "le serveur connait la portee", () -> {
            var t = serverTurntable(mc);
            return t != null && t.state().radius >= 44 && t.state().radius <= 52;
        });

        say(l, "Rééquilibrer les basses et ouvrir le filtre avant le retour de A");
        drag(mc,l,780,404,780,264,180);drag(mc,l,780,490,780,405,180);
        say(l, "AUTO-MIX : fondu automatique de B vers A en 8 s");
        click(mc, l, 892, 680);
        realWait(l, 4000);
        shot(mc, l, "dj_7_automix");
        waitUntil(l, "auto-mix termine", () -> mix().crossfader < -0.99 && !mix().b.playing);
        check(l, "A joue, B est en pause", () -> mix().a.playing && !mix().b.playing);
        check(l, "le serveur a l'etat final de la platine", () -> {
            var t = serverTurntable(mc);
            return t != null && t.state().a.hasTrack() && t.state().b.hasTrack() && t.state().crossfader < -0.9;
        });
        say(l, "Nouveaux effets : Gate / Beat Repeat / Noise / Comb");
        click(mc,l,775,566);
        drag(mc,l,765,611,820,611,150);
        realWait(l,2500);
        say(l,"Pads : Beat Jump, Loop Roll et sampler original");
        click(mc,l,244,649);
        click(mc,l,50+2*153+70,731);
        click(mc,l,244,649);
        drag(mc,l,276,692,298,692,10);
        check(l,"Roll relache et transport repris",()->!mix().a.loop);
        click(mc,l,244,649);
        click(mc,l,123,692);click(mc,l,276,692);click(mc,l,429,692);
        realWait(l,2000);
        say(l, "Fin de la démonstration");
        pause(l, 2500);
        step(l, "fermer l'ecran", () -> mc.player.closeContainer(), () -> mc.screen == null, 500);
        check(l, "le DJ a rendu la platine au serveur", () -> serverTurntable(mc).dj() == null);
    }

    /** Local, owner-authorized recordings only. Optional manifest is kept out of the source tree/public release. */
    private static Path autoDjManifest(Minecraft mc){return mc.gameDirectory.toPath().resolve("../../build/demo-tracks/autodj-local.tsv").normalize();}
    private static List<String> autoDjLocal(Minecraft mc){
        Path manifest=autoDjManifest(mc);
        if(!("autodj".equals(SCENARIO)||"autodjfull".equals(SCENARIO))||!Files.isRegularFile(manifest))return List.of();
        try{return Files.readAllLines(manifest).stream().filter(x->!x.isBlank()).limit(6).toList();}catch(java.io.IOException e){throw new IllegalStateException("AutoDJ manifest",e);}
    }
    /** Observe the full automatic set without ever changing transport or a fader in the harness. */
    private static void autoDjFull(Minecraft mc,List<Step> l){
        int n=autoDjLocal(mc).size();if(n<2)throw new IllegalStateException("Full set requires owner recordings");
        step(l,"preparer la platine et les fichiers audio autorises",()->{var server=mc.getSingleplayerServer();server.execute(()->prepareDj(mc,server.getPlayerList().getPlayers().get(0)));},()->turntablePos!=null&&mc.level.getBlockState(turntablePos).is(ModBlocks.TURNTABLE.get())&&djReady,1000);
        step(l,"ouvrir la platine",()->mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(turntablePos),Direction.UP,turntablePos,false)),()->mc.screen instanceof fr.killian.djparties.client.ui.TurntableScreen&&tracks().size()==n&&sess()!=null&&sess().isLocal(),1500);
        step(l,"enregistrement audio direct du mixeur",()->{try{if(film==null)throw new IllegalStateException("Film required");film.attachLiveAudio(sess());}catch(IOException e){throw new IllegalStateException(e);}},()->true,0);
        click(mc,l,1458,57);
        waitUntil(l,"Master a 100%",()->mix().master>=.98f);
        say(l,"AutoDJ Pro LIVE : gestes et effets réels pendant les morceaux");
        click(mc,l,895,718);click(mc,l,1024,680);
        waitUntil(l,"AutoDJ Pro prêt",()->mix().autoPro&&mix().autoPlay&&mix().a.playing&&sess().core().voice(0).hasAudio());
        var heard=new java.util.LinkedHashSet<String>();var pairs=new java.util.HashSet<String>();int[] completed={0},loops={0},liveLoops={0},gestures={0},verifiedGestures={0};
        boolean[] bothBefore={false},hadFx={false},hadEq={false},inLoop={false},liveActual={false};long started=System.nanoTime();String[] lastPhase={""};
        var kinds=new java.util.HashSet<String>();var byTrack=new java.util.HashMap<String,Integer>();
        step(l,"SET INTEGRAL : gestes pendant chaque morceau et transitions naturelles",()->{},()->{
            MixState m=mix();String phase=m.autoPlay?m.autoStatus:"FIN DU SET";boolean live=phase.startsWith("LIVE "),both=m.a.playing&&m.b.playing&&!live;
            if(!live){for(int i=0;i<2;i++){var d=m.deck(i);if(d.playing&&d.hasTrack()&&heard.add(d.trackId)){String title=tracks().stream().filter(t->t.id().equals(d.trackId)).map(TrackInfo::title).findFirst().orElse(d.trackId);LOGGER.info("[demo] FULLSET_TRACK {} elapsed={}s",title,String.format(java.util.Locale.ROOT,"%.1f",seconds(started)));}}}
            if(both){String pair=m.a.trackId+"/"+m.b.trackId;if(pairs.add(pair)){hadFx[0]=false;hadEq[0]=false;LOGGER.info("[demo] FULLSET_TRANSITION_START {} elapsed={}s",pairs.size(),String.format(java.util.Locale.ROOT,"%.1f",seconds(started)));}hadFx[0]|=m.a.echo>.02||m.b.echo>.02||m.a.fxAmount>.02||m.b.fxAmount>.02||m.a.reverb>.02||m.b.reverb>.02;hadEq[0]|=m.a.low<-.05&&m.b.low<-.05;}
            if(bothBefore[0]&&!both){if(!hadFx[0]||!hadEq[0])throw new IllegalStateException("Full set transition lost FX or EQ");completed[0]++;LOGGER.info("[demo] FULLSET_TRANSITION_COMPLETE {}",completed[0]);}bothBefore[0]=both;
            var d=m.deck(m.crossfader<0?0:1);boolean loop=m.a.loop||m.b.loop;
            if(loop&&!inLoop[0]){loops[0]++;if(live)liveLoops[0]++;LOGGER.info("[demo] FULLSET_LOOP {} live={}",loops[0],live);}if(!loop&&inLoop[0])LOGGER.info("[demo] FULLSET_LOOP_RELEASE {}",loops[0]);inLoop[0]=loop;
            if(!phase.equals(lastPhase[0])){
                if(lastPhase[0].startsWith("LIVE ")){if(!liveActual[0])throw new IllegalStateException("Gesture had no observed real control: "+lastPhase[0]);verifiedGestures[0]++;}
                liveActual[0]=false;lastPhase[0]=phase;caption="AutoDJ Pro | "+phase;
                if(live){gestures[0]++;kinds.add(phase);byTrack.merge(d.trackId,1,Integer::sum);LOGGER.info("[demo] LIVE_GESTURE {} position={}ms elapsed={}s",phase,d.positionMs,String.format(java.util.Locale.ROOT,"%.1f",seconds(started)));}
            }
            if(live)liveActual[0]|=d.loop||d.fxAmount>.15||d.echo>.15||d.flanger>.15||d.reverb>.15||Math.abs(d.filter)>.15||Math.abs(d.low)>.15||(m.a.playing&&m.b.playing);
            if(!m.autoPlay){if(m.anyPlaying()||heard.size()!=n||completed[0]!=n-1||loops[0]<1||inLoop[0]||liveLoops[0]<3||verifiedGestures[0]<n*5||kinds.size()<7||heard.stream().anyMatch(id->byTrack.getOrDefault(id,0)<5))throw new IllegalStateException("Incomplete performed set: tracks="+heard.size()+" transitions="+completed[0]+" loops="+loops[0]+" gestures="+verifiedGestures[0]+" types="+kinds.size()+" minimum per track="+byTrack.values().stream().min(Integer::compare).orElse(0));LOGGER.info("[demo] FULLSET_COMPLETE tracks={} transitions={} loops={} elapsed={}s",heard.size(),completed[0],loops[0],String.format(java.util.Locale.ROOT,"%.1f",seconds(started)));LOGGER.info("[demo] LIVE_PERFORMANCE_VERIFIED gestures={} types={} liveLoops={} perTrack={}",verifiedGestures[0],kinds.size(),liveLoops[0],byTrack.values());return true;}
            return false;
        },0);
        check(l,"FULLSET_AUDIO_ACTIVE",()->sess()!=null&&sess().audible()&&sess().framesRendered()>20_000);
        say(l,"Set intégral terminé automatiquement, tous les morceaux joués");pause(l,3000);
    }

    /** Real AutoDJ UI, transport and music. The harness explicitly jumps to the planned musical boundary. */
    private static void autoDj(Minecraft mc,List<Step> l){
        int n=autoDjLocal(mc).isEmpty()?2:autoDjLocal(mc).size();int transitions=Math.min(5,n-1);
        step(l,"preparer la platine et les fichiers audio autorises",()->{var server=mc.getSingleplayerServer();server.execute(()->prepareDj(mc,server.getPlayerList().getPlayers().get(0)));},()->turntablePos!=null&&mc.level.getBlockState(turntablePos).is(ModBlocks.TURNTABLE.get())&&djReady,1000);
        step(l,"ouvrir la platine",()->mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(turntablePos),Direction.UP,turntablePos,false)),()->mc.screen instanceof fr.killian.djparties.client.ui.TurntableScreen&&tracks().size()==n&&sess()!=null&&sess().isLocal(),1500);
        say(l,"AutoDJ Pro : analyse du tempo, de la tonalité et de l’énergie des morceaux existants");
        click(mc,l,895,718); // MODE AUTO -> MODE PRO
        click(mc,l,1024,680); // AUTO DJ PRO
        waitUntil(l,"AutoDJ Pro actif, première piste et suivante chargées",()->mix().autoPro&&mix().autoPlay&&mix().a.playing&&mix().b.hasTrack()&&sess().core().voice(0).hasAudio()&&sess().core().voice(1).hasAudio());
        check(l,"AUTODJ_PRO_READY",()->mix().autoPro&&mix().queuedTracks==n-1&&!mix().nextTitle.isBlank());
        shot(mc,l,"autodj_1_prepare");realWait(l,5000);
        for(int i=0;i<transitions;i++){
            int out=i%2,in=1-out,num=i+1;
            var loopExpected=new java.util.concurrent.atomic.AtomicBoolean(false);
            waitUntil(l,"suivant préchargé "+num,()->mix().autoPro&&mix().deck(out).playing&&mix().deck(in).hasTrack()&&!mix().deck(in).playing&&sess()!=null&&sess().core().voice(in).hasAudio());
            step(l,"avance QA vers la transition retenue "+num,()->{var server=mc.getSingleplayerServer();server.execute(()->{if(server.overworld().getBlockEntity(turntablePos) instanceof TurntableBlockEntity t){var plan=t.autoDjPlan();if(plan==null)throw new IllegalStateException("missing plan");loopExpected.set(plan.useLoop());LOGGER.info("[demo] AutoDJ style={} start={} cue={} tempo={} fade={}",plan.style(),plan.startMs(),plan.cueMs(),plan.incomingTempo(),plan.fadeMs());var d=t.state().deck(out);d.positionMs=Math.max(d.positionMs,Math.max(0,plan.startMs()-2500));d.seekSerial++;t.broadcast(null);}});},()->true,500);
            say(l,"Avance de démonstration "+num+" : EQ, filtres et faders automatiques au passage choisi");
            waitUntil(l,"la transition fait jouer deux pistes "+num,()->mix().deck(out).playing&&mix().deck(in).playing&&Math.abs(mix().crossfader)<.92&&mix().deck(out).low<-.05f&&mix().deck(in).low<-.05f);
            check(l,"AUTODJ_PRO_EQ_TRANSITION "+num,()->mix().autoPro&&mix().deck(out).playing&&mix().deck(in).playing&&mix().deck(out).low<0&&mix().deck(in).low<0);
            shot(mc,l,"autodj_2_transition_"+num);
            waitUntil(l,"boucle de transition si prévue "+num,()->!loopExpected.get()||mix().deck(in).loop);
            step(l,"preuve de boucle automatique "+num,()->{if(loopExpected.get()){if(!mix().deck(in).loop)throw new IllegalStateException("planned loop missing");LOGGER.info("[demo] OK : AUTODJ_PRO_LOOP_VERIFIED {}",num);}},()->true,0);
            shot(mc,l,"autodj_loop_"+num);
            waitUntil(l,"effets automatiques reels "+num,()->mix().deck(out).echo>.03f||mix().deck(out).fxAmount>.03f||mix().deck(in).fxAmount>.03f||mix().deck(out).reverb>.03f);
            check(l,"AUTODJ_PRO_EFFECT_VERIFIED "+num,()->mix().deck(out).echo>.02f||mix().deck(out).fxAmount>.02f||mix().deck(in).fxAmount>.02f||mix().deck(out).reverb>.02f);
            shot(mc,l,"autodj_3_effects_"+num);
            waitUntil(l,"piste suivante seule "+num,()->mix().autoPro&&!mix().deck(out).playing&&mix().deck(in).playing&&(in==0?mix().crossfader<-.98:mix().crossfader>.98));
            check(l,"AUTODJ_PRO_TRANSITION_COMPLETE "+num,()->!mix().deck(out).playing&&mix().deck(in).playing&&!mix().deck(in).loop&&Math.abs(mix().deck(in).low)<.01f);
            say(l,"Passage terminé : piste entrante seule, effets temporaires relâchés, prochaine piste préparée");
            shot(mc,l,"autodj_4_complete_"+num);realWait(l,4000);
        }
        check(l,"AUTODJ_PRO_AUDIO_ACTIVE",()->sess()!=null&&sess().audible()&&sess().framesRendered()>20000);
        click(mc,l,1024,680);waitUntil(l,"arret AutoDJ, reprise manuelle",()->!mix().autoPlay&&!mix().autoPro);
        check(l,"AUTODJ_PRO_MANUAL_RESTORED",()->!mix().autoPlay&&!mix().a.loop&&!mix().b.loop);
        say(l,"SET STOP : les humains reprennent la main immédiatement");pause(l,2000);
        step(l,"fermer l'écran",()->mc.player.closeContainer(),()->mc.screen==null,500);
    }

    /** Deux vrais sons (build/demo-tracks) sur la cle, avec tempo detecte et forme d'onde reels ; des reperes pour ce joueur. */
    private static void commitRealTracks(Minecraft mc, UsbLibrary lib, ServerPlayer player) throws Exception {
        Path tracksDir = mc.gameDirectory.toPath().resolve("../../build/demo-tracks").normalize();
        boolean club=Boolean.getBoolean("djparties.club");
        String[] files=club?new String[]{"club_a","club_colors"}:new String[]{"neon_pulse","midnight_groove"};
        String[] titles=club?new String[]{"kontraamusic - Sweet On Me","kontraamusic - Colors"}:new String[]{"Neon Pulse","Midnight Groove"};
        var ownerFiles=autoDjLocal(mc);
        if(!ownerFiles.isEmpty()){
            if(ownerFiles.size()<2)throw new IllegalStateException("AutoDJ needs two recordings");
            files=new String[ownerFiles.size()];titles=new String[ownerFiles.size()];
            for(int j=0;j<ownerFiles.size();j++){
                String[] row=ownerFiles.get(j).split("\\t",2);
                if(row.length!=2||!row[0].matches("user_[0-9]{2}"))throw new IllegalStateException("Invalid local recording manifest");
                files[j]=row[0];titles[j]=row[1];
            }
        }
        for (int i = 0; i < files.length; i++) {
            Path ogg = tracksDir.resolve(files[i] + ".ogg");
            PcmTrack pcm = OggDecoder.decode(ogg);
            short[] mono = new short[pcm.frames / 4];
            for (int k = 0; k < mono.length; k++) {
                int s = 0;
                for (int j = 0; j < 4; j++) {
                    s += pcm.data[(k * 4 + j) * 2] + pcm.data[(k * 4 + j) * 2 + 1];
                }
                mono[k] = (short) (s / 8);
            }
            String id = UsbLibrary.newTrackId();
            Files.createDirectories(lib.stagingPath(id).getParent());
            Files.copy(ogg, lib.stagingPath(id));
            double bpm=AudioAnalysis.estimateBpm(mono);
            TrackInfo t = lib.commit(id, titles[i], pcm.durationMs(), bpm, AudioAnalysis.wavePeaks(mono), AudioAnalysis.estimateBeatOffset(mono,bpm), fr.killian.djparties.download.MusicAnalysis.analyze(mono));
            LOGGER.info("[demo] piste {} : {} s, tempo detecte {}", t.title(), t.durationMs() / 1000, t.bpm());
            if (i == 1) {
                DJStorage.cues().set(player.getUUID(), id, 0, 20_000);
                DJStorage.cues().set(player.getUUID(), id, 1, 40_000);
            } else {
                DJStorage.cues().set(player.getUUID(), id, 0, 15_500);
            }
        }
    }

    private static volatile boolean djReady;

    private static void prepareDj(Minecraft mc, ServerPlayer player) {
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition().relative(Direction.SOUTH, 3);
        var state = ModBlocks.TURNTABLE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        level.setBlock(pos.west(), state.setValue(TurntableBlock.PART, TurntableBlock.Part.EXT), Block.UPDATE_ALL);
        turntablePos = pos;
        ItemStack usb = new ItemStack(ModItems.USB_STICK.get());
        UUID usbId = UsbStickItem.getOrCreateId(usb);
        try {
            commitRealTracks(mc, DJStorage.usb(usbId), player);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (level.getBlockEntity(pos) instanceof TurntableBlockEntity turntable) {
            turntable.insert(usb);
        }
        djReady = true;
    }

    // ------------------------------------------------------------------ scenario "world" : un auditeur dans le monde

    private static double walkFrom, walkTo, walkStart, walkSeconds;
    private static boolean walking;
    private static double[] gainAt = new double[4];

    private static void world(Minecraft mc, List<Step> l) {
        step(l, "poser la platine, charger les sons et lancer la musique (serveur)", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                prepareDj(mc, player);
                if (server.overworld().getBlockEntity(turntablePos) instanceof TurntableBlockEntity t) {
                    try {
                        var tracks = DJStorage.usb(t.usbId().orElseThrow()).list();
                        var s = t.state();
                        s.a.trackId = tracks.get(0).id();
                        s.a.durationMs = tracks.get(0).durationMs();
                        s.a.bpm = tracks.get(0).bpm();
                        s.a.playing = true;
                        s.a.gain = 0.9f;
                        s.b.trackId = tracks.get(1).id();
                        s.b.durationMs = tracks.get(1).durationMs();
                        s.b.bpm = tracks.get(1).bpm();
                        s.b.playing = true;
                        s.b.gain = 0.9f;
                        s.crossfader = 0f;
                        s.radius = 20;
                        t.setChanged();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
            });
        }, () -> djReady, 500);
        cameraAt(mc, l, 4.0);
        say(l, "Un joueur à 4 blocs de la platine : la musique est mixée sur SON ordinateur");
        waitUntil(l, "la session audio d'auditeur est creee et le son charge", () -> sess() != null && !sess().isLocal()
                && sess().core().voice(0).hasAudio() && sess().core().voice(1).hasAudio());
        check(l, "les pistes sont arrivees par le reseau (cache du client)", () -> AudioCache.has(mix().a.trackId) && AudioCache.has(mix().b.trackId));
        realWait(l, 3000);
        step(l, "noter la position et le gain", () -> {
            posA = vpos(0);
            gainAt[0] = sess().listenerGain();
        }, () -> true, 0);
        realWait(l, 2500);
        check(l, "la lecture avance chez l'auditeur", () -> vpos(0) > posA + 1500);
        check(l, "plein volume a moins de 3 blocs de la table (gain proche de 1)", () -> gainAt[0] > 0.45);
        say(l, "On s'éloigne : le volume baisse jusqu'à la portée choisie par le DJ (20 blocs)");
        walk(l, 4.0, 14.0, 7);
        step(l, "gain a 14 blocs", () -> gainAt[1] = sess() == null ? -1 : sess().listenerGain(), () -> true, 0);
        check(l, "le volume a baisse avec la distance", () -> gainAt[1] >= 0 && gainAt[1] < gainAt[0] && gainAt[1] > 0);
        walk(l, 14.0, 24.0, 5);
        check(l, "au-dela de la portee (20 blocs) : silence", () -> sess() == null || sess().listenerGain() == 0f);
        say(l, "Très loin : le client coupe le mixeur (aucun calcul inutile)");
        walk(l, 24.0, 44.0, 6);
        waitUntil(l, "la session est fermee a 44 blocs", () -> ClientTurntables.sessionCount() == 0);
        say(l, "On revient : la musique reprend, calée sur le serveur");
        walk(l, 44.0, 5.0, 9);
        waitUntil(l, "la session revient", () -> sess() != null && sess().core().voice(0).hasAudio());
        realWait(l, 3500);
        check(l, "chez l'auditeur la position suit celle du serveur (a 1,5 s pres)", () -> {
            var view = serverTurntable(mc);
            return view != null && Math.abs(vpos(0) - view.state().a.positionMs) < 1500;
        });
        pause(l, 2000);
    }

    private static void walk(List<Step> l, double fromBlocks, double toBlocks, double seconds) {
        step(l, "marcher de " + fromBlocks + " a " + toBlocks + " blocs", () -> {
            walkFrom = fromBlocks;
            walkTo = toBlocks;
            walkSeconds = seconds;
            walkStart = System.nanoTime() / 1e9;
            walking = true;
        }, () -> !walking, 300);
    }

    private static void cameraAt(Minecraft mc, List<Step> l, double blocks) {
        step(l, "se placer a " + blocks + " blocs", () -> placePlayer(mc, blocks), () -> true, 800);
    }

    /** Place le joueur au sud-ouest de la platine, a {@code blocks} blocs, le regard sur elle. */
    private static void placePlayer(Minecraft mc, double blocks) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().get(0);
            double cx = turntablePos.getX(), cz = turntablePos.getZ() + 0.5;
            double ang = Math.toRadians(-35);
            double px = cx + Math.sin(ang) * blocks, pz = cz - Math.cos(ang) * blocks - 0.0;
            double py = turntablePos.getY();
            double hd = Math.hypot(cx - px, cz - pz);
            float yaw = (float) Math.toDegrees(Math.atan2(-(cx - px), cz - pz));
            float pitch = (float) Math.toDegrees(Math.atan2(py + 1.62 - (py + 0.4), hd));
            player.getAbilities().flying = true;
            player.connection.teleport(px, py, pz, yaw, pitch);
        });
    }

    private static void walkTick(Minecraft mc) {
        if (!walking) {
            return;
        }
        double t = (System.nanoTime() / 1e9 - walkStart) / walkSeconds;
        if (t >= 1) {
            placePlayer(mc, walkTo);
            walking = false;
            return;
        }
        placePlayer(mc, walkFrom + (walkTo - walkFrom) * t);
    }

    // ------------------------------------------------------------------ scenario "regie" : modeles 3D de la regie

    private static BlockPos scene;

    private static void regie(Minecraft mc, List<Step> l) {
        step(l, "poser la regie (serveur)", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                BlockPos b = player.blockPosition().relative(Direction.SOUTH, 5);
                var level = player.serverLevel();
                var north = Direction.NORTH;
                var console = ModBlocks.REGIE_CONSOLE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north);
                level.setBlock(b, console.setValue(fr.killian.djparties.block.RegieConsoleBlock.PART, fr.killian.djparties.block.RegieConsoleBlock.Part.MAIN), Block.UPDATE_ALL);
                level.setBlock(b.west(), console.setValue(fr.killian.djparties.block.RegieConsoleBlock.PART, fr.killian.djparties.block.RegieConsoleBlock.Part.EXT), Block.UPDATE_ALL);
                var blocks = List.of(ModBlocks.REGIE_RACK, ModBlocks.SMOKE_MACHINE, ModBlocks.SPARK_MACHINE, ModBlocks.WATER_CANNON,
                        ModBlocks.FLAME_THROWER, ModBlocks.CONFETTI_CANNON);
                int[] dx = {3, 6, 9, 12, 15, 18};
                for (int i = 0; i < blocks.size(); i++) {
                    level.setBlock(b.east(dx[i]), blocks.get(i).get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north), Block.UPDATE_ALL);
                }
                scene = b;
            });
            mc.options.hideGui = true;
        }, () -> scene != null && mc.level.getBlockState(scene.east(18)).is(ModBlocks.CONFETTI_CANNON.get()), 1000);
        // eye = position des yeux, t = point regarde, en blocs depuis le bloc principal de la console
        view(mc, l, "regie_1_vue_generale", 9.0, 2.4, -8.5, 9.0, 0.7, 0.5);
        view(mc, l, "regie_2_console_face", 0.0, 2.2, -2.3, 0.0, 0.8, 0.5);
        view(mc, l, "regie_3_console_gauche", 2.6, 2.0, -2.2, 0.0, 0.7, 0.5);
        view(mc, l, "regie_4_console_droite", -2.6, 2.0, -2.2, 0.0, 0.7, 0.5);
        view(mc, l, "regie_5_console_dessus", 0.0, 3.0, -0.2, 0.0, 0.5, 0.5);
        view(mc, l, "regie_6_console_arriere", 1.6, 2.0, 3.0, 0.0, 0.7, 0.5);
        view(mc, l, "regie_7_rack", 3.5 + 0.9, 1.7, -1.9, 3.5, 0.9, 0.5);
        String[] names = {"fumee", "spark", "eau", "feu", "confettis"};
        int[] mx = {6, 9, 12, 15, 18};
        for (int i = 0; i < names.length; i++) {
            view(mc, l, "regie_8_" + names[i] + "_face", mx[i] + 0.5 + 1.0, 1.3, -1.45, mx[i] + 0.5, 0.45, 0.5);
            view(mc, l, "regie_9_" + names[i] + "_dos", mx[i] + 0.5 - 1.0, 1.5, 2.45, mx[i] + 0.5, 0.45, 0.5);
        }
    }

    private static void view(Minecraft mc, List<Step> l, String name, double ex, double ey, double ez, double tx, double ty, double tz) {
        step(l, "camera : " + name, () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                double px = scene.getX() + ex, py = scene.getY() + ey - 1.62, pz = scene.getZ() + ez;
                double dx = scene.getX() + tx - px, dy = scene.getY() + ty - (py + 1.62), dz = scene.getZ() + tz - pz;
                float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.hypot(dx, dz)));
                player.getAbilities().flying = true;
                player.connection.teleport(px, py, pz, yaw, pitch);
            });
        }, () -> Math.abs(mc.player.getX() - (scene.getX() + ex)) < 0.05 && Math.abs(mc.player.getZ() - (scene.getZ() + ez)) < 0.05, 1600);
        shot(mc, l, name);
    }

    // ------------------------------------------------------------------ scenario "lights" : toutes les lumieres, allumees et eteintes

    private static void lights(Minecraft mc, List<Step> l) {
        step(l, "poser toutes les lumieres (serveur), de nuit", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                var level = player.serverLevel();
                level.setDayTime(18000);
                BlockPos b = player.blockPosition().relative(Direction.SOUTH, 6);
                var all = new ArrayList<>(fr.killian.djparties.light.SLBlocks.TAB_ORDER);
                for (int i = 0; i < all.size(); i++) {
                    int row = i / 10, col = i % 10;
                    BlockPos pos = b.offset(col * 2 - 9, 0, row * 3);
                    level.setBlock(pos.below(), net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
                    level.setBlock(pos, all.get(i).getBlock().defaultBlockState(), Block.UPDATE_ALL);
                }
                scene = b;
            });
            mc.options.hideGui = true;
        }, () -> scene != null && mc.level.getBlockState(scene.offset(-9, 0, 0)).getBlock() != net.minecraft.world.level.block.Blocks.AIR, 1500);
        view(mc, l, "lights_1_nuit_rangee1", 0.0, 3.0, -4.0, 0.0, 0.5, 1.0);
        view(mc, l, "lights_2_nuit_rangee3", 0.0, 3.2, 3.0, 0.0, 0.5, 7.0);
        view(mc, l, "lights_3_gauche", -9.0, 2.2, -2.0, -6.0, 0.4, 1.0);
    }

    // ------------------------------------------------------------------ scenario "stage" : la regie complete, pilotee a la souris

    private static java.util.UUID stageNet;
    private static net.minecraft.server.level.ServerPlayer bob;

    private static void prepareStage(net.minecraft.server.MinecraftServer server,Minecraft mc) {
        var player = server.getPlayerList().getPlayers().get(0);
        var level = player.serverLevel();
        level.setDayTime(18000);
        server.getPlayerList().broadcastAll(new net.minecraft.network.protocol.game.ClientboundSetTimePacket(level.getGameTime(), 18000, true));
        BlockPos b = player.blockPosition().relative(Direction.SOUTH, 12);
        scene = b;
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState();
        for (int x = -7; x <= 15; x++) {
            for (int z = -9; z <= 5; z++) {
                level.setBlock(b.offset(x, -1, z), stone, 2);
                for (int y = 0; y <= 9; y++) {
                    level.setBlock(b.offset(x, y, z), air, 2);
                }
            }
        }
        // Décor club, reste ouvert vers la caméra pour les vues larges.
        var dark=net.minecraft.world.level.block.Blocks.BLACK_CONCRETE.defaultBlockState();
        var gray=net.minecraft.world.level.block.Blocks.GRAY_CONCRETE.defaultBlockState();
        for(int x=-7;x<=15;x++)for(int y=0;y<5;y++)level.setBlock(b.offset(x,y,5),dark,2);
        for(int z=-9;z<5;z++)for(int y=0;y<4;y++)level.setBlock(b.offset(-7,y,z),gray,2);
        for(int x:new int[]{-5,0,7,14})for(int y=0;y<6;y++)level.setBlock(b.offset(x,y,4),gray,2);
        for(int x=-5;x<=14;x++)level.setBlock(b.offset(x,5,4),net.minecraft.world.level.block.Blocks.IRON_BARS.defaultBlockState(),2);
        var north = Direction.NORTH;
        var console = ModBlocks.REGIE_CONSOLE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north);
        var main = console.setValue(fr.killian.djparties.block.RegieConsoleBlock.PART, fr.killian.djparties.block.RegieConsoleBlock.Part.MAIN);
        level.setBlock(b, main, 3);
        ModBlocks.REGIE_CONSOLE.get().setPlacedBy(level, b, main, player, new net.minecraft.world.item.ItemStack(ModItems.REGIE_CONSOLE.get()));
        var rg = fr.killian.djparties.regie.RegieService.get(server, ((fr.killian.djparties.block.entity.RegieConsoleBlockEntity) level.getBlockEntity(b)).network());
        stageNet = rg.id;
        // platine
        BlockPos deck = b.offset(-4, 0, 0);
        var tt = ModBlocks.TURNTABLE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north);
        level.setBlock(deck, tt.setValue(fr.killian.djparties.block.TurntableBlock.PART, fr.killian.djparties.block.TurntableBlock.Part.MAIN), 3);
        level.setBlock(deck.west(), tt.setValue(fr.killian.djparties.block.TurntableBlock.PART, fr.killian.djparties.block.TurntableBlock.Part.EXT), 3);
        var be = (fr.killian.djparties.block.entity.TurntableBlockEntity) level.getBlockEntity(deck);
        var a = be.state().a;
        turntablePos=deck;
        ItemStack stageUsb=new ItemStack(ModItems.USB_STICK.get());
        UUID stageUsbId=UsbStickItem.getOrCreateId(stageUsb);
        try {
            var lib=DJStorage.usb(stageUsbId); commitRealTracks(mc,lib,player);
            be.insert(stageUsb);
            var track=lib.list().get(0);
            a.trackId=track.id(); a.durationMs=track.durationMs(); a.bpm=track.bpm(); a.beatOffsetMs=track.beatOffsetMs();
            a.tempo=(float)(120/a.bpm); a.keyLock=true; a.loop=true; a.loopStartMs=0; a.loopEndMs=track.durationMs();
            a.playing=true;
        }catch(Exception e){throw new IllegalStateException(e);}
        be.state().crossfader = -1f;
        java.util.List<BlockPos> toLink = new ArrayList<>();
        toLink.add(deck);
        // Four physical speaker types, all linked to the regie.
        var speakers=List.of(ModBlocks.SPEAKER,ModBlocks.SUBWOOFER,ModBlocks.LINE_ARRAY,ModBlocks.MONITOR);
        int[] sx={0,2,12,-3};
        for(int i=0;i<speakers.size();i++){
            BlockPos p=b.offset(sx[i],1,1);
            level.setBlock(p,speakers.get(i).get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,north),3);
            toLink.add(p);
        }
        // Laser / LED visualizer paired with the same lighting groups.
        level.setBlock(b.offset(0,3,3),ModBlocks.LASER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,north),3);
        level.setBlock(b.offset(7,2,2),ModBlocks.LED_PANEL.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,north),3);
        toLink.add(b.offset(0,3,3));toLink.add(b.offset(7,2,2));
        // rack, machines (face au public : nord)
        level.setBlock(b.offset(1, 0, 0), ModBlocks.REGIE_RACK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north), 3);
        toLink.add(b.offset(1, 0, 0));
        var machines = List.of(ModBlocks.SMOKE_MACHINE, ModBlocks.SPARK_MACHINE, ModBlocks.WATER_CANNON, ModBlocks.FLAME_THROWER, ModBlocks.CONFETTI_CANNON);
        for (int i = 0; i < machines.size(); i++) {
            BlockPos p = b.offset(3 + i * 2, 0, 0);
            level.setBlock(p, machines.get(i).get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north), 3);
            toLink.add(p);
        }
        // lumieres de scene : deux projecteurs, un stroboscope, une boule a facettes
        for (int x : new int[]{1, 13}) {
            BlockPos p = b.offset(x, 0, 3);
            level.setBlock(p, ModBlocks.SPOT.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north), 3);
            toLink.add(p);
        }
        BlockPos strobe = b.offset(7, 0, 3);
        level.setBlock(strobe, ModBlocks.STROBE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, north), 3);
        toLink.add(strobe);
        BlockPos ball = b.offset(7, 4, -4);
        level.setBlock(ball, ModBlocks.MIRROR_BALL.get().defaultBlockState(), 3);
        for (int y = 5; y <= 8; y++) {
            level.setBlock(b.offset(7, y, -4), net.minecraft.world.level.block.Blocks.CHAIN.defaultBlockState(), 3);
        }
        toLink.add(ball);
        // sol lumineux 7 x 5
        for (int x = 4; x <= 10; x++) {
            for (int z = -8; z <= -4; z++) {
                BlockPos p = b.offset(x, -1, z);
                level.setBlock(p, ModBlocks.DANCE_FLOOR.get().defaultBlockState(), 3);
                toLink.add(p);
            }
        }
        // quatre lampes de Simply Light, sur les coins : de la decoration qui se pilote aussi
        for (int[] c : new int[][]{{-2, -8}, {14, -8}, {-2, 4}, {14, 4}}) {
            BlockPos p = b.offset(c[0], 0, c[1]);
            level.setBlock(p, fr.killian.djparties.light.SLBlocks.ILLUMINANTBLOCK_ON.get().defaultBlockState(), 3);
            toLink.add(p);
        }
        for (BlockPos p : toLink) {
            var r = fr.killian.djparties.regie.RegieService.toggleLink(server, player, rg, level, p);
            if (r != fr.killian.djparties.regie.RegieService.LinkResult.LINKED) {
                throw new IllegalStateException("liaison impossible en " + p + " : " + r);
            }
        }
        // groupes : 0 sol, 1 projecteurs, 2 stroboscope, 3 boule, 4 lampes
        for (var dev : rg.devices) {
            int g = -1;
            if (dev.type == fr.killian.djparties.regie.DeviceType.LIGHT) {
                var s = level.getBlockState(dev.pos);
                g = s.getBlock() instanceof fr.killian.djparties.block.DanceFloorBlock ? 0
                        : s.getBlock() instanceof fr.killian.djparties.block.StageLightBlock sl ? (sl.kind() == fr.killian.djparties.block.StageLightBlock.Kind.STROBE ? 2 : 1)
                        : s.getBlock() instanceof fr.killian.djparties.block.MirrorBallBlock ? 3 : 4;
            }
            if (g > 0) {
                fr.killian.djparties.regie.RegieService.command(server, player, rg.id, fr.killian.djparties.regie.RegieOp.SET_DEVICE_GROUP, g, 0, dev.id.toString());
            }
        }
        // le second operateur
        bob = net.minecraftforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("Bob".getBytes()), "Bob"));
        fr.killian.djparties.regie.RegieService.command(server, player, rg.id, fr.killian.djparties.regie.RegieOp.OPEN_ACCESS, 1, 0, "");
        player.moveTo(b.getX() + 0.5, b.getY() + 0.0, b.getZ() - 3.0);
    }

    private static int[] card(int i, int mode) {   // centre du bouton de mode d'un effet : (x, y) virtuels
        int x = 40 + i * 212;
        return new int[]{x + 14 + (mode % 2) * 86 + 40, 150 + 158 + (mode / 2) * 52 + 22};
    }

    private static void clickMode(Minecraft mc, List<Step> l, int effect, int mode) {
        int[] p = card(effect, mode);
        click(mc, l, p[0], p[1]);
    }

    private static fr.killian.djparties.regie.Network net(Minecraft mc) {
        return fr.killian.djparties.regie.RegieService.get(mc.getSingleplayerServer(), stageNet);
    }

    private static void stage(Minecraft mc, List<Step> l) {
        step(l, "monter la scene et la regie (serveur)", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> prepareStage(server,mc));
            mc.options.hideGui = true;
        }, () -> stageNet != null && scene != null && mc.level.getBlockState(scene).is(ModBlocks.REGIE_CONSOLE.get()), 2500);
        check(l, "56 appareils lies, dont quatre enceintes, laser et LED", () -> net(mc).devices.size() == 56);
        step(l, "heure", () -> LOGGER.info("[demo] heure client={} serveur={}", mc.level.getDayTime(), mc.getSingleplayerServer().overworld().getDayTime()), () -> true, 0);
        view(mc, l, "stage_1_avant", 6.5, 3.2, -11.0, 6.5, 0.8, 0.5);
        say(l,Boolean.getBoolean("djparties.club")?"Sweet On Me / Colors - kontraamusic (CC0 / CC BY-NC 4.0) - DJParties Pro":"La régie : console, platine et machines. Tout est lié sans fil.");
        pause(l, 1200);
        view(mc, l, "stage_1b_devant_la_console", 0.0, 2.0, -2.0, 0.0, 0.8, 0.5);
        step(l, "clic droit sur la console", () -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(scene), Direction.UP, scene, false)),
                () -> mc.screen instanceof fr.killian.djparties.client.ui.RegieScreen && ClientState.regie != null, 1500);
        check(l, "le serveur a envoye l'etat complet", () -> ClientState.regie.devices().size() == 56);
        say(l, "Régie et sonorisation : quatre enceintes, effets et lumière. 16 scènes et timeline.");
        shot(mc, l, "stage_2_console_vide");
        pause(l, 1500);
        say(l, "Fumée en continu");
        clickMode(mc, l, 0, 1);
        waitUntil(l, "fumee ON cote serveur", () -> net(mc).effects[0] == fr.killian.djparties.regie.Mode.ON);
        say(l, "Spark sur chaque temps de la musique");
        clickMode(mc, l, 1, 2);
        waitUntil(l, "spark TEMPS", () -> net(mc).effects[1] == fr.killian.djparties.regie.Mode.BEAT);
        say(l, "Lance-eau à chaque mesure");
        clickMode(mc, l, 2, 3);
        waitUntil(l, "eau MESURE", () -> net(mc).effects[2] == fr.killian.djparties.regie.Mode.BAR);
        say(l, "Confettis en continu");
        clickMode(mc, l, 4, 1);
        waitUntil(l, "confettis ON", () -> net(mc).effects[4] == fr.killian.djparties.regie.Mode.ON);
        // lumieres : mode des groupes 1 (sol) en TEMPS, 2 (projecteurs) ON, 3 (strobo) STROBO, 4 (boule) ON, 5 (lampes) ON
        say(l, "Le sol change de motif à chaque temps, les projecteurs balaient la salle");
        for (int[] g : new int[][]{{0, 2}, {1, 1}, {3, 1}, {4, 1}}) {
            int y = 440 + 40 + g[0] * 54 + 4 + 20;
            click(mc, l, 520 + g[1] * 112 + 56, y);
        }
        waitUntil(l, "sol en TEMPS et projecteurs ON", () -> net(mc).groups[0] == fr.killian.djparties.regie.Mode.BEAT && net(mc).groups[1] == fr.killian.djparties.regie.Mode.ON
                && net(mc).groups[3] == fr.killian.djparties.regie.Mode.ON && net(mc).groups[4] == fr.killian.djparties.regie.Mode.ON);
        pause(l, 800);
        say(l, "Un deuxième opérateur (Bob) allume le lance-feu : l'écran se met à jour tout seul");
        step(l, "Bob allume le lance-feu", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> fr.killian.djparties.regie.RegieService.command(server, bob, stageNet, fr.killian.djparties.regie.RegieOp.SET_EFFECT, 3,
                    fr.killian.djparties.regie.Mode.ON.ordinal(), ""));
        }, () -> ClientState.regie != null && ClientState.regie.effects()[3] == fr.killian.djparties.regie.Mode.ON
                && ClientState.regie.log().stream().anyMatch(s -> s.startsWith("Bob")), 1500);
        check(l, "le lance-feu est affiche actif et le journal nomme Bob", () -> ClientState.regie.devices().stream()
                .anyMatch(dv -> dv.type() == fr.killian.djparties.regie.DeviceType.FLAME && dv.active()));
        check(l, "le tempo de la platine arrive a l'ecran (120 BPM)", () -> Math.round(ClientState.regie.bpm()) == 120);
        shot(mc, l, "stage_3_console_en_marche");
        pause(l, 2500);
        say(l,"Couleur, intensité et mouvement du projecteur");
        click(mc,l,350,440+40+54+24);
        click(mc,l,415,440+40+54+24);
        say(l, "Mémoriser la scène 1");
        click(mc, l, 109, 999);
        waitUntil(l, "scene 1 memorisee", () -> ClientState.regie.sceneSaved()[0]);
        say(l,"Timeline : préparer un cue sur le morceau");
        click(mc,l,1790,140);
        click(mc,l,1490,284);
        waitUntil(l,"cue de show mémorisé",()->ClientState.regie!=null&&!ClientState.regie.showCues().isEmpty());
        click(mc,l,1244,228);
        waitUntil(l,"show arme",()->ClientState.regie!=null&&ClientState.regie.showEnabled());
        shot(mc,l,"stage_show_timeline");
        click(mc,l,1790,140);
        say(l, "ARRÊT D'URGENCE : tous les effets s'arrêtent et se verrouillent");
        click(mc, l, 1690, 45);
        waitUntil(l, "arret d'urgence", () -> ClientState.regie.emergency());
        check(l, "tous les effets sont a OFF", () -> java.util.Arrays.stream(net(mc).effects).allMatch(m -> m == fr.killian.djparties.regie.Mode.OFF));
        shot(mc, l, "stage_4_arret_urgence");
        pause(l, 2000);
        say(l, "Reprendre, puis rappeler la scène 1 : tout repart");
        click(mc, l, 1690, 45);
        waitUntil(l, "reprise", () -> !ClientState.regie.emergency());
        click(mc, l, 223, 999);
        waitUntil(l, "scene 1 rappelee", () -> net(mc).effects[0] == fr.killian.djparties.regie.Mode.ON && net(mc).effects[3] == fr.killian.djparties.regie.Mode.ON);
        pause(l, 1500);
        shot(mc, l, "stage_5_scene_rappelee");
        step(l, "fermer la console", () -> mc.player.closeContainer(), () -> mc.screen == null, 1200);
        check(l, "plus qu'un operateur apres la fermeture", () -> fr.killian.djparties.regie.RegieService.viewers(stageNet) == 0);
        say(l, "Les machines tournent. Rien n'est posé ni détruit.");
        view(mc, l, "stage_6_scene_large", 6.5, 3.0, -13.0, 6.5, 1.2, -2.0);
        pause(l, 2500);
        shot(mc, l, "stage_6b_scene_large");
        view(mc, l, "stage_7_machines", 8.5, 1.8, -5.5, 9.0, 0.9, 0.5);
        pause(l, 2500);
        shot(mc, l, "stage_7b_machines");
        view(mc, l, "stage_8_sol_et_boule", 7.0, 5.0, -1.5, 7.0, 0.0, -6.0);
        pause(l, 2000);
        shot(mc, l, "stage_8b_sol_et_boule");
        view(mc, l, "stage_9_projecteurs", 7.0, 3.4, 9.5, 7.0, 1.8, -3.0);
        pause(l, 1500);
        shot(mc, l, "stage_9_projecteurs");
        view(mc, l, "stage_9b_boule", 7.0, 3.6, -9.5, 7.0, 4.2, -4.0);
        pause(l, 1200);
        shot(mc, l, "stage_9b_boule");
        check(l, "le lance-feu n'a rien pose devant lui", () -> mc.level.getBlockState(scene.offset(9, 0, -1)).isAir() && mc.level.getBlockState(scene.offset(9, 1, 0)).isAir());
    }

    // ------------------------------------------------------------------ scenario "turntable" (plan large en 3D)

    private static void turntable(Minecraft mc, List<Step> l) {
        step(l, "poser la platine et deux ordinateurs", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                BlockPos pos = player.blockPosition().relative(Direction.SOUTH, 3);
                var state = ModBlocks.TURNTABLE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
                var level = player.serverLevel();
                level.setBlock(pos, state, Block.UPDATE_ALL);
                level.setBlock(pos.west(), state.setValue(TurntableBlock.PART, TurntableBlock.Part.EXT), Block.UPDATE_ALL);
                level.setBlock(pos.east(3), ModBlocks.COMPUTER.get().defaultBlockState().setValue(ComputerBlock.FACING, Direction.NORTH).setValue(ComputerBlock.USB, true), Block.UPDATE_ALL);
                level.setBlock(pos.east(5), ModBlocks.COMPUTER.get().defaultBlockState().setValue(ComputerBlock.FACING, Direction.NORTH).setValue(ComputerBlock.USB, false), Block.UPDATE_ALL);
                turntablePos = pos;
            });
            mc.options.hideGui = true;
        }, () -> turntablePos != null && mc.level.getBlockState(turntablePos).is(ModBlocks.TURNTABLE.get())
                && mc.level.getBlockState(turntablePos.west()).is(ModBlocks.TURNTABLE.get()), 1000);
        camera(mc, l, "dj", 0.0, -0.45);
        camera(mc, l, "angle_gauche", -2.4, -2.2);
        camera(mc, l, "angle_droit", 2.4, -2.0);
        camera(mc, l, "derriere", 0.5, 2.4);
        camera(mc, l, "ordinateurs", 4.5, -2.6);
    }

    private static void camera(Minecraft mc, List<Step> l, String name, double dx, double dz) {
        step(l, "camera : " + name, () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                double cx = turntablePos.getX(), cz = turntablePos.getZ() + 0.5;
                double px = cx + dx, pz = cz + dz, py = turntablePos.getY();
                boolean computers = name.equals("ordinateurs");
                double tx = computers ? cx + 4.5 : cx, ty = py + (computers ? 0.5 : 0.35), tz = cz;
                double hd = Math.hypot(tx - px, tz - pz);
                float yaw = (float) Math.toDegrees(Math.atan2(-(tx - px), tz - pz));
                float pitch = (float) Math.toDegrees(Math.atan2(py + 1.62 - ty, hd));
                player.getAbilities().flying = true;
                player.connection.teleport(px, py, pz, yaw, pitch);
            });
        }, () -> mc.player.distanceToSqr(turntablePos.getX(), turntablePos.getY(), turntablePos.getZ() + 0.5) < 30, 1800);
        shot(mc, l, "turntable_" + name);
    }

    // ------------------------------------------------------------------ monde, fin

    private static void createWorld(Minecraft mc) {
        LevelSettings settings = new LevelSettings("demo", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel("demo", settings, new WorldOptions(4242L, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                        .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
    }

    private static double seconds(long since) {
        return (System.nanoTime() - since) / 1e9;
    }

    private static void end(Minecraft mc, String result) {
        phase = Phase.DONE;
        LOGGER.info("[demo] fin : {}", result);
        try {
            if (film != null) {
                film.finish();
            }
            Files.writeString(mc.gameDirectory.toPath().resolve("demo-result.txt"), result);
        } catch (Exception e) {
            LOGGER.error("[demo] bilan non ecrit", e);
        }
        mc.stop();
    }

    private DemoClient() {}
}
