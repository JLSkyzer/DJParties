package fr.killian.djparties.client.audio;

import static org.junit.jupiter.api.Assertions.*;

import fr.killian.djparties.dsp.PcmTrack;
import org.junit.jupiter.api.Test;

/** L'ecoute de l'ordinateur. Sans peripherique audio (cas des essais), la position suit l'horloge : c'est ce qui est verifie ici. */
class TrackPreviewTest {
    private static PcmTrack silence(int seconds) {
        return new PcmTrack(new short[44100 * 2 * seconds], 44100);
    }

    private static boolean waitFor(java.util.function.BooleanSupplier ok, long maxMs) throws InterruptedException {
        long end = System.currentTimeMillis() + maxMs;
        while (System.currentTimeMillis() < end) {
            if (ok.getAsBoolean()) {
                return true;
            }
            Thread.sleep(10);
        }
        return ok.getAsBoolean();
    }

    @Test
    void playsFromTheRequestedPointThenSeeksAndPauses() throws Exception {
        TrackPreview p = new TrackPreview();
        try {
            p.setTrackForTest("a", silence(10));
            p.play(2000);
            p.tick("a");
            assertTrue(p.isPlaying());
            Thread.sleep(600);
            long pos = p.positionMs();
            assertTrue(pos >= 2400 && pos < 3600, "position apres 0,6 s : " + pos);

            p.seek(7000);
            assertTrue(waitFor(() -> p.positionMs() >= 7000 && p.positionMs() < 7600, 1000), "apres le saut : " + p.positionMs());

            p.pause();
            assertFalse(p.isPlaying());
            Thread.sleep(100);
            long frozen = p.positionMs();
            Thread.sleep(250);
            assertEquals(frozen, p.positionMs(), "en pause la position ne bouge plus");

            p.play(frozen);
            p.tick("a");
            assertTrue(waitFor(() -> p.positionMs() > frozen + 150, 1500), "la reprise repart de la ou on etait");
        } finally {
            p.close();
        }
    }

    @Test
    void reachesTheEndExactlyOnce() throws Exception {
        TrackPreview p = new TrackPreview();
        try {
            p.setTrackForTest("a", silence(1));
            p.play(0);
            p.tick("a");
            assertTrue(waitFor(() -> !p.isPlaying(), 3000), "le son de 1 s doit se terminer");
            assertTrue(p.pollEnded());
            assertFalse(p.pollEnded(), "la fin n'est annoncee qu'une fois");
            assertEquals(1000, p.positionMs());
        } finally {
            p.close();
        }
    }

    @Test
    void choosingAnotherSoundStopsThePreview() throws Exception {
        TrackPreview p = new TrackPreview();
        try {
            p.setTrackForTest("a", silence(5));
            p.play(0);
            p.tick("a");
            assertTrue(p.isPlaying());
            p.tick("b");
            assertFalse(p.isPlaying());
            assertFalse(p.isLoading());
            assertEquals(0, p.positionMs());
        } finally {
            p.close();
        }
    }
}
