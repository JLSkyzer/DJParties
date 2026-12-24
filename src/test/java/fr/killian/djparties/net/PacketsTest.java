package fr.killian.djparties.net;

import static org.junit.jupiter.api.Assertions.*;

import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class PacketsTest {
    private static MixState sample() {
        MixState m = new MixState();
        m.usbId = UUID.randomUUID();
        m.crossfader = 0.37f;
        m.master = 0.66f;
        m.radius = 41;
        DeckState d = m.b;
        d.trackId = UUID.randomUUID().toString();
        d.durationMs = 181_000;
        d.bpm = 127.5;
        d.playing = true;
        d.positionMs = 61_234;
        d.seekSerial = 9;
        d.tempo = 1.07f;
        d.gain = 0.5f;
        d.low = -0.4f;
        d.mid = 0.2f;
        d.high = 0.9f;
        d.filter = -0.6f;
        d.loop = true;
        d.loopStartMs = 10_000;
        d.loopEndMs = 12_000;
        d.echo = 0.3f;
        d.reverb = 0.2f;
        d.flanger = 0.1f;
        d.scratch = true;
        d.scratchRate = -1.5f;
        return m;
    }

    private static void assertSame(MixState a, MixState b) {
        assertEquals(a.usbId, b.usbId);
        assertEquals(a.crossfader, b.crossfader);
        assertEquals(a.master, b.master);
        assertEquals(a.radius, b.radius);
        for (int i = 0; i < 2; i++) {
            DeckState x = a.deck(i), y = b.deck(i);
            assertEquals(x.trackId, y.trackId);
            assertEquals(x.durationMs, y.durationMs);
            assertEquals(x.bpm, y.bpm);
            assertEquals(x.playing, y.playing);
            assertEquals(x.positionMs, y.positionMs);
            assertEquals(x.seekSerial, y.seekSerial);
            assertEquals(x.tempo, y.tempo);
            assertEquals(x.gain, y.gain);
            assertEquals(x.low, y.low);
            assertEquals(x.mid, y.mid);
            assertEquals(x.high, y.high);
            assertEquals(x.filter, y.filter);
            assertEquals(x.loop, y.loop);
            assertEquals(x.loopStartMs, y.loopStartMs);
            assertEquals(x.loopEndMs, y.loopEndMs);
            assertEquals(x.echo, y.echo);
            assertEquals(x.reverb, y.reverb);
            assertEquals(x.flanger, y.flanger);
            assertEquals(x.scratch, y.scratch);
            assertEquals(x.scratchRate, y.scratchRate);
        }
    }

    @Test
    void mixSyncSurvivesTheWire() {
        MixState original = sample();
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        new Packets.MixSync(new BlockPos(12, -60, -7), original,17,2).encode(buf);
        Packets.MixSync back = Packets.MixSync.decode(buf);
        assertEquals(new BlockPos(12, -60, -7), back.pos());
        assertEquals(17,back.acknowledged());assertEquals(2,back.operators());
        assertSame(original, back.state());
        assertEquals(0, buf.readableBytes(), "tout est lu");
    }

    @Test
    void mixUpdateWithoutUsbSurvivesTheWire() {
        MixState original = sample();
        original.usbId = null;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        new Packets.MixUpdate(5,9,new fr.killian.djparties.dj.MixPatch(1,2,4,original)).encode(buf);
        var update=Packets.MixUpdate.decode(buf);assertSame(original, update.state());assertEquals(5,update.menuId());assertEquals(9,update.sequence());assertEquals(1,update.patch().global());assertEquals(2,update.patch().aMask());assertEquals(4,update.patch().bMask());
    }

    @Test
    void libraryAndAudioPacketsSurviveTheWire() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        var track = new fr.killian.djparties.storage.TrackInfo(UUID.randomUUID().toString(), "Titre accentué é", 61_000, 123.5, 999_999);
        UUID usb = UUID.randomUUID();
        new Packets.LibrarySync(usb, List.of(track), Map.of(track.id(), new long[]{1, -1, 3, -1}), 250, 8).encode(buf);
        var sync = Packets.LibrarySync.decode(buf);
        assertEquals(usb, sync.usbId());
        assertEquals(250, sync.maxTracks());
        assertEquals(8, sync.maxMinutes());
        assertEquals(track, sync.tracks().get(0));
        assertArrayEquals(new long[]{1, -1, 3, -1, -1, -1, -1, -1}, sync.cues().get(track.id()));

        new Packets.RequestAudio(track.id(), new BlockPos(1, 2, 3)).encode(buf);
        var near = Packets.RequestAudio.decode(buf);
        assertEquals(new BlockPos(1, 2, 3), near.pos());
        new Packets.RequestAudio(track.id(), null).encode(buf);
        assertNull(Packets.RequestAudio.decode(buf).pos());

        byte[] data = new byte[Packets.MAX_AUDIO_CHUNK];
        new java.util.Random(3).nextBytes(data);
        new Packets.AudioChunk(track.id(), 4, 9, data).encode(buf);
        var chunk = Packets.AudioChunk.decode(buf);
        assertEquals(4, chunk.index());
        assertEquals(9, chunk.total());
        assertArrayEquals(data, chunk.data());
    }

    @Test
    void autoDjModeAndPhaseSurviveWire(){
        var buf=new FriendlyByteBuf(Unpooled.buffer());new Packets.AutoPlay(true,16,"Night",true).encode(buf);
        var command=Packets.AutoPlay.decode(buf);assertTrue(command.enabled());assertTrue(command.pro());assertEquals(16,command.fadeSeconds());assertEquals("Night",command.playlist());assertEquals(0,buf.readableBytes());
        MixState s=sample();s.autoPlay=true;s.autoPro=true;s.autoStatus="ROLL LOOP";s.queuedTracks=2;s.nextTitle="Next";
        new Packets.MixSync(BlockPos.ZERO,s,12,2).encode(buf);var back=Packets.MixSync.decode(buf);assertTrue(back.state().autoPro);assertEquals("ROLL LOOP",back.state().autoStatus);assertEquals(2,back.state().queuedTracks);assertEquals("Next",back.state().nextTitle);assertEquals(0,buf.readableBytes());
    }

    @Test
    void downloadStatusCarriesThePercent() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        new Packets.DownloadStatus("djparties.stage.downloading", false, false, 37).encode(buf);
        var back = Packets.DownloadStatus.decode(buf);
        assertEquals("djparties.stage.downloading", back.key());
        assertEquals(37, back.percent());
        assertFalse(back.error());
        assertEquals(0, buf.readableBytes());
    }
}
