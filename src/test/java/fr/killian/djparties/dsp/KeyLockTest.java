package fr.killian.djparties.dsp;
import fr.killian.djparties.dj.MixState;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class KeyLockTest {
    @Test void frequencyStaysNearSourceAndTransportSpeedsUp() {
        int rate = MixerCore.RATE;
        short[] pcm = new short[rate * 6 * 2];
        for (int i = 0; i < pcm.length / 2; i++) {
            pcm[i*2] = pcm[i*2+1] = (short)(16000 * Math.sin(2 * Math.PI * 440 * i / rate));
        }
        MixerCore mixer = new MixerCore();
        MixState s = new MixState(); s.a.trackId = "test"; s.a.playing = true; s.a.tempo = 1.15f; s.a.keyLock = true;
        mixer.voice(0).setTrack("test", new PcmTrack(pcm, rate)); mixer.setState(s);
        float[] out = new float[rate * 2];
        mixer.render(out, rate, 1);
        int crossings = 0;
        for (int i = rate/4 + 1; i < rate; i++) if (out[2*i-2] <= 0 && out[2*i] > 0) crossings++;
        assertEquals(440, crossings / 0.75, 12);
        assertEquals(rate * 1.15, mixer.voice(0).positionFrames(), 3);
    }
}
