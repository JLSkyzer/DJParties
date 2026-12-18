package fr.killian.djparties.dsp;

/** Echo stereo : ligne a retard avec retour. {@code amount} (0..1) regle la quantite d'echo ajoutee au son direct. */
public final class Echo {
    private final float[][] buf;
    private final int size;
    private int pos;

    public Echo(double sampleRate, double maxSeconds) {
        size = (int) (sampleRate * maxSeconds);
        buf = new float[2][size];
    }

    public void process(float[] l, float[] r, int n, int delaySamples, float amount, float feedback) {
        if (amount <= 0.001f) {
            // on laisse la queue se vider pour ne pas rejouer un vieil echo au prochain usage
            java.util.Arrays.fill(buf[0], 0);
            java.util.Arrays.fill(buf[1], 0);
            return;
        }
        int d = Math.max(1, Math.min(delaySamples, size - 1));
        for (int i = 0; i < n; i++) {
            int rp = pos - d;
            if (rp < 0) {
                rp += size;
            }
            float el = buf[0][rp], er = buf[1][rp];
            buf[0][pos] = l[i] + el * feedback;
            buf[1][pos] = r[i] + er * feedback;
            l[i] += el * amount;
            r[i] += er * amount;
            if (++pos >= size) {
                pos = 0;
            }
        }
    }
}
