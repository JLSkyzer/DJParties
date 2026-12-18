package fr.killian.djparties.download;

import fr.killian.djparties.storage.LibraryException;

/** Echec d'un telechargement. {@code translationKey} est montre au joueur, {@code detail} va dans les journaux. */
public final class DownloadException extends Exception {
    public static final String BAD_URL = "djparties.error.bad_url";
    public static final String UNSUPPORTED_SITE = "djparties.error.unsupported_site";
    public static final String TOOL_MISSING = "djparties.error.tool_missing";
    public static final String TOO_LONG = "djparties.error.too_long";
    public static final String NO_DURATION = "djparties.error.no_duration";
    public static final String FAILED = "djparties.error.download_failed";
    public static final String TIMEOUT = "djparties.error.timeout";
    public static final String BUSY = "djparties.error.busy";

    public final String translationKey;

    public DownloadException(String translationKey, String detail) {
        super(detail);
        this.translationKey = translationKey;
    }

    public DownloadException(String translationKey, String detail, Throwable cause) {
        super(detail, cause);
        this.translationKey = translationKey;
    }

    public static DownloadException of(LibraryException e) {
        return new DownloadException(e.reason.translationKey, e.reason.name(), e);
    }
}
