package fr.killian.djparties.gametest;

import com.mojang.authlib.GameProfile;
import fr.killian.djparties.DJParties;
import fr.killian.djparties.block.RegieConsoleBlock;
import fr.killian.djparties.block.TurntableBlock;
import fr.killian.djparties.block.entity.RegieConsoleBlockEntity;
import fr.killian.djparties.block.entity.TurntableBlockEntity;
import fr.killian.djparties.light.SLBlocks;
import fr.killian.djparties.light.blocks.LampBlock;
import fr.killian.djparties.regie.Device;
import fr.killian.djparties.regie.DeviceType;
import fr.killian.djparties.regie.Mode;
import fr.killian.djparties.regie.Network;
import fr.killian.djparties.regie.RegieOp;
import fr.killian.djparties.regie.RegieService;
import fr.killian.djparties.regie.RegieSettings;
import fr.killian.djparties.regie.RegieSnapshot;
import fr.killian.djparties.registry.ModBlocks;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** La regie de bout en bout, sur un vrai serveur : droits, liaison, portee, effets, lumieres, tempo, arret d'urgence, diffusion a plusieurs operateurs. */
@GameTestHolder(DJParties.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegieTests {
    private static final String TEMPLATE = "test/plancher";

    private static ServerPlayer player(GameTestHelper helper, String name) {
        return FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
    }

    /** Pose une console (deux moities) au nom du joueur, par le meme chemin que la pose reelle. */
    private static Network console(GameTestHelper helper, ServerPlayer owner, BlockPos rel) {
        var level = helper.getLevel();
        BlockState main = ModBlocks.REGIE_CONSOLE.get().defaultBlockState().setValue(RegieConsoleBlock.PART, RegieConsoleBlock.Part.MAIN);
        BlockPos abs = helper.absolutePos(rel);
        level.setBlock(abs, main, 3);
        ModBlocks.REGIE_CONSOLE.get().setPlacedBy(level, abs, main, owner, new ItemStack(ModBlocks.REGIE_CONSOLE.get()));
        var be = (RegieConsoleBlockEntity) level.getBlockEntity(abs);
        return RegieService.get(level.getServer(), be.network());
    }

    private static void cmd(GameTestHelper helper, ServerPlayer p, Network n, RegieOp op, int a, int b, String s) {
        RegieService.command(helper.getLevel().getServer(), p, n.id, op, a, b, s);
    }

    private static void link(GameTestHelper helper, ServerPlayer p, Network n, BlockPos rel, net.minecraft.world.level.block.Block block, RegieService.LinkResult expected) {
        helper.setBlock(rel, block);
        var r = RegieService.toggleLink(helper.getLevel().getServer(), p, n, helper.getLevel(), helper.absolutePos(rel));
        if (r != expected) {
            helper.fail("liaison de " + block + " en " + rel + " : " + r + " au lieu de " + expected);
        }
    }

    @GameTest(template=TEMPLATE,batch="regie-speakers-pro")
    public static void speakerNetworkAndStylesAreApplied(GameTestHelper helper){
        RegieService.reset();
        ServerPlayer owner=player(helper,"SonoOwner");
        Network n=console(helper,owner,new BlockPos(1,2,1));
        BlockPos table=new BlockPos(3,2,3),speaker=new BlockPos(5,2,3),spot=new BlockPos(5,2,1);
        helper.getLevel().setBlock(helper.absolutePos(table),ModBlocks.TURNTABLE.get().defaultBlockState()
            .setValue(TurntableBlock.PART,TurntableBlock.Part.MAIN),3);
        var result=RegieService.toggleLink(helper.getLevel().getServer(),owner,n,helper.getLevel(),helper.absolutePos(table));
        if(result!=RegieService.LinkResult.LINKED){helper.fail("Turntable link failed: "+result);return;}
        link(helper,owner,n,speaker,ModBlocks.SPEAKER.get(),RegieService.LinkResult.LINKED);
        link(helper,owner,n,spot,ModBlocks.SPOT.get(),RegieService.LinkResult.LINKED);
        var speakers=RegieService.speakersFor(helper.getLevel(),helper.absolutePos(table));
        if(speakers.size()!=1||speakers.get(0).radius()!=64){helper.fail("Speaker routing invalid: "+speakers);return;}
        cmd(helper,owner,n,RegieOp.SET_STYLE,0,5|(2<<4)|(3<<6),"");
        cmd(helper,owner,n,RegieOp.SET_GROUP,0,Mode.ON.ordinal(),"");
        helper.runAfterDelay(3,()->{
            var s=helper.getBlockState(spot);
            if(s.getValue(fr.killian.djparties.block.StageLightBlock.COLOR)!=5||s.getValue(fr.killian.djparties.block.StageLightBlock.INTENSITY)!=2){
                helper.fail("Spot style not applied");return;}
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "regie0")
    public static void consoleCreatesItsNetworkAndBreakingItDeletesIt(GameTestHelper helper) {
        RegieService.reset();
        ServerPlayer owner = player(helper, "Operateur");
        Network n = console(helper, owner, new BlockPos(1, 2, 1));
        if (n == null || !n.owner.equals(owner.getUUID()) || n.consolePos.equals(BlockPos.ZERO)) {
            helper.fail("reseau absent ou mal rempli : " + n);
            return;
        }
        UUID id = n.id;
        // la moitie EXT est a gauche de la face avant : on la casse, le tout disparait et le reseau avec
        helper.getLevel().setBlock(helper.absolutePos(new BlockPos(0, 2, 1)), Blocks.AIR.defaultBlockState(), 3);
        helper.runAfterDelay(2, () -> {
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(1, 2, 1));
            if (RegieService.get(helper.getLevel().getServer(), id) != null) {
                helper.fail("le reseau existe encore apres la destruction de la console");
                return;
            }
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "regie1")
    public static void wirelessLinkRespectsRangeRackAndOwnership(GameTestHelper helper) {
        RegieService.reset();
        ServerPlayer owner = player(helper, "Operateur"), stranger = player(helper, "Passant");
        Network n = console(helper, owner, new BlockPos(1, 2, 1));
        RegieSettings.reset();
        try {
            RegieSettings.linkRange = 3;
            RegieSettings.rackRange = 6;
            link(helper, owner, n, new BlockPos(3, 2, 1), ModBlocks.SMOKE_MACHINE.get(), RegieService.LinkResult.LINKED);
            link(helper, owner, n, new BlockPos(6, 2, 6), ModBlocks.WATER_CANNON.get(), RegieService.LinkResult.OUT_OF_RANGE);
            link(helper, owner, n, new BlockPos(3, 2, 3), ModBlocks.REGIE_RACK.get(), RegieService.LinkResult.LINKED);
            link(helper, owner, n, new BlockPos(6, 2, 6), ModBlocks.WATER_CANNON.get(), RegieService.LinkResult.LINKED);   // maintenant via le rack
            link(helper, stranger, n, new BlockPos(5, 2, 1), ModBlocks.FLAME_THROWER.get(), RegieService.LinkResult.NOT_ALLOWED);
            link(helper, owner, n, new BlockPos(2, 2, 4), Blocks.STONE, RegieService.LinkResult.NOT_A_DEVICE);
            link(helper, owner, n, new BlockPos(3, 2, 1), ModBlocks.SMOKE_MACHINE.get(), RegieService.LinkResult.UNLINKED);  // second clic : delie
            if (n.devices.size() != 2 || n.count(DeviceType.WATER) != 1 || n.count(DeviceType.RACK) != 1) {
                helper.fail("appareils lies attendus : eau + rack, obtenu " + n.devices.size());
                return;
            }
            // le rack disparait : l'eau n'est plus joignable, et l'appareil disparu est retire de la liste a la verification suivante
            helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
            RegieSnapshot snap = RegieService.snapshot(helper.getLevel().getServer(), n, true);
            boolean waterOut = snap.devices().stream().anyMatch(d -> d.type() == DeviceType.WATER && d.status() == RegieSnapshot.OUT_OF_RANGE);
            boolean rackGone = snap.devices().stream().anyMatch(d -> d.type() == DeviceType.RACK && d.status() == RegieSnapshot.MISSING);
            if (!waterOut || !rackGone) {
                helper.fail("etats attendus : eau hors de portee et rack disparu, obtenu " + snap.devices());
                return;
            }
            helper.succeed();
        } finally {
            RegieSettings.reset();
        }
    }

    @GameTest(template = TEMPLATE, batch = "regie2", timeoutTicks = 200)
    public static void lightsEffectsPermissionsAndEmergencyStop(GameTestHelper helper) {
        RegieService.reset();
        RegieSettings.reset();
        ServerPlayer owner = player(helper, "Operateur"), stranger = player(helper, "Passant");
        Network n = console(helper, owner, new BlockPos(1, 2, 1));
        BlockPos lamp = new BlockPos(4, 3, 1), flame = new BlockPos(4, 2, 4);
        link(helper, owner, n, lamp, SLBlocks.ILLUMINANTBLOCK.get(), RegieService.LinkResult.LINKED);
        link(helper, owner, n, flame, ModBlocks.FLAME_THROWER.get(), RegieService.LinkResult.LINKED);
        link(helper, owner, n, new BlockPos(5, 2, 4), ModBlocks.SMOKE_MACHINE.get(), RegieService.LinkResult.LINKED);
        // un inconnu sans droit : ses ordres sont ignores
        cmd(helper, stranger, n, RegieOp.SET_GROUP, 0, Mode.ON.ordinal(), "");
        if (n.groups[0] != Mode.OFF) {
            helper.fail("un joueur sans droit a pu piloter");
            return;
        }
        cmd(helper, owner, n, RegieOp.SET_GROUP, 0, Mode.ON.ordinal(), "");
        cmd(helper, owner, n, RegieOp.SET_EFFECT, DeviceType.FLAME.ordinal(), Mode.ON.ordinal(), "");
        // ordres invalides : mode interdit pour un effet, groupe hors bornes
        cmd(helper, owner, n, RegieOp.SET_EFFECT, DeviceType.SMOKE.ordinal(), Mode.STROBE.ordinal(), "");
        cmd(helper, owner, n, RegieOp.SET_GROUP, 99, Mode.ON.ordinal(), "");
        if (n.effects[DeviceType.SMOKE.ordinal()] != Mode.OFF) {
            helper.fail("mode STROBE accepte pour un effet");
            return;
        }
        BlockPos frontOfFlame = flame.north(), above = flame.above();
        helper.runAfterDelay(12, () -> {
            if (!helper.getBlockState(lamp).getValue(LampBlock.ON)) {
                helper.fail("la lampe du groupe 1 n'est pas allumee par la regie");
                return;
            }
            RegieSnapshot snap = RegieService.snapshot(helper.getLevel().getServer(), n, false);
            if (!snap.devices().stream().anyMatch(d -> d.type() == DeviceType.FLAME && d.active())) {
                helper.fail("le lance-feu devrait etre actif");
                return;
            }
            // un invite ouvert a tous peut piloter, mais pas gerer
            n.openAccess = true;
            cmd(helper, stranger, n, RegieOp.OPEN_ACCESS, 0, 0, "");
            cmd(helper, stranger, n, RegieOp.SET_GROUP, 1, Mode.ON.ordinal(), "");
            if (n.groups[1] != Mode.ON || !n.openAccess) {
                helper.fail("acces libre : le pilotage devait marcher et rester ouvert");
                return;
            }
            cmd(helper, stranger, n, RegieOp.OPEN_ACCESS, 0, 0, "");   // gerer : reserve au proprietaire
            if (!n.openAccess) {
                helper.fail("un invite a pu fermer l'acces");
                return;
            }
            // arret d'urgence : tout effet s'eteint et rien ne le rallume
            cmd(helper, stranger, n, RegieOp.EMERGENCY, 1, 0, "");
            cmd(helper, owner, n, RegieOp.SET_EFFECT, DeviceType.SMOKE.ordinal(), Mode.ON.ordinal(), "");
            if (!n.emergency || n.effects[DeviceType.FLAME.ordinal()] != Mode.OFF || n.effects[DeviceType.SMOKE.ordinal()] != Mode.OFF) {
                helper.fail("arret d'urgence non applique : " + n.emergency + " " + java.util.Arrays.toString(n.effects));
                return;
            }
            // le feu ne pose et ne detruit jamais de bloc
            helper.runAfterDelay(20, () -> {
                if (!helper.getBlockState(frontOfFlame).isAir() || !helper.getBlockState(above).isAir()
                        || !helper.getBlockState(flame).is(ModBlocks.FLAME_THROWER.get())) {
                    helper.fail("le lance-feu a modifie le monde : " + helper.getBlockState(frontOfFlame) + " / " + helper.getBlockState(above));
                    return;
                }
                cmd(helper, owner, n, RegieOp.SET_GROUP, 0, Mode.OFF.ordinal(), "");
                helper.runAfterDelay(6, () -> {
                    if (helper.getBlockState(lamp).getValue(LampBlock.ON)) {
                        helper.fail("la lampe ne s'eteint pas avec le groupe");
                        return;
                    }
                    helper.succeed();
                });
            });
        });
    }

    /** Plusieurs operateurs : chacun voit en quelques ticks ce que fait l'autre, sans rouvrir l'ecran. */
    @GameTest(template = TEMPLATE, batch = "regie3", timeoutTicks = 200)
    public static void everyOperatorSeesTheOthersChangesInRealTime(GameTestHelper helper) {
        RegieService.reset();
        RegieSettings.reset();
        ServerPlayer a = player(helper, "Alice"), b = player(helper, "Bob"), c = player(helper, "Carol");
        Network n = console(helper, a, new BlockPos(1, 2, 1));
        n.openAccess = true;
        Map<UUID, RegieSnapshot> got = new HashMap<>();
        Map<UUID, Integer> count = new HashMap<>();
        var previous = RegieService.broadcaster;
        var previousLookup = RegieService.playerLookup;
        Map<UUID, ServerPlayer> online = Map.of(a.getUUID(), a, b.getUUID(), b, c.getUUID(), c);
        RegieService.playerLookup = (srv, id) -> online.get(id);
        RegieService.broadcaster = (p, s) -> {
            got.put(p.getUUID(), s);
            count.merge(p.getUUID(), 1, Integer::sum);
        };
        MinecraftServer server = helper.getLevel().getServer();
        RegieService.open(server, a, n.id);
        RegieService.open(server, b, n.id);
        RegieService.open(server, c, n.id);
        cmd(helper, b, n, RegieOp.SET_GROUP, 2, Mode.STROBE.ordinal(), "");
        cmd(helper, c, n, RegieOp.SET_EFFECT, DeviceType.CONFETTI.ordinal(), Mode.BAR.ordinal(), "");
        helper.runAfterDelay(8, () -> {
            for (ServerPlayer p : new ServerPlayer[]{a, b, c}) {
                RegieSnapshot s = got.get(p.getUUID());
                if (s == null || s.groups()[2] != Mode.STROBE || s.effects()[DeviceType.CONFETTI.ordinal()] != Mode.BAR || s.viewers() != 3) {
                    RegieService.broadcaster = previous;
                    RegieService.playerLookup = previousLookup;
                    helper.fail(p.getGameProfile().getName() + " n'a pas recu l'etat a jour : " + (s == null ? "rien" : s.groups()[2] + " " + s.viewers() + " operateurs"));
                    return;
                }
                if (!s.log().stream().anyMatch(l -> l.contains("Bob")) || !s.log().stream().anyMatch(l -> l.contains("Carol"))) {
                    RegieService.broadcaster = previous;
                    RegieService.playerLookup = previousLookup;
                    helper.fail("le journal doit nommer les operateurs : " + s.log());
                    return;
                }
            }
            int before = count.get(b.getUUID());
            RegieService.close(c, n.id);
            cmd(helper, a, n, RegieOp.SET_GROUP, 3, Mode.ON.ordinal(), "");
            helper.runAfterDelay(8, () -> {
                RegieService.broadcaster = previous;
                    RegieService.playerLookup = previousLookup;
                if (RegieService.viewers(n.id) != 2) {
                    helper.fail("2 operateurs attendus apres la fermeture de Carol : " + RegieService.viewers(n.id));
                    return;
                }
                if (got.get(b.getUUID()).groups()[3] != Mode.ON || count.get(b.getUUID()) <= before) {
                    helper.fail("Bob n'a pas vu le changement d'Alice");
                    return;
                }
                if (got.get(c.getUUID()).groups()[3] == Mode.ON) {
                    helper.fail("Carol a ferme l'ecran : elle ne doit plus rien recevoir");
                    return;
                }
                helper.succeed();
            });
        });
    }

    /** Le tempo vient de la platine : lumieres et effets suivent les temps de la piste en lecture. */
    @GameTest(template = TEMPLATE, batch = "regie4", timeoutTicks = 260)
    public static void lightsAndEffectsFollowTheTurntableBeat(GameTestHelper helper) {
        RegieService.reset();
        RegieSettings.reset();
        ServerPlayer owner = player(helper, "Operateur");
        Network n = console(helper, owner, new BlockPos(1, 2, 1));
        BlockPos deck = new BlockPos(5, 2, 5), lamp = new BlockPos(3, 3, 4), alt = new BlockPos(4, 3, 4);
        helper.setBlock(deck, ModBlocks.TURNTABLE.get().defaultBlockState().setValue(TurntableBlock.PART, TurntableBlock.Part.MAIN)
                .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.NORTH));
        link(helper, owner, n, deck, ModBlocks.TURNTABLE.get().defaultBlockState().setValue(TurntableBlock.PART, TurntableBlock.Part.MAIN).getBlock(), RegieService.LinkResult.LINKED);
        link(helper, owner, n, lamp, SLBlocks.ILLUMINANTBLOCK.get(), RegieService.LinkResult.LINKED);
        link(helper, owner, n, alt, SLBlocks.ILLUMINANTBLOCK.get(), RegieService.LinkResult.LINKED);
        cmd(helper, owner, n, RegieOp.SET_DEVICE_GROUP, 1, 0, n.devices.get(2).id.toString());
        BlockPos floor = new BlockPos(2, 2, 5);
        link(helper, owner, n, floor, ModBlocks.DANCE_FLOOR.get(), RegieService.LinkResult.LINKED);
        var be = (TurntableBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(deck));
        var d = be.state().a;
        d.trackId = "00000000-0000-4000-8000-0000000000bb";
        d.durationMs = 200_000;
        d.bpm = 120;
        d.playing = true;
        be.state().crossfader = -1f;
        cmd(helper, owner, n, RegieOp.SET_GROUP, 0, Mode.BEAT.ordinal(), "");
        cmd(helper, owner, n, RegieOp.SET_GROUP, 1, Mode.ALT.ordinal(), "");
        cmd(helper, owner, n, RegieOp.SET_EFFECT, DeviceType.CONFETTI.ordinal(), Mode.BAR.ordinal(), "");
        boolean[] seen = new boolean[4];   // lampe BEAT : allumee puis eteinte ; lampe ALT : allumee puis eteinte
        long[] pulses = {0};
        java.util.Set<Integer> patterns = new java.util.HashSet<>();
        int[] floorDark = {0};
        helper.onEachTick(() -> {
            var fs = helper.getBlockState(floor);
            if (helper.getTick() > 20) {
                patterns.add(fs.getValue(fr.killian.djparties.block.DanceFloorBlock.PATTERN));
                if (!fs.getValue(fr.killian.djparties.block.StageLights.ON)) {
                    floorDark[0]++;
                }
            }
            seen[helper.getBlockState(lamp).getValue(LampBlock.ON) ? 0 : 1] = true;
            seen[helper.getBlockState(alt).getValue(LampBlock.ON) ? 2 : 3] = true;
            if (n.pulseUntil[DeviceType.CONFETTI.ordinal()] > 0) {
                pulses[0]++;
            }
        });
        helper.runAfterDelay(100, () -> {
            if (!(seen[0] && seen[1])) {
                helper.fail("la lampe en mode TEMPS doit clignoter avec le tempo : " + java.util.Arrays.toString(seen));
                return;
            }
            if (!(seen[2] && seen[3])) {
                helper.fail("la lampe en mode ALTERNE doit alterner : " + java.util.Arrays.toString(seen));
                return;
            }
            if (n.lastBpm != 120 || n.beatCount < 4) {
                helper.fail("tempo lu : " + n.lastBpm + " BPM, temps " + n.beatCount);
                return;
            }
            if (floorDark[0] != 0 || patterns.size() < 3) {
                helper.fail("le sol lumineux doit rester allume et changer de motif a chaque temps : " + floorDark[0] + " ticks eteint, motifs " + patterns);
                return;
            }
            if (pulses[0] == 0) {
                helper.fail("le mode MESURE n'a declenche aucune impulsion de confettis");
                return;
            }
            // la piste s'arrete : le tempo disparait
            d.playing = false;
            helper.runAfterDelay(6, () -> {
                if (n.lastBpm != 0) {
                    helper.fail("le tempo doit disparaitre quand rien ne joue");
                    return;
                }
                helper.succeed();
            });
        });
    }
}
