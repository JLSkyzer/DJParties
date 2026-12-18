package fr.killian.djparties.dsp;

import fr.killian.djparties.dj.DeckState;

/**
 * Lit une piste avec vitesse variable (interpolation lineaire), boucle et saut, puis applique le traitement de la voie :
 * egaliseur, filtre, echo, flanger, reverberation, gain. Un seul fil l'utilise (celui du mixeur).
 */
public final class DeckVoice {
    private final double outRate;
    private final Eq3 eq;
    private final DjFilter filter;
    private final Echo echo;
    private final Reverb reverb;
    private final Flanger flanger;

    private PcmTrack track;
    private String loadedId = "";
    /** Position de lecture, en images (frames) de la piste. */
    private double pos;
    private int seenSerial = Integer.MIN_VALUE;
    private float smoothGain;
    /** Vitesse de lecture courante (images de piste par image de sortie), lissee pour eviter les claquements. */
    private double curRate;
    private boolean rateInit;
    private volatile float peak;
    private volatile boolean endedFlag;

    public DeckVoice(double outRate) {
        this.outRate = outRate;
        eq = new Eq3(outRate);
        filter = new DjFilter(outRate);
        echo = new Echo(outRate, 2.0);
        reverb = new Reverb(outRate);
        flanger = new Flanger(outRate);
    }

    private record Pending(String id, PcmTrack track) {}

    private volatile Pending pending;

    /** Confie une piste (ou null pour vider la voie) ; le fil du mixeur la prend au debut du bloc suivant. */
    public void queueTrack(String id, PcmTrack t) {
        pending = new Pending(id, t);
    }

    /** Pour les tests et le premier chargement : applique tout de suite. */
    public void setTrack(String id, PcmTrack t) {
        loadedId = id;
        track = t;
        pos = 0;
        seenSerial = Integer.MIN_VALUE;
    }

    public String loadedId() {
        return loadedId;
    }

    public boolean hasAudio() {
        return track != null;
    }

    /** Dernier pic de sortie (0..1) : pour les vu-metres. */
    public float peak() {
        return peak;
    }

    /** Vrai (une seule fois) quand la piste est arrivee au bout. */
    public boolean pollEnded() {
        boolean e = endedFlag;
        endedFlag = false;
        return e;
    }

    public long positionMs() {
        return track == null ? 0 : (long) (pos * 1000.0 / track.sampleRate);
    }

    /** Position courante en images, utile aux tests. */
    public double positionFrames() {
        return pos;
    }

    /**
     * Produit {@code n} images dans l, r (ecrases). {@code playing} est la decision du mixeur : une piste en pause rend du silence mais
     * ses effets finissent leur queue.
     */
    public void render(DeckState s, boolean playing, float[] l, float[] r, int n, float bpmForDelay) {
        java.util.Arrays.fill(l, 0, n, 0f);
        java.util.Arrays.fill(r, 0, n, 0f);
        Pending p = pending;
        if (p != null) {
            pending = null;
            setTrack(p.id(), p.track());
        }
        if (track != null) {
            if (s.seekSerial != seenSerial) {
                seenSerial = s.seekSerial;
                pos = Math.max(0, Math.min(track.frames - 1, s.positionMs * track.sampleRate / 1000.0));
            }
            readInto(s, playing, l, r, n);
        }
        eq.set(s.low, s.mid, s.high);
        eq.process(l, r, n);
        filter.set(s.filter);
        filter.process(l, r, n);
        float beat = bpmForDelay > 40 ? (float) (60.0 / bpmForDelay) : 0.5f;
        echo.process(l, r, n, (int) (outRate * beat * 0.75), s.echo, 0.45f);
        flanger.process(l, r, n, s.flanger);
        reverb.process(l, r, n, s.reverb);
        float target = s.gain;
        float step = (target - smoothGain) / Math.max(1, n);
        float pk = 0;
        for (int i = 0; i < n; i++) {
            smoothGain += step;
            l[i] *= smoothGain;
            r[i] *= smoothGain;
            pk = Math.max(pk, Math.max(Math.abs(l[i]), Math.abs(r[i])));
        }
        smoothGain = target;
        peak = pk;
    }

    private void readInto(DeckState s, boolean playing, float[] l, float[] r, int n) {
        double base = (double) track.sampleRate / outRate;
        boolean active = playing || s.scratch;
        double target = s.scratch ? base * s.scratchRate : playing ? base * s.tempo : 0;
        if (!rateInit) {
            curRate = target;
            rateInit = true;
        }
        if (!active && Math.abs(curRate) < base * 0.005) {
            curRate = 0;
            return;
        }
        // Constante de temps : 12 ms pour suivre la main ou un changement de tempo, 70 ms pour le frein du vinyle a l'arret.
        double k = 1 - Math.exp(-1.0 / ((active ? 0.012 : 0.07) * outRate));
        short[] d = track.data;
        double loopStart = s.loopStartMs * track.sampleRate / 1000.0;
        double loopEnd = s.loopEndMs * track.sampleRate / 1000.0;
        boolean looping = s.loop && loopEnd - loopStart > 64 && !s.scratch;
        double last = track.frames - 2;
        for (int i = 0; i < n; i++) {
            curRate += (target - curRate) * k;
            if (looping && pos >= loopEnd) {
                pos = loopStart + (pos - loopEnd);
            }
            if (pos >= last) {
                endedFlag = true;
                pos = last;
                curRate = 0;
                return;
            }
            if (pos < 0) {
                pos = 0;
                curRate = Math.max(0, curRate);
            }
            int i0 = (int) pos;
            float f = (float) (pos - i0);
            int kk = i0 * 2;
            l[i] = (d[kk] * (1 - f) + d[kk + 2] * f) / 32768f;
            r[i] = (d[kk + 1] * (1 - f) + d[kk + 3] * f) / 32768f;
            pos += curRate;
        }
    }

    /** Pour les tests : place la lecture. */
    public void seekFrames(double frames) {
        pos = frames;
    }
}
