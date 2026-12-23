package fr.killian.djparties.dj;

/** Calculs sur la grille musicale, en millisecondes source (independant du pitch). */
public final class BeatGrid {
    public static double period(double bpm) {
        return Double.isFinite(bpm) && bpm >= 40 && bpm <= 400 ? 60000.0 / bpm : 0;
    }
    public static long nearest(long ms, double bpm, long offset) {
        double p = period(bpm);
        return p == 0 ? Math.max(0, ms) : Math.max(0, Math.round(offset + Math.rint((ms - offset) / p) * p));
    }
    public static long index(long ms, double bpm, long offset) {
        double p = period(bpm);
        return p == 0 ? 0 : (long) Math.floor((ms - offset) / p);
    }
    public static long matchPhase(long ms, double bpm, long offset, long refMs, double refBpm, long refOffset) {
        double p = period(bpm), ref = period(refBpm);
        if (p == 0 || ref == 0) return ms;
        double phase = (refMs - refOffset) / ref;
        phase -= Math.floor(phase);
        double beat = (ms - offset) / p;
        double aligned=offset+(Math.rint(beat-phase)+phase)*p;
        if(aligned<0)aligned+=Math.ceil(-aligned/p)*p;
        return Math.max(0,Math.round(aligned));
    }
    private BeatGrid() {}
}
