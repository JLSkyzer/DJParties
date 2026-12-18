package fr.killian.djparties.download;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AudioAnalysisTest {
    private static final int RATE = AudioAnalysis.SAMPLE_RATE;

    /** Un "kick" (sinus de 60 Hz qui decroit) a chaque temps, sur du bruit leger. */
    private static short[] clickTrack(double bpm, double seconds) {
        short[] pcm = new short[(int) (RATE * seconds)];
        java.util.Random rnd = new java.util.Random(1);
        for (int i = 0; i < pcm.length; i++) {
            pcm[i] = (short) (rnd.nextGaussian() * 200);
        }
        double beat = 60.0 / bpm;
        for (double t = 0; t < seconds; t += beat) {
            int start = (int) (t * RATE);
            for (int i = 0; i < RATE / 10 && start + i < pcm.length; i++) {
                double env = Math.exp(-i / (RATE * 0.02));
                pcm[start + i] += (short) (20000 * env * Math.sin(2 * Math.PI * 60 * i / RATE));
            }
        }
        return pcm;
    }

    @Test
    void bpmIsFoundForCommonTempos() {
        for (double bpm : new double[]{90, 100, 120, 128, 140, 174}) {
            double found = AudioAnalysis.estimateBpm(clickTrack(bpm, 30));
            assertEquals(bpm, found, 1.5, "tempo attendu " + bpm);
        }
    }

    @Test
    void silenceAndShortSoundsHaveNoBpm() {
        assertEquals(0, AudioAnalysis.estimateBpm(new short[RATE * 30]));
        assertEquals(0, AudioAnalysis.estimateBpm(new short[RATE]));
    }

    @Test
    void wavePeaksAreNormalizedPerHundredMs() {
        short[] pcm = new short[RATE * 2];
        pcm[RATE / 10 + 5] = 8000;      // tranche 1
        pcm[RATE + 3] = -4000;          // tranche 10
        byte[] wave = AudioAnalysis.wavePeaks(pcm);
        assertEquals(20, wave.length);
        assertEquals(255, wave[1] & 0xff);
        assertEquals(128, wave[10] & 0xff);
        assertEquals(0, wave[0] & 0xff);
    }
}
