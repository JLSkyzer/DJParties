package fr.killian.djparties.storage;

import java.util.regex.Pattern;

/** Les identifiants servent de noms de fichiers : on n'accepte que des UUID, ce qui ferme tout acces hors du dossier. */
final class Ids {
    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    static String requireId(String id) throws LibraryException {
        if (id == null || !UUID_TEXT.matcher(id).matches()) {
            throw new LibraryException(LibraryException.Reason.BAD_ID);
        }
        return id;
    }

    private Ids() {}
}
