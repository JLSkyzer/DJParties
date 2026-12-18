package fr.killian.djparties.storage;

/** Limites de la bibliotheque. Valeurs fixes pour l'instant ; elles passeront en configuration. */
public final class Limits {
    /** 5 minutes par piste (demande de Killian). */
    public static final long MAX_DURATION_MS = 5 * 60 * 1000L;
    public static final int MAX_TRACKS_PER_USB = 30;
    public static final long MAX_FILE_BYTES = 16L * 1024 * 1024;
    public static final int MAX_TITLE_LENGTH = 48;
    public static final int CUE_SLOTS = 4;

    private Limits() {}
}
