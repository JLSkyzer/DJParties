package fr.killian.djparties.storage;

/**
 * Limites de la bibliotheque. Les deux premieres viennent du fichier de configuration (config/djparties-common.toml, voir
 * {@link fr.killian.djparties.DJConfig}) ; sans configuration chargee (tests) ce sont les valeurs par defaut.
 */
public final class Limits {
    public static final int DEFAULT_MAX_TRACKS = 30;
    public static final int DEFAULT_MAX_MINUTES = 5;
    /** Un son decode occupe ~10 Mo par minute en memoire chez chaque auditeur : on borne la configuration. */
    public static final int ABSOLUTE_MAX_TRACKS = 1000;
    public static final int ABSOLUTE_MAX_MINUTES = 10;
    public static final int MAX_TITLE_LENGTH = 48;
    public static final int CUE_SLOTS = 4;

    private static volatile int maxTracks = DEFAULT_MAX_TRACKS;
    private static volatile int maxMinutes = DEFAULT_MAX_MINUTES;

    /** Nombre maximal de sons par cle. */
    public static int maxTracksPerUsb() {
        return maxTracks;
    }

    /** Duree maximale d'un son, en millisecondes. */
    public static long maxDurationMs() {
        return maxMinutes * 60_000L;
    }

    /** Taille maximale d'un fichier .ogg : 16 Mo, ou davantage si la duree permise est longue (~48 Ko par seconde). */
    public static long maxFileBytes() {
        return Math.max(16L * 1024 * 1024, maxDurationMs() / 1000 * 48 * 1024);
    }

    public static void set(int tracks, int minutes) {
        maxTracks = Math.max(1, Math.min(ABSOLUTE_MAX_TRACKS, tracks));
        maxMinutes = Math.max(1, Math.min(ABSOLUTE_MAX_MINUTES, minutes));
    }

    public static void reset() {
        set(DEFAULT_MAX_TRACKS, DEFAULT_MAX_MINUTES);
    }

    private Limits() {}
}
