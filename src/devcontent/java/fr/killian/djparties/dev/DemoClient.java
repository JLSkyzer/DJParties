package fr.killian.djparties.dev;

import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import fr.killian.djparties.block.entity.ComputerBlockEntity;
import fr.killian.djparties.block.ComputerBlock;
import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.client.ClientState;
import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.registry.ModBlocks;
import fr.killian.djparties.registry.ModItems;
import fr.killian.djparties.storage.DJStorage;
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
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Un client qui se pilote seul (voir la note de la base de connaissances sur RenderTickEvent) : cree un monde plat,
 * prepare la scene cote serveur, joue de VRAIS clics de joueur, prend des captures puis ferme le jeu.
 * Ne fait rien sans la propriete systeme {@code djparties.demo} (posee par {@code -Pdemo=<scenario>}).
 */
@Mod.EventBusSubscriber(modid = "djparties", value = Dist.CLIENT)
public final class DemoClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SCENARIO = System.getProperty("djparties.demo");

    private record Step(String name, Runnable action, BooleanSupplier ready, long settleMs) {}

    private enum Phase { TITLE, LOADING, RUNNING, DONE }

    private static Phase phase = Phase.TITLE;
    private static List<Step> steps;
    private static int current = -1;
    private static long stepStart;
    private static boolean actionDone;
    private static boolean busy;
    private static long worldStart;
    private static BlockPos computerPos;
    private static Path shotsDir;

    @SubscribeEvent
    public static void onRender(TickEvent.RenderTickEvent event) {
        if (SCENARIO == null || event.phase != TickEvent.Phase.END || busy || phase == Phase.DONE) {
            return;
        }
        busy = true; // createFreshLevel rend des images avant de rendre la main
        try {
            tick(Minecraft.getInstance());
        } catch (Exception e) {
            LOGGER.error("[demo] echec", e);
            end(Minecraft.getInstance(), "ECHEC: " + e);
        } finally {
            busy = false;
        }
    }

    private static void tick(Minecraft mc) throws Exception {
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
            case RUNNING -> run(mc);
            default -> {}
        }
    }

    private static void run(Minecraft mc) {
        Step step = steps.get(current);
        if (!actionDone) {
            LOGGER.info("[demo] etape : {}", step.name());
            step.action().run();
            actionDone = true;
            stepStart = System.nanoTime();
            return;
        }
        if (step.ready().getAsBoolean()) {
            if (seconds(stepStart) * 1000 >= step.settleMs()) {
                nextStep();
            }
        } else if (seconds(stepStart) > 40) {
            throw new IllegalStateException("etape non prete apres 40 s : " + step.name());
        } else {
            // pas pret : le delai d'attente repart tant que la condition n'est pas remplie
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
            case "turntable" -> turntable(mc, list);
            default -> throw new IllegalArgumentException("scenario inconnu : " + SCENARIO);
        }
        return list;
    }

    // ------------------------------------------------------------------ scenario "computer"

    private static void computer(Minecraft mc, List<Step> list) {
        list.add(new Step("preparer la scene (serveur)", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> prepareComputer(server.getPlayerList().getPlayers().get(0)));
        }, () -> computerPos != null && mc.level.getBlockState(computerPos).is(ModBlocks.COMPUTER.get())
                && mc.level.getBlockState(computerPos).getValue(ComputerBlock.USB), 1000));

        list.add(new Step("clic droit sur l'ordinateur", () -> {
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(computerPos), Direction.UP, computerPos, false));
        }, () -> mc.screen instanceof fr.killian.djparties.client.ui.ComputerScreen
                && fr.killian.djparties.client.ClientState.library != null
                && fr.killian.djparties.client.ClientState.library.tracks().size() == 5, 1500));

        list.add(new Step("capture : bibliotheque", () -> shot(mc, "computer_1_library"), () -> true, 300));

        list.add(new Step("selection du 2e son", () -> click(mc, 600, 110 + 56 + 44 - 18 + 72 + 30), () ->
                fr.killian.djparties.client.ClientState.WAVES.size() > 0, 800));

        list.add(new Step("viser un point sur la forme d'onde", () -> click(mc, 80 + 1760 * 40 / 100, 900), () -> true, 400));
        list.add(new Step("capture : forme d'onde et repere vise", () -> shot(mc, "computer_2_wave"), () -> true, 300));

        list.add(new Step("poser le repere 2", () -> click(mc, 80 + 450 + 208 + 60, 862 + 100 + 34 + 20), () -> true, 800));
        list.add(new Step("capture : repere pose", () -> shot(mc, "computer_3_cue"), () -> true, 300));

        // --- renommer (vrai clic, vraies touches), puis ce que dit le serveur
        list.add(new Step("renommer le 1er son", () -> {
            click(mc, 1001, 223);
            mc.screen.keyPressed(GLFW.GLFW_KEY_A, 0, GLFW.GLFW_MOD_CONTROL);
            for (char c : "Renamed Track".toCharArray()) {
                mc.screen.charTyped(c, 0);
            }
            mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        }, () -> tracks().get(0).title().equals("Renamed Track"), 300));
        list.add(new Step("capture : renomme", () -> shot(mc, "computer_4_renamed"), () -> true, 200));

        // --- ordre : le 3e son monte d'un cran
        list.add(new Step("monter le 3e son", () -> {
            before = tracks().stream().map(t -> t.id()).toList();
            click(mc, 897, 367);
        }, () -> tracks().get(1).id().equals(before.get(2)) && tracks().get(2).id().equals(before.get(1)), 300));

        // --- suppression : deux clics (confirmation)
        list.add(new Step("supprimer le dernier son (2 clics)", () -> {
            click(mc, 1053, 511);
            click(mc, 1053, 511);
        }, () -> tracks().size() == 4, 300));

        // --- audio recu du serveur
        list.add(new Step("demander l'audio du 1er son", () -> AudioCache.request(tracks().get(0).id()),
                () -> AudioCache.has(tracks().get(0).id()), 200));
        list.add(new Step("verifier le fichier recu", () -> {
            try {
                long size = Files.size(AudioCache.file(tracks().get(0).id()));
                if (size != 8) {
                    throw new IllegalStateException("taille recue " + size + " au lieu de 8");
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }, () -> true, 100));

        // --- ajout par adresse, de bout en bout (yt-dlp et ffmpeg reels)
        list.add(new Step("coller une adresse et ajouter", () -> {
            click(mc, 1140 + 300, 248);
            for (char c : "https://youtu.be/jNQXAC9IVRw".toCharArray()) {
                mc.screen.charTyped(c, 0);
            }
            mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        }, () -> tracks().size() == 5 && tracks().stream().anyMatch(t -> t.title().contains("Me at the zoo")), 1200));
        list.add(new Step("capture : son ajoute", () -> shot(mc, "computer_5_added"), () -> true, 300));
    }

    // ------------------------------------------------------------------ scenario "turntable"

    private static BlockPos turntablePos;

    private static void turntable(Minecraft mc, List<Step> list) {
        list.add(new Step("poser la platine", () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                BlockPos pos = player.blockPosition().relative(Direction.SOUTH, 3);
                var state = fr.killian.djparties.registry.ModBlocks.TURNTABLE.get().defaultBlockState()
                        .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.NORTH);
                var level = player.serverLevel();
                level.setBlock(pos, state, Block.UPDATE_ALL);
                level.setBlock(pos.west(), state.setValue(fr.killian.djparties.block.TurntableBlock.PART,
                        fr.killian.djparties.block.TurntableBlock.Part.EXT), Block.UPDATE_ALL);
                level.setBlock(pos.east(3), ModBlocks.COMPUTER.get().defaultBlockState()
                        .setValue(ComputerBlock.FACING, Direction.NORTH).setValue(ComputerBlock.USB, true), Block.UPDATE_ALL);
                level.setBlock(pos.east(5), ModBlocks.COMPUTER.get().defaultBlockState()
                        .setValue(ComputerBlock.FACING, Direction.NORTH).setValue(ComputerBlock.USB, false), Block.UPDATE_ALL);
                turntablePos = pos;
            });
            mc.options.hideGui = true;
        }, () -> turntablePos != null && mc.level.getBlockState(turntablePos).is(ModBlocks.TURNTABLE.get())
                && mc.level.getBlockState(turntablePos.west()).is(ModBlocks.TURNTABLE.get()), 1000));
        camera(mc, list, "dj", 0.0, -0.45, 0.5, 45);
        camera(mc, list, "angle_gauche", -2.4, -2.2, 0.5, 28);
        camera(mc, list, "angle_droit", 2.4, -2.0, 0.5, 28);
        camera(mc, list, "derriere", 0.5, 2.4, 0.5, 30);
        camera(mc, list, "ordinateurs", 4.5, -2.6, 0.5, 30);
    }

    /** Place le joueur a (dx, dz) du centre de la platine (milieu des deux blocs) et le fait viser son centre. */
    private static void camera(Minecraft mc, List<Step> list, String name, double dx, double dz, double lift, float unusedPitch) {
        list.add(new Step("camera : " + name, () -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                double cx = turntablePos.getX() + 0.0;               // frontiere des deux blocs
                double cz = turntablePos.getZ() + 0.5;
                double px = cx + dx;
                double pz = cz + dz;
                double py = turntablePos.getY();
                double eye = py + 1.62;
                double tx = name.equals("ordinateurs") ? cx + 4.5 : cx, ty = turntablePos.getY() + (name.equals("ordinateurs") ? 0.5 : 0.35), tz = cz;
                double hd = Math.hypot(tx - px, tz - pz);
                float yaw = (float) Math.toDegrees(Math.atan2(-(tx - px), tz - pz));
                float pitch = (float) Math.toDegrees(Math.atan2(eye - ty, hd));
                player.getAbilities().flying = true;
                player.connection.teleport(px, py, pz, yaw, pitch);
            });
        }, () -> mc.player.distanceToSqr(turntablePos.getX(), turntablePos.getY(), turntablePos.getZ() + 0.5) < 30, 1800));
        list.add(new Step("capture : " + name, () -> shot(mc, "turntable_" + name), () -> true, 200));
    }

    private static List<fr.killian.djparties.storage.TrackInfo> tracks() {
        var lib = ClientState.library;
        return lib == null ? List.of() : lib.tracks();
    }

    private static List<String> before = List.of();

    private static void prepareComputer(ServerPlayer player) {
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition().relative(player.getDirection(), 2);
        level.setBlock(pos, ModBlocks.COMPUTER.get().defaultBlockState()
                .setValue(ComputerBlock.FACING, player.getDirection().getOpposite()), Block.UPDATE_ALL);
        ItemStack usb = new ItemStack(ModItems.USB_STICK.get());
        UUID usbId = UsbStickItem.getOrCreateId(usb);
        try {
            UsbLibrary lib = DJStorage.usb(usbId);
            String[] titles = {"Neon Nights (Radio Edit)", "Sunrise Over The Dancefloor", "Deep Bass Tension",
                    "Les Nuits Blanches de Paris", "Closing Time"};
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

    // ------------------------------------------------------------------ outils

    /** Clic gauche a une position VIRTUELLE (grille 1920 x 1080) : converti en coordonnees d'ecran. */
    private static void click(Minecraft mc, double vx, double vy) {
        Window w = mc.getWindow();
        float scale = Math.min(w.getGuiScaledWidth() / 1920f, w.getGuiScaledHeight() / 1080f);
        float ox = (w.getGuiScaledWidth() - 1920 * scale) / 2f;
        float oy = (w.getGuiScaledHeight() - 1080 * scale) / 2f;
        double sx = ox + vx * scale;
        double sy = oy + vy * scale;
        mc.screen.mouseClicked(sx, sy, 0);
        mc.screen.mouseReleased(sx, sy, 0);
    }

    private static void shot(Minecraft mc, String name) {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(shotsDir.resolve(name + ".png"));
            LOGGER.info("[demo] capture {} ({}x{})", name, image.getWidth(), image.getHeight());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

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
            Files.writeString(mc.gameDirectory.toPath().resolve("demo-result.txt"), result);
        } catch (IOException e) {
            LOGGER.error("[demo] bilan non ecrit", e);
        }
        mc.stop();
    }

    private DemoClient() {}
}
