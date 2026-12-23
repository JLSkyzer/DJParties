package fr.killian.djparties.regie;

import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;

/**
 * Le tempo de la musique, lu sur la platine : la piste qu'on entend le plus (crossfader et volume de la voie), son BPM et sa position.
 * Le numero de temps est compte depuis le debut de la piste : la grille n'est pas recalee sur le premier temps reel (limite connue).
 */
public final class BeatClock {
    public record Reading(double bpm, long positionMs, int deck, double sourceBpm, long beatOffsetMs, String track, java.util.UUID usb) {}

    /** La piste dominante qui joue, ou null si rien ne joue ou si le tempo est inconnu. */
    public static Reading read(MixState mix) {
        Reading best = null;
        double bestWeight = 0.05;
        for (int i = 0; i < 2; i++) {
            DeckState d = mix.deck(i);
            if (!d.playing || !d.hasTrack() || d.bpm < 40) {
                continue;
            }
            double weight = mix.crossGain(i) * d.gain;
            if (weight > bestWeight) {
                bestWeight = weight;
                best = new Reading(d.bpm * d.tempo, d.positionMs, i, d.bpm, d.beatOffsetMs, d.trackId, mix.usbId);
            }
        }
        return best;
    }

    /** Numero du temps (0, 1, 2...) a cette position. */
    public static long beatIndex(long positionMs, double bpm) {
        return (long) Math.floor(positionMs / 60000.0 * bpm);
    }

    private BeatClock() {}
}
