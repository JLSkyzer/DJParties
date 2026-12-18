package fr.killian.djparties.dsp;

/** Filtre biquad (formules du Audio EQ Cookbook de Robert Bristow-Johnson), forme directe I, un canal. */
public final class Biquad {
    private double b0 = 1, b1, b2, a1, a2;
    private double x1, x2, y1, y2;

    public void reset() {
        x1 = x2 = y1 = y2 = 0;
    }

    public void setPassthrough() {
        b0 = 1;
        b1 = b2 = a1 = a2 = 0;
    }

    public void lowPass(double sampleRate, double freq, double q) {
        double w0 = 2 * Math.PI * freq / sampleRate, cos = Math.cos(w0), alpha = Math.sin(w0) / (2 * q);
        set((1 - cos) / 2, 1 - cos, (1 - cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
    }

    public void highPass(double sampleRate, double freq, double q) {
        double w0 = 2 * Math.PI * freq / sampleRate, cos = Math.cos(w0), alpha = Math.sin(w0) / (2 * q);
        set((1 + cos) / 2, -(1 + cos), (1 + cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
    }

    public void lowShelf(double sampleRate, double freq, double gainDb) {
        double a = Math.pow(10, gainDb / 40), w0 = 2 * Math.PI * freq / sampleRate, cos = Math.cos(w0);
        double alpha = Math.sin(w0) / 2 * Math.sqrt(2), sq = 2 * Math.sqrt(a) * alpha;
        set(a * ((a + 1) - (a - 1) * cos + sq), 2 * a * ((a - 1) - (a + 1) * cos), a * ((a + 1) - (a - 1) * cos - sq),
                (a + 1) + (a - 1) * cos + sq, -2 * ((a - 1) + (a + 1) * cos), (a + 1) + (a - 1) * cos - sq);
    }

    public void highShelf(double sampleRate, double freq, double gainDb) {
        double a = Math.pow(10, gainDb / 40), w0 = 2 * Math.PI * freq / sampleRate, cos = Math.cos(w0);
        double alpha = Math.sin(w0) / 2 * Math.sqrt(2), sq = 2 * Math.sqrt(a) * alpha;
        set(a * ((a + 1) + (a - 1) * cos + sq), -2 * a * ((a - 1) + (a + 1) * cos), a * ((a + 1) + (a - 1) * cos - sq),
                (a + 1) - (a - 1) * cos + sq, 2 * ((a - 1) - (a + 1) * cos), (a + 1) - (a - 1) * cos - sq);
    }

    public void peaking(double sampleRate, double freq, double q, double gainDb) {
        double a = Math.pow(10, gainDb / 40), w0 = 2 * Math.PI * freq / sampleRate, cos = Math.cos(w0), alpha = Math.sin(w0) / (2 * q);
        set(1 + alpha * a, -2 * cos, 1 - alpha * a, 1 + alpha / a, -2 * cos, 1 - alpha / a);
    }

    private void set(double nb0, double nb1, double nb2, double a0, double na1, double na2) {
        b0 = nb0 / a0;
        b1 = nb1 / a0;
        b2 = nb2 / a0;
        a1 = na1 / a0;
        a2 = na2 / a0;
    }

    public float process(float x) {
        double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
        x2 = x1;
        x1 = x;
        y2 = y1;
        y1 = y;
        return (float) y;
    }
}
