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
public record TrackInfo(String id, String title, long durationMs, double bpm, long sizeBytes, long beatOffsetMs, String artist, String genre, String musicalKey, double rmsDb) {
    public TrackInfo(String id,String title,long durationMs,double bpm,long sizeBytes,long beatOffsetMs){
        this(id,title,durationMs,bpm,sizeBytes,beatOffsetMs,"","","",0);
    }
    public TrackInfo {
        artist=artist==null?"":artist;genre=genre==null?"":genre;musicalKey=musicalKey==null?"":musicalKey;
    }
    public TrackInfo(String id, String title, long durationMs, double bpm, long sizeBytes) {
        this(id, title, durationMs, bpm, sizeBytes, 0);
    }
    public TrackInfo withGrid(double tempo, long offset) {
        return new TrackInfo(id,title,durationMs,tempo,sizeBytes,offset,artist,genre,musicalKey,rmsDb);
    }
    public TrackInfo withMetadata(String a,String g){return new TrackInfo(id,title,durationMs,bpm,sizeBytes,beatOffsetMs,a,g,musicalKey,rmsDb);}
    public TrackInfo withTitle(String newTitle) {
        return new TrackInfo(id,newTitle,durationMs,bpm,sizeBytes,beatOffsetMs,artist,genre,musicalKey,rmsDb);
    }
}
