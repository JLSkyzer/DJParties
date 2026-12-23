package fr.killian.djparties.dsp;

/** Granular overlap-add with short waveform-similarity search (WSOLA), stereo locked.
 * The transport clock is independent from the sample read rate, so tempo changes preserve pitch.
 * Each grain is read at the native sample rate. */
final class KeyLock {
    private static final int HOP = 768, SEARCH = 192, STRIDE = 12;
    private double previous, current;
    private int phase;
    private boolean initialized;
    void reset() { initialized = false; phase = 0; }

    void sample(PcmTrack track, double logical, double nativeStep, float[] left, float[] right, int at) {
        if (!initialized) {
            previous = logical - HOP * nativeStep; current = logical;
            initialized = true; phase = 0;
        } else if (phase >= HOP) {
            previous = current;
            double reference = previous + HOP * nativeStep;
            current = bestStart(track, reference, logical, nativeStep);
            phase = 0;
        }
        double a = previous + (HOP + phase) * nativeStep;
        double b = current + phase * nativeStep;
        float mix = 0.5f - 0.5f * (float) Math.cos(Math.PI * phase / HOP);
        left[at] = read(track, a, 0) * (1 - mix) + read(track, b, 0) * mix;
        right[at] = read(track, a, 1) * (1 - mix) + read(track, b, 1) * mix;
        phase++;
    }

    private static double bestStart(PcmTrack track, double ref, double expected, double step) {
        double best = expected, bestScore = -Double.MAX_VALUE;
        for (int offset = -SEARCH; offset <= SEARCH; offset += STRIDE) {
            double candidate = expected + offset * step;
            if (candidate < 0 || candidate >= track.frames - 2) continue;
            double dot = 0, aa = 1e-8, bb = 1e-8;
            for (int j = 0; j < HOP; j += 24) {
                float a = read(track, ref + j * step, 0) + read(track, ref + j * step, 1);
                float b = read(track, candidate + j * step, 0) + read(track, candidate + j * step, 1);
                dot += a * b; aa += a * a; bb += b * b;
            }
            double score = dot / Math.sqrt(aa * bb) - 0.002 * Math.abs(offset) / SEARCH;
            if (score > bestScore) { bestScore = score; best = candidate; }
        }
        return best;
    }
    private static float read(PcmTrack track, double pos, int channel) {
        if (pos < 0 || pos >= track.frames - 1) return 0;
        int i = (int) pos;
        float f = (float) (pos - i);
        return (track.data[2*i+channel] * (1-f) + track.data[2*i+2+channel] * f) / 32768f;
    }
}
