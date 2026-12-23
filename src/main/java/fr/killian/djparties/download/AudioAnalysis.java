package fr.killian.djparties.download;

/**
 * Analyse d'un son mono (PCM 16 bits) : pics de la forme d'onde et tempo.
 * Le tempo est une estimation (autocorrelation de l'enveloppe d'energie), pas une mesure exacte :
 * l'interface devra permettre de le corriger.
 */
public final class AudioAnalysis {
    public static final int SAMPLE_RATE = 11025;
    /** Un pic de forme d'onde par tranche de 100 ms. */
    public static final int WAVE_BIN_MS = 100;

    private static final int HOP = 128;
    private static final double MIN_BPM = 60;
    private static final double MAX_BPM = 200;

    /** Un octet par tranche de 100 ms : le pic de la tranche, ramene a 0..255 par rapport au plus fort pic du son. */
    public static byte[] wavePeaks(short[] pcm) {
        // 11025 Hz x 100 ms = 1102,5 echantillons : on calcule la tranche en entiers exacts pour ne pas deriver.
        int bins = (int) (((long) pcm.length * 1000 + (long) SAMPLE_RATE * WAVE_BIN_MS - 1) / ((long) SAMPLE_RATE * WAVE_BIN_MS));
        int[] peaks = new int[bins];
        int max = 1;
        for (int i = 0; i < pcm.length; i++) {
            int v = Math.abs((int) pcm[i]);
            int b = (int) ((long) i * 1000 / ((long) SAMPLE_RATE * WAVE_BIN_MS));
            if (v > peaks[b]) {
                peaks[b] = v;
            }
            if (v > max) {
                max = v;
            }
        }
        byte[] out = new byte[bins];
        for (int b = 0; b < bins; b++) {
            out[b] = (byte) Math.round(peaks[b] * 255.0 / max);
        }
        return out;
    }

    /** Tempo estime en battements par minute (une decimale), ou 0 si le son est trop court ou sans pulsation nette. */
    public static double estimateBpm(short[] pcm) {
        int frames = pcm.length / HOP;
        double frameRate = (double) SAMPLE_RATE / HOP;
        int minLag = (int) Math.floor(frameRate * 60 / MAX_BPM);
        int maxLag = (int) Math.ceil(frameRate * 60 / MIN_BPM);
        if (frames < maxLag * 4) {
            return 0;
        }
        // Enveloppe d'energie, puis son augmentation positive : les attaques (kick, snare) ressortent.
        double[] energy = new double[frames];
        for (int f = 0; f < frames; f++) {
            double sum = 0;
            for (int i = f * HOP; i < (f + 1) * HOP; i++) {
                sum += (double) pcm[i] * pcm[i];
            }
            energy[f] = Math.sqrt(sum / HOP);
        }
        double[] onset = new double[frames];
        for (int f = 1; f < frames; f++) {
            onset[f] = Math.max(0, energy[f] - energy[f - 1]);
        }
        double mean = 0;
        for (double v : onset) {
            mean += v;
        }
        mean /= frames;
        for (int f = 0; f < frames; f++) {
            onset[f] -= mean;
        }

        double[] ac = new double[maxLag + 2];
        for (int lag = minLag - 1; lag <= maxLag + 1; lag++) {
            double s = 0;
            for (int f = lag; f < frames; f++) {
                s += onset[f] * onset[f - lag];
            }
            ac[lag] = s / (frames - lag);
        }
        double ac0 = 0;
        for (double v : onset) {
            ac0 += v * v;
        }
        ac0 /= frames;
        if (ac0 <= 0) {
            return 0;
        }

        int bestLag = -1;
        double best = 0;
        for (int lag = minLag; lag <= maxLag; lag++) {
            double bpm = frameRate * 60 / lag;
            // Preference douce pour les tempos courants (autour de 125), pour departager un tempo de sa moitie ou de son double.
            double octaves = Math.log(bpm / 125.0) / Math.log(2);
            double weight = Math.exp(-0.5 * octaves * octaves / 0.36);
            // Les multiples du lag confirment la pulsation.
            double score = ac[lag] + 0.5 * (2 * lag <= maxLag + 1 ? ac[2 * lag] : 0);
            score *= weight;
            if (score > best) {
                best = score;
                bestLag = lag;
            }
        }
        if (bestLag < 0 || ac[bestLag] < 0.1 * ac0) {
            return 0;
        }
        // Interpolation parabolique autour du pic pour depasser la resolution d'une image.
        double a = ac[bestLag - 1];
        double b = ac[bestLag];
        double c = ac[bestLag + 1];
        double denom = a - 2 * b + c;
        double shift = denom == 0 ? 0 : 0.5 * (a - c) / denom;
        double lag = bestLag + Math.max(-1, Math.min(1, shift));
        return Math.round(frameRate * 60 / lag * 10) / 10.0;
    }

    /** Estimation de phase : replie les attaques sur la periode et retient la phase dominante. */
    public static long estimateBeatOffset(short[] pcm, double bpm) {
        double period = fr.killian.djparties.dj.BeatGrid.period(bpm);
        if (period == 0 || pcm.length < SAMPLE_RATE * 2) return 0;
        int bins = 64;
        double[] votes = new double[bins];
        double previous = 0;
        for (int from = 0; from + HOP < pcm.length; from += HOP) {
            double power = 0;
            for (int i = from; i < from + HOP; i++) power += (double) pcm[i] * pcm[i];
            double energy = Math.sqrt(power / HOP);
            double onset = Math.max(0, energy - previous);
            previous = energy;
            double ms = from * 1000.0 / SAMPLE_RATE;
            int bin = (int) (ms % period / period * bins);
            votes[bin] += onset;
        }
        int best = 0;
        double max = -1;
        for (int i = 0; i < bins; i++) {
            double v = votes[i] + 0.6 * (votes[(i + 1) % bins] + votes[(i + bins - 1) % bins]);
            if (v > max) { best = i; max = v; }
        }
        return Math.round((best + 0.5) * period / bins);
    }

    private AudioAnalysis() {}
}
