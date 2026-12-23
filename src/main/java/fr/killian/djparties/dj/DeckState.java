package fr.killian.djparties.dj;

/**
 * Reglages et position d'une des deux pistes. Classe simple (aucune dependance Minecraft) pour etre testee seule.
 * Les valeurs sont toujours ramenees dans leurs bornes par {@link #clamp(long)} : le serveur ne croit pas le client.
 */
public final class DeckState {
    public static final float TEMPO_MIN = 0.84f;
    public static final float TEMPO_MAX = 1.16f;

    /** Identifiant de la piste chargee (UUID texte), vide si aucune. */
    public String trackId = "";
    public long durationMs;
    public double bpm;
    public long beatOffsetMs;
    public boolean quantize = true;
    public boolean keyLock;
    public int brakeMs=70;
    public int sampleSerial, samplePad;
    public float sampleLevel=0.7f;
    public int fxMode;
    public float fxAmount;
    public float fxBeats=0.25f, echoBeats=0.75f, echoFeedback=0.45f;
    public float trim = 1f;
    public boolean playing;
    /** Position de lecture en millisecondes de la piste. */
    public long positionMs;
    /** Numero de saut : change a chaque saut volontaire (balise, molette, chargement) pour que les auditeurs sautent aussi. */
    public int seekSerial;
    /** Vitesse de lecture : 1,0 = normale. Hauteur et tempo changent ensemble, comme sur un vrai vinyle. */
    public float tempo = 1f;
    public float gain = 0.8f;
    /** -1 = coupe, 0 = neutre, +1 = +6 dB. */
    public float low, mid, high;
    /** -1 = filtre passe-bas ferme, 0 = ouvert, +1 = passe-haut ferme. */
    public float filter;
    public boolean loop;
    public long loopStartMs, loopEndMs;
    /** 0..1 */
    public float echo, reverb, flanger;
    /** Main posee sur le plateau : le son suit la main ({@link #scratchRate}, negatif = a l'envers) meme a l'arret. */
    public boolean scratch;
    public float scratchRate;

    public DeckState copy() {
        DeckState c = new DeckState();
        c.copyFrom(this);
        return c;
    }

    public void copyFrom(DeckState o) {
        trackId = o.trackId;
        durationMs = o.durationMs;
        bpm = o.bpm;
        beatOffsetMs = o.beatOffsetMs;
        quantize = o.quantize;
        keyLock = o.keyLock;
        brakeMs=o.brakeMs;
        sampleSerial=o.sampleSerial;samplePad=o.samplePad;sampleLevel=o.sampleLevel;
        fxMode = o.fxMode;
        fxAmount = o.fxAmount;
        fxBeats=o.fxBeats;echoBeats=o.echoBeats;echoFeedback=o.echoFeedback;
        trim = o.trim;
        playing = o.playing;
        positionMs = o.positionMs;
        seekSerial = o.seekSerial;
        tempo = o.tempo;
        gain = o.gain;
        low = o.low;
        mid = o.mid;
        high = o.high;
        filter = o.filter;
        loop = o.loop;
        loopStartMs = o.loopStartMs;
        loopEndMs = o.loopEndMs;
        echo = o.echo;
        reverb = o.reverb;
        flanger = o.flanger;
        scratch = o.scratch;
        scratchRate = o.scratchRate;
    }

    public boolean hasTrack() {
        return !trackId.isEmpty();
    }

    /** Ramene tout dans des bornes saines. {@code maxDurationMs} = duree reelle de la piste connue du serveur. */
    public void clamp(long maxDurationMs) {
        durationMs = Math.max(0, Math.min(durationMs, maxDurationMs));
        if (!hasTrack()) {
            playing = false;
            positionMs = 0;
            loop = false;
        }
        positionMs = Math.max(0, Math.min(positionMs, durationMs));
        tempo = clampF(tempo, TEMPO_MIN, TEMPO_MAX, 1f);
        gain = clampF(gain, 0f, 1f, 0.8f);
        trim = clampF(trim, 0f, 2f, 1f);
        fxMode = Math.max(0, Math.min(4, fxMode));
        brakeMs=Math.max(20,Math.min(800,brakeMs));
        samplePad=Math.max(0,Math.min(7,samplePad));sampleLevel=clampF(sampleLevel,0,1,0.7f);
        fxAmount = clampF(fxAmount, 0f, 1f, 0f);
        fxBeats=clampF(fxBeats,0.125f,2,0.25f);echoBeats=clampF(echoBeats,0.125f,2,0.75f);echoFeedback=clampF(echoFeedback,0,0.85f,0.45f);
        beatOffsetMs = Math.max(0, Math.min(durationMs, beatOffsetMs));
        low = clampF(low, -1f, 1f, 0f);
        mid = clampF(mid, -1f, 1f, 0f);
        high = clampF(high, -1f, 1f, 0f);
        filter = clampF(filter, -1f, 1f, 0f);
        echo = clampF(echo, 0f, 1f, 0f);
        reverb = clampF(reverb, 0f, 1f, 0f);
        flanger = clampF(flanger, 0f, 1f, 0f);
        scratchRate = clampF(scratchRate, -6f, 6f, 0f);
        if (!Double.isFinite(bpm) || bpm < 0 || bpm > 400) {
            bpm = 0;
        }
        loopStartMs = Math.max(0, Math.min(loopStartMs, durationMs));
        loopEndMs = Math.max(0, Math.min(loopEndMs, durationMs));
        if (loopEndMs - loopStartMs < 50) {
            loop = false;
        }
    }

    private static float clampF(float v, float lo, float hi, float fallback) {
        return Float.isNaN(v) ? fallback : Math.max(lo, Math.min(hi, v));
    }
}
