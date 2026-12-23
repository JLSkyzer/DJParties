package fr.killian.djparties.dsp;
import fr.killian.djparties.dj.*;
import fr.killian.djparties.storage.TrackInfo;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class AutoSetTest {
    @Test void preloadsAndTransitionsWhenScreenIsAbsent() {
        MixState s = new MixState();
        AutoSet set = new AutoSet();
        set.start(s, List.of(new TrackInfo("a", "A", 20000, 120, 10), new TrackInfo("b", "B", 30000, 120, 10)), 8000);
        assertTrue(s.autoPlay); assertTrue(s.a.playing); assertFalse(s.b.playing); assertEquals("b", s.b.trackId);
        s.a.positionMs = 12000; set.tick(s, 1000);
        assertTrue(s.b.playing); assertTrue(s.crossfader > -1);
        for (int i=0;i<7;i++) set.tick(s, 1000);
        assertEquals(1, s.crossfader, 0.001); assertFalse(s.a.playing); assertTrue(s.b.playing);
        s.b.playing = false; set.tick(s, 50); assertFalse(s.autoPlay);
    }
}
