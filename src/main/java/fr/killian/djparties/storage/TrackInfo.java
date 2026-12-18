package fr.killian.djparties.storage;

/**
 * Une piste d'une cle USB.
 *
 * @param id         identifiant (UUID texte) : nom des fichiers sur le disque, jamais le titre
 * @param title      titre affiche, modifiable
 * @param durationMs duree en millisecondes
 * @param bpm        tempo estime, 0 si inconnu
 * @param sizeBytes  taille du fichier audio
 */
public record TrackInfo(String id, String title, long durationMs, double bpm, long sizeBytes) {
    public TrackInfo withTitle(String newTitle) {
        return new TrackInfo(id, newTitle, durationMs, bpm, sizeBytes);
    }
}
