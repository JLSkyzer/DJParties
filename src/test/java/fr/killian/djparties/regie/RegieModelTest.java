package fr.killian.djparties.regie;

import static org.junit.jupiter.api.Assertions.*;

import fr.killian.djparties.dj.MixState;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class RegieModelTest {
    private static Network sample() {
        Network n = new Network(UUID.randomUUID(), "Regie de Killian", UUID.randomUUID(), "Killian", "minecraft:overworld", new BlockPos(10, 64, -3));
        n.devices.add(new Device(UUID.randomUUID(), DeviceType.SMOKE, "minecraft:overworld", new BlockPos(12, 64, -3), "fumee scene", 0));
        n.devices.add(new Device(UUID.randomUUID(), DeviceType.LIGHT, "minecraft:overworld", new BlockPos(14, 66, 0), "", 5));
        n.groups[5] = Mode.ALT;
        n.groups[1] = Mode.STROBE;
        n.effects[2] = Mode.BEAT;
        n.guests.put(UUID.randomUUID(), "Bob");
        n.openAccess = true;
        n.scenes[2] = new Network.Scene(n.groups.clone(), n.effects.clone());
        return n;
    }

    @Test
    void networkSurvivesASaveAndReload() {
        Network n = sample();
        Network back = Network.load(n.save());
        assertEquals(n.id, back.id);
        assertEquals("Regie de Killian", back.name);
        assertEquals(n.owner, back.owner);
        assertEquals(new BlockPos(10, 64, -3), back.consolePos);
        assertEquals(2, back.devices.size());
        assertEquals(DeviceType.LIGHT, back.devices.get(1).type);
        assertEquals(5, back.devices.get(1).group);
        assertEquals("fumee scene", back.devices.get(0).name);
        assertEquals(Mode.ALT, back.groups[5]);
        assertEquals(Mode.STROBE, back.groups[1]);
        assertTrue(back.openAccess);
        assertEquals(1, back.guests.size());
        assertNotNull(back.scenes[2]);
        assertNull(back.scenes[0]);
        assertEquals(Mode.BEAT, back.scenes[2].effects()[2]);
    }

    @Test
    void effectsAndEmergencyDoNotRestartByThemselvesAfterARestart() {
        Network n = sample();
        n.emergency = true;
        Network back = Network.load(n.save());
        assertEquals(Mode.OFF, back.effects[2], "un redemarrage ne doit rien declencher");
        assertFalse(back.emergency);
        assertEquals(Mode.ALT, back.groups[5], "les lumieres gardent leur reglage");
    }

    @Test
    void aCorruptedModeInTheSaveIsHarmless() {
        var tag = sample().save();
        var scene = (net.minecraft.nbt.CompoundTag) tag.getList("Scenes", 10).get(0);
        scene.putIntArray("Effects", new int[]{99, 4, -1, 3, 2});   // 4 = ALT : interdit pour un effet
        tag.putIntArray("Groups", new int[]{3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3});   // plus long que 8 ; 3 = BAR : interdit pour une lumiere
        Network back = Network.load(tag);
        Mode[] fx = back.scenes[2].effects();
        assertEquals(Mode.OFF, fx[0]);
        assertEquals(Mode.OFF, fx[1]);
        assertEquals(Mode.OFF, fx[2]);
        assertEquals(Mode.BAR, fx[3]);
        assertEquals(Mode.BEAT, fx[4]);
        assertEquals(Mode.OFF, back.groups[0]);
    }

    @Test
    void snapshotCrossesTheNetworkIntact() {
        RegieSnapshot s = new RegieSnapshot(UUID.randomUUID(), "Ma regie", "Killian", true, true, true,
                new Mode[]{Mode.ON, Mode.OFF, Mode.BEAT, Mode.BAR, Mode.OFF}, new Mode[]{Mode.OFF, Mode.ON, Mode.ALT, Mode.STROBE, Mode.BEAT, Mode.OFF, Mode.OFF, Mode.ON},
                List.of(new RegieSnapshot.DeviceView(UUID.randomUUID(), DeviceType.WATER, "lance-eau", 0, new BlockPos(1, 2, 3), RegieSnapshot.OK, true, false),
                        new RegieSnapshot.DeviceView(UUID.randomUUID(), DeviceType.LIGHT, "", 6, new BlockPos(-4, 70, 9), RegieSnapshot.OUT_OF_RANGE, false, true)),
                new boolean[]{true, false, false, true}, 127.5, 4321L, 3, List.of("Bob\u001fdjparties.log.stop"),
                List.of(new RegieSnapshot.GuestView(UUID.randomUUID(), "Bob")), 64, 128, 64);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        s.encode(buf);
        RegieSnapshot back = RegieSnapshot.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals("Ma regie", back.name());
        assertTrue(back.emergency());
        assertEquals(Mode.STROBE, back.groups()[3]);
        assertEquals(2, back.devices().size());
        assertEquals(RegieSnapshot.OUT_OF_RANGE, back.devices().get(1).status());
        assertTrue(back.devices().get(1).lit());
        assertEquals(127.5, back.bpm());
        assertEquals(4321L, back.beat());
        assertArrayEquals(java.util.Arrays.copyOf(new boolean[]{true, false, false, true}, Network.SCENES), back.sceneSaved());
        assertEquals("Bob\u001fdjparties.log.stop", back.log().get(0));
        assertEquals(128, back.rackRange());
        assertEquals(1, back.count(DeviceType.WATER));
        assertEquals(1, back.countGroup(6));
        assertFalse(back.withManage(false).canManage());
    }

    @Test
    void theBeatComesFromTheLoudestPlayingDeck() {
        MixState mix = new MixState();
        assertNull(BeatClock.read(mix), "rien ne joue");
        mix.a.trackId = "a";
        mix.a.bpm = 120;
        mix.a.playing = true;
        mix.b.trackId = "b";
        mix.b.bpm = 90;
        mix.b.playing = true;
        mix.crossfader = -1;
        assertEquals(120, BeatClock.read(mix).bpm());
        mix.crossfader = 1;
        assertEquals(90, BeatClock.read(mix).bpm());
        mix.b.gain = 0;
        mix.crossfader = 0;
        mix.a.gain = 0.8f;
        assertEquals(120, BeatClock.read(mix).bpm(), "une voie a zero ne donne pas le tempo");
        mix.crossfader = 0.99f;
        assertNull(BeatClock.read(mix), "la voie A est quasi coupee et B est a zero : rien d'audible");
        mix.crossfader = 0;
        mix.a.bpm = 20;
        assertNull(BeatClock.read(mix), "un tempo absurde est ignore");
        assertEquals(2, BeatClock.beatIndex(1000, 120));
        assertEquals(0, BeatClock.beatIndex(499, 120));
        assertEquals(4, BeatClock.beatIndex(2000, 120));
    }

    @Test
    void namesAreCleanedAndModesAreSeparatedByKind() {
        assertEquals("a b", Device.clean("a\tb"));
        assertEquals(24, Device.clean("x".repeat(100)).length());
        assertEquals("", Device.clean(null));
        assertTrue(Mode.BEAT.allowedForEffects() && Mode.BEAT.allowedForLights());
        assertFalse(Mode.ALT.allowedForEffects());
        assertFalse(Mode.BAR.allowedForLights());
        assertTrue(DeviceType.CONFETTI.isEffect());
        assertFalse(DeviceType.LIGHT.isEffect());
        assertEquals(DeviceType.LIGHT, DeviceType.byOrdinal(99), "valeur inconnue : lumiere, jamais une exception");
        assertNull(RegieOp.byOrdinal(-1));
        assertEquals(RegieOp.RENAME_NETWORK, RegieOp.byOrdinal(12));
        assertEquals(RegieOp.SET_STYLE, RegieOp.byOrdinal(RegieOp.values().length - 1));
        assertEquals(Device.GROUPS - 1, new Device(UUID.randomUUID(), DeviceType.LIGHT, "d", BlockPos.ZERO, "", 40).group);
    }
}
