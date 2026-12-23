package fr.killian.djparties.dsp;

/** Effets rythmiques a modulation, synchronises sur la phase musicale. */
final class BeatFx {
    private final float[] historyL, historyR;
    private final double rate;
    private long frame;
    private long random = 0x1234abcdL;
    private float oldNoise;
    BeatFx(double rate) {
        this.rate = rate;
        historyL = new float[(int) (rate * 2)];
        historyR = new float[historyL.length];
    }
    void reset() {
        frame = 0; java.util.Arrays.fill(historyL, 0); java.util.Arrays.fill(historyR, 0);
    }
    void process(float[] l, float[] r, int n, int mode, float amount, double beatSeconds) {
        int delay = Math.max(1, Math.min(historyL.length - 1, (int) (beatSeconds * rate / 4)));
        for (int i = 0; i < n; i++, frame++) {
            int at = (int) (frame % historyL.length);
            float a = l[i], b = r[i];
            int old = (int) Math.floorMod(frame - delay, historyL.length);
            float dl = historyL[old], dr = historyR[old];
            historyL[at] = a; historyR[at] = b;
            if (mode == 0 || amount <= 0) continue;
            double phase = (frame / (beatSeconds * rate)) % 1;
            float wetL = a, wetR = b;
            switch (mode) {
                case 1 -> { // Gate / trans
                    float gate = phase < 0.5 ? 1f : 0f;
                    wetL = a * gate; wetR = b * gate;
                }
                case 2 -> { // Beat repeat delay
                    wetL = dl; wetR = dr;
                    historyL[at] = a * 0.5f + dl * 0.5f;
                    historyR[at] = b * 0.5f + dr * 0.5f;
                }
                case 3 -> { // Noise sweep
                    random = random * 1664525L + 1013904223L;
                    float noise = ((random >>> 16) & 65535) / 32768f - 1f;
                    float hp = (noise - oldNoise) * 0.12f;
                    oldNoise = noise;
                    wetL = a + hp; wetR = b + hp;
                }
                case 4 -> { // Short modulated comb / phaser-like effect
                    int d = 2 + (int)(rate * 0.003 * (0.5 + 0.5 * Math.sin(2 * Math.PI * phase)));
                    int index = (int)Math.floorMod(frame - d, historyL.length);
                    wetL = (a - historyL[index]) * 0.65f;
                    wetR = (b - historyR[index]) * 0.65f;
                }
                default -> {}
            }
            l[i] = a * (1 - amount) + wetL * amount;
            r[i] = b * (1 - amount) + wetR * amount;
        }
    }
}
