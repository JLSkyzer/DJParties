package fr.killian.djparties.dsp;

/** Une piste decodee : echantillons 16 bits stereo entrelaces (G, D, G, D...) a {@code sampleRate} Hz. */
public final class PcmTrack {
    public final short[] data;
    public final int frames;
    public final int sampleRate;

    public PcmTrack(short[] data, int sampleRate) {
        this.data = data;
        this.frames = data.length / 2;
        this.sampleRate = sampleRate;
    }

    public long durationMs() {
        return frames * 1000L / sampleRate;
    }
}
