package fr.killian.djparties.storage;

/** Refus d'une operation sur une bibliotheque. Le motif est montre au joueur (cle de traduction). */
public final class LibraryException extends Exception {
    public enum Reason {
        BAD_ID("djparties.error.bad_id"),
        UNKNOWN_TRACK("djparties.error.unknown_track"),
        LIBRARY_FULL("djparties.error.library_full"),
        TOO_LONG("djparties.error.too_long"),
        TOO_BIG("djparties.error.too_big"),
        BAD_TITLE("djparties.error.bad_title"),
        BAD_SLOT("djparties.error.bad_slot"),
        IO("djparties.error.io");

        public final String translationKey;

        Reason(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    public final Reason reason;

    public LibraryException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public LibraryException(Reason reason, Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
    }
}
