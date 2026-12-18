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

    public DeckVoice voice(int i) {
        return voices[i];
    }

    public void setState(MixState s) {
        state = s;
    }

    public MixState state() {
        return state;
    }

    /** Remplit out (stereo entrelace, valeurs -1..1) avec {@code frames} images ; {@code listenerGain} = attenuation de distance. */
    public void render(float[] out, int frames, float listenerGain) {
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
        float target = s.master * listenerGain;
        float step = (target - smoothMaster) / Math.max(1, frames);
        for (int n = 0; n < frames; n++) {
            smoothMaster += step;
            float l = (tmpL[0][n] * ga + tmpL[1][n] * gb) * smoothMaster;
            float r = (tmpR[0][n] * ga + tmpR[1][n] * gb) * smoothMaster;
            out[2 * n] = softClip(l);
            out[2 * n + 1] = softClip(r);
        }
        smoothMaster = target;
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
