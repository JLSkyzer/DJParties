package fr.killian.djparties.dsp;

/** Reverberation de Schroeder (4 peignes en parallele puis 2 passe-tout), stereo par decalage des retards. */
public final class Reverb {
    private static final int[] COMB = {1557, 1617, 1491, 1422};
    private static final int[] ALL = {556, 441};
    private static final int STEREO_SPREAD = 23;

    private final float[][][] comb = new float[2][4][];
    private final int[][] combPos = new int[2][4];
    private final float[][] combLp = new float[2][4];
    private final float[][][] all = new float[2][2][];
    private final int[][] allPos = new int[2][2];

    public Reverb(double sampleRate) {
        double k = sampleRate / 44100.0;
        for (int ch = 0; ch < 2; ch++) {
            for (int i = 0; i < 4; i++) {
                comb[ch][i] = new float[(int) ((COMB[i] + ch * STEREO_SPREAD) * k)];
            }
            for (int i = 0; i < 2; i++) {
                all[ch][i] = new float[(int) ((ALL[i] + ch * STEREO_SPREAD) * k)];
            }
        }
    }

    public void process(float[] l, float[] r, int n, float amount) {
        if (amount <= 0.001f) {
            for (int ch = 0; ch < 2; ch++) {
                for (float[] c : comb[ch]) {
                    java.util.Arrays.fill(c, 0);
                }
                for (float[] a : all[ch]) {
                    java.util.Arrays.fill(a, 0);
                }
            }
            return;
        }
        final float feedback = 0.84f, damp = 0.35f;
        for (int i = 0; i < n; i++) {
            float in = (l[i] + r[i]) * 0.5f * 0.25f;
            float[] wet = new float[2];
            for (int ch = 0; ch < 2; ch++) {
                float sum = 0;
                for (int c = 0; c < 4; c++) {
                    float[] b = comb[ch][c];
                    int p = combPos[ch][c];
                    float out = b[p];
                    combLp[ch][c] = out * (1 - damp) + combLp[ch][c] * damp;
                    b[p] = in + combLp[ch][c] * feedback;
                    combPos[ch][c] = ++p >= b.length ? 0 : p;
                    sum += out;
                }
                for (int a = 0; a < 2; a++) {
                    float[] b = all[ch][a];
                    int p = allPos[ch][a];
                    float bufOut = b[p];
                    float y = -sum + bufOut;
                    b[p] = sum + bufOut * 0.5f;
                    allPos[ch][a] = ++p >= b.length ? 0 : p;
                    sum = y;
                }
                wet[ch] = sum;
            }
            l[i] += wet[0] * amount * 1.6f;
            r[i] += wet[1] * amount * 1.6f;
        }
    }
}
