package fr.killian.djparties.dsp;

import fr.killian.djparties.dj.MixState;

/** Table de mixage : deux voies, crossfader a puissance constante, gain general, limiteur doux. Un seul fil l'appelle. */
public final class MixerCore {
    public static final int RATE = 44100;
    private final DeckVoice[] voices = {new DeckVoice(RATE), new DeckVoice(RATE)};
    private final float[][] tmpL = new float[2][0];
    private final float[][] tmpR = new float[2][0];
    private volatile MixState state = new MixState();
    private float smoothMaster;
    private float faderA, faderB;
    private float cueAmount;
    private volatile boolean cueA, cueB;
    private volatile float headphoneMix = 1f, headphoneLevel = 0.8f;
    private volatile float masterPeak;
    private volatile float spatialPan, spatialBass, roomWet, occlusion;
    private final float[] roomL=new float[2425],roomR=new float[2789];
    private int roomIndex;
    private float bassL, bassR;

    public DeckVoice voice(int i) {
        return voices[i];
    }

    public void setState(MixState s) {
        state = s;
    }

    public MixState state() {
        return state;
    }

    /**
     * Pre-ecoute (casque) : tant qu'une voie est « au casque », la sortie de CE mixeur devient le son de cette voie (apres egaliseur et effets,
     * sans crossfader ni attenuation de distance), et revient au melange general des qu'on la relache. Local : rien n'est envoye aux autres.
     */
    public void setCue(int deck, boolean on) {
        if (deck == 0) {
            cueA = on;
        } else {
            cueB = on;
        }
    }

    public void setHeadphones(float mix, float level) {
        headphoneMix = Math.max(0, Math.min(1, mix));
        headphoneLevel = Math.max(0, Math.min(1, level));
    }
    public void setSpatial(float pan,float bass){spatialPan=pan;spatialBass=bass;}
    public void setRoom(float wet,float blocked){roomWet=Math.max(0,Math.min(0.35f,wet));occlusion=Math.max(0,Math.min(1,blocked));}
    public float masterPeak() { return masterPeak; }

    public boolean cue(int deck) {
        return deck == 0 ? cueA : cueB;
    }

    public void render(float[] out, int frames, float listenerGain) {
        render(out, frames, listenerGain, listenerGain);
    }

    /**
     * Remplit out (stereo entrelace, valeurs -1..1) avec {@code frames} images ; {@code listenerGain} = attenuation de distance,
     * {@code headphoneGain} = volume du casque (sans distance).
     */
    public void render(float[] out, int frames, float listenerGain, float headphoneGain) {
        MixState s = state;
        for (int i = 0; i < 2; i++) {
            if (tmpL[i].length < frames) {
                tmpL[i] = new float[frames];
                tmpR[i] = new float[frames];
            }
        }
        for (int i = 0; i < 2; i++) {
            var deck = s.deck(i);
            voices[i].render(deck, deck.hasTrack() && (deck.playing || deck.scratch), tmpL[i], tmpR[i], frames, (float) (deck.bpm * deck.tempo));
        }
        float ga = s.crossGain(0), gb = s.crossGain(1);
        float stepA = (s.a.gain - faderA) / Math.max(1, frames), stepB = (s.b.gain - faderB) / Math.max(1, frames);
        float target = s.master * listenerGain;
        float step = (target - smoothMaster) / Math.max(1, frames);
        boolean ca = cueA, cb = cueB;
        float cueTarget = ca || cb ? 1f : 0f;
        float cueStep = (cueTarget - cueAmount) / Math.max(1, frames);
        float hp = headphoneLevel * headphoneGain;
        float peak = 0;
        for (int n = 0; n < frames; n++) {
            smoothMaster += step;
            cueAmount += cueStep;
            faderA += stepA; faderB += stepB;
            float l = (tmpL[0][n] * ga * faderA + tmpL[1][n] * gb * faderB) * smoothMaster;
            float r = (tmpR[0][n] * ga * faderA + tmpR[1][n] * gb * faderB) * smoothMaster;
            bassL += 0.017f * (l - bassL); bassR += 0.017f * (r - bassR);
            float dull=Math.max(spatialBass,occlusion*0.8f);
            l=l*(1-dull)+bassL*dull;r=r*(1-dull)+bassR*dull;
            int riL=roomIndex%roomL.length,riR=roomIndex%roomR.length;
            float echoL=roomL[riL],echoR=roomR[riR];
            roomL[riL]=l+echoL*0.3f;roomR[riR]=r+echoR*0.3f;
            roomIndex=(roomIndex+1)&0x7fffffff;
            l+=echoL*roomWet;r+=echoR*roomWet;
            l *= 1 - Math.max(0, spatialPan) * 0.65f;
            r *= 1 - Math.max(0, -spatialPan) * 0.65f;
            peak = Math.max(peak, Math.max(Math.abs(l), Math.abs(r)));
            if (cueAmount > 0f) {
                float cl = ((ca ? tmpL[0][n] : 0f) + (cb ? tmpL[1][n] : 0f)) * hp;
                float cr = ((ca ? tmpR[0][n] : 0f) + (cb ? tmpR[1][n] : 0f)) * hp;
                float blend = cueAmount * headphoneMix;
                l = l * (1 - blend) + cl * blend;
                r = r * (1 - blend) + cr * blend;
            }
            out[2 * n] = softClip(l);
            out[2 * n + 1] = softClip(r);
        }
        smoothMaster = target;
        faderA = s.a.gain; faderB = s.b.gain;
        cueAmount = cueTarget;
        masterPeak = peak;
    }

    /** Limiteur doux : lineaire jusqu'a 0,8 puis arrondi vers 1, sans jamais depasser. */
    static float softClip(float x) {
        float a = Math.abs(x);
        if (a <= 0.8f) {
            return x;
        }
        float y = 0.8f + 0.2f * (float) Math.tanh((a - 0.8f) / 0.2f);
        return x < 0 ? -y : y;
    }
}
