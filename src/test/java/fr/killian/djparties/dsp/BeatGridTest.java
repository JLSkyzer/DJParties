package fr.killian.djparties.dsp;
import fr.killian.djparties.dj.BeatGrid;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class BeatGridTest {
    @Test void quantizeAndBeatIndexUseOffset() {
        assertEquals(620, BeatGrid.nearest(670, 120, 120));
        assertEquals(1, BeatGrid.index(680, 120, 120));
        assertEquals(0, BeatGrid.index(619, 120, 120));
    }
    @Test void syncAlignsPhaseAcrossDifferentTempos() {
        long synced = BeatGrid.matchPhase(1050, 120, 100, 750, 100, 0);
        assertEquals(1225, synced);
        assertEquals(1050, BeatGrid.matchPhase(1050, 0, 100, 750, 100, 0));
    }
}
