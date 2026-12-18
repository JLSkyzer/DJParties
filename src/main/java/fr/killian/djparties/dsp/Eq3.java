package fr.killian.djparties.dsp;

/** Egaliseur 3 bandes stereo (graves 200 Hz, mediums 1 kHz, aigus 4 kHz). Reglage -1 (coupe) .. +1 (+6 dB). */
public final class Eq3 {
    private final Biquad[][] bands = new Biquad[2][3];
    private final double sampleRate;
    private float lastLow = Float.NaN, lastMid = Float.NaN, lastHigh = Float.NaN;

    public Eq3(double sampleRate) {
        this.sampleRate = sampleRate;
        for (Biquad[] ch : bands) {
            for (int i = 0; i < 3; i++) {
                ch[i] = new Biquad();
            }
        }
    }

    static double toDb(float v) {
        return v < 0 ? -40.0 * -v : 6.0 * v;
    }

    public void set(float low, float mid, float high) {
        if (low == lastLow && mid == lastMid && high == lastHigh) {
            return;
        }
        lastLow = low;
        lastMid = mid;
        lastHigh = high;
        for (Biquad[] ch : bands) {
            ch[0].lowShelf(sampleRate, 200, toDb(low));
            ch[1].peaking(sampleRate, 1000, 0.8, toDb(mid));
            ch[2].highShelf(sampleRate, 4000, toDb(high));
        }
    }

    public boolean isFlat() {
        return lastLow == 0 && lastMid == 0 && lastHigh == 0;
    }

    public void process(float[] l, float[] r, int n) {
        for (int i = 0; i < n; i++) {
            float x = l[i], y = r[i];
            for (int b = 0; b < 3; b++) {
                x = bands[0][b].process(x);
                y = bands[1][b].process(y);
            }
            l[i] = x;
            r[i] = y;
        }
    }
}
