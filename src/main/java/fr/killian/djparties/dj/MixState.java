package fr.killian.djparties.dj;

import java.util.UUID;

/** Etat complet d'une platine : deux pistes, table de mixage et portee du son. */
public final class MixState {
    public static final int RADIUS_MIN = 4;
    public static final int RADIUS_MAX = 64;
    public static final int RADIUS_DEFAULT = 24;

    public final DeckState a = new DeckState();
    public final DeckState b = new DeckState();
    /** Cle USB d'ou viennent les pistes. */
    public UUID usbId;
    public boolean autoPlay;
    public boolean autoPro;
    public String autoStatus="";
    public int queuedTracks;
    public String nextTitle="";
    public java.util.List<SpeakerSpec> speakers = java.util.List.of();
    /** -1 = piste A seule, +1 = piste B seule. */
    public float crossfader = -1f;
    public float master = 0.9f;
    /** Distance (en blocs) a laquelle le son s'eteint, choisie par le DJ. */
    public int radius = RADIUS_DEFAULT;

    public DeckState deck(int i) {
        return i == 0 ? a : b;
    }

    public MixState copy() {
        MixState c = new MixState();
        c.copyFrom(this);
        return c;
    }

    public void copyFrom(MixState o) {
        a.copyFrom(o.a);
        b.copyFrom(o.b);
        usbId = o.usbId;
        autoPlay = o.autoPlay;
        autoPro=o.autoPro;autoStatus=o.autoStatus;
        queuedTracks=o.queuedTracks;nextTitle=o.nextTitle;
        speakers = java.util.List.copyOf(o.speakers);
        crossfader = o.crossfader;
        master = o.master;
        radius = o.radius;
    }

    public void clamp() {
        crossfader = Float.isNaN(crossfader) ? 0 : Math.max(-1f, Math.min(1f, crossfader));
        master = Float.isNaN(master) ? 0.9f : Math.max(0f, Math.min(1f, master));
        radius = Math.max(RADIUS_MIN, Math.min(RADIUS_MAX, radius));
    }

    /** Gain de la piste A (i = 0) ou B (i = 1) selon le crossfader : courbe a puissance constante. */
    public float crossGain(int i) {
        double x = (crossfader + 1) * Math.PI / 4;
        return (float) (i == 0 ? Math.cos(x) : Math.sin(x));
    }

    public boolean anyPlaying() {
        return a.playing || b.playing;
    }
}
