package fr.killian.djparties.dsp;

/** Flanger : copie retardee de 0,5 a 6 ms dont le retard oscille lentement, avec retour. */
public final class Flanger {
    private final float[][] buf;
    private final int size;
    private final double sampleRate;
    private int pos;
    private double phase;

    public Flanger(double sampleRate) {
        this.sampleRate = sampleRate;
        size = (int) (sampleRate * 0.02);
        buf = new float[2][size];
    }

    public void process(float[] l, float[] r, int n, float amount) {
        if (amount <= 0.001f) {
            java.util.Arrays.fill(buf[0], 0);
            java.util.Arrays.fill(buf[1], 0);
            return;
        }
        double lfoStep = 2 * Math.PI * 0.25 / sampleRate;
        double minD = 0.0005 * sampleRate, span = 0.0055 * sampleRate;
        for (int i = 0; i < n; i++) {
            double delay = minD + span * (0.5 + 0.5 * Math.sin(phase));
            phase += lfoStep;
            double rp = pos - delay;
            while (rp < 0) {
                rp += size;
            }
            int i0 = (int) rp, i1 = (i0 + 1) % size;
            float frac = (float) (rp - i0);
            for (int ch = 0; ch < 2; ch++) {
                float[] b = ch == 0 ? l : r;
                float delayed = buf[ch][i0] * (1 - frac) + buf[ch][i1] * frac;
                buf[ch][pos] = b[i] + delayed * 0.55f;
                b[i] = b[i] * (1 - 0.35f * amount) + delayed * amount * 0.9f;
            }
            if (++pos >= size) {
                pos = 0;
            }
        }
    }
}
