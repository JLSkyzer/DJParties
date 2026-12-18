package fr.killian.djparties.dsp;

/** Filtre de DJ a un seul bouton : a gauche passe-bas qui se ferme, a droite passe-haut qui se ferme, au centre rien. */
public final class DjFilter {
    private final Biquad[] filters = {new Biquad(), new Biquad()};
    private final double sampleRate;
    private float last = Float.NaN;
    private boolean active;

    public DjFilter(double sampleRate) {
        this.sampleRate = sampleRate;
    }

    /** Frequence de coupure pour un reglage non nul : balayage exponentiel de 18 kHz a 120 Hz (bas) ou de 40 Hz a 5 kHz (haut). */
    public static double cutoff(float v) {
        double t = Math.min(1, Math.abs(v));
        return v < 0 ? 18000 * Math.pow(120.0 / 18000, t) : 40 * Math.pow(5000.0 / 40, t);
    }

    public void set(float v) {
        if (v == last) {
            return;
        }
        last = v;
        active = Math.abs(v) > 0.02f;
        if (!active) {
            return;
        }
        for (Biquad f : filters) {
            if (v < 0) {
                f.lowPass(sampleRate, cutoff(v), 1.1);
            } else {
                f.highPass(sampleRate, cutoff(v), 1.1);
            }
        }
    }

    public void process(float[] l, float[] r, int n) {
        if (!active) {
            return;
        }
        for (int i = 0; i < n; i++) {
            l[i] = filters[0].process(l[i]);
            r[i] = filters[1].process(r[i]);
        }
    }
}
