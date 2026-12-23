package fr.killian.djparties.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import fr.killian.djparties.storage.LibraryException.Reason;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Contenu d'une cle USB, cote serveur : un dossier {@code <racine>/<usbId>/} avec {@code index.json}
 * (l'ordre des pistes) et, par piste, {@code <id>.ogg} et {@code <id>.wave} (pics de la forme d'onde).
 * Toutes les methodes sont synchronisees : un telechargement et un renommage peuvent arriver en meme temps.
 */
public final class UsbLibrary {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final java.lang.reflect.Type LIST_TYPE = new TypeToken<List<TrackInfo>>() {}.getType();

    private final Path dir;
    private List<TrackInfo> tracks;

    public UsbLibrary(Path dir) {
        this.dir = dir;
    }

    public Path audioPath(String trackId) throws LibraryException {
        return dir.resolve(Ids.requireId(trackId) + ".ogg");
    }

    public Path wavePath(String trackId) throws LibraryException {
        return dir.resolve(Ids.requireId(trackId) + ".wave");
    }

    /** Dossier ou un telechargement ecrit son fichier avant {@link #commit}. */
    public Path stagingPath(String trackId) throws LibraryException {
        return dir.resolve(Ids.requireId(trackId) + ".part");
    }

    public static String newTrackId() {
        return UUID.randomUUID().toString();
    }

    public synchronized List<TrackInfo> list() throws LibraryException {
        return List.copyOf(load());
    }

    public synchronized TrackInfo get(String trackId) throws LibraryException {
        Ids.requireId(trackId);
        return load().stream().filter(t -> t.id().equals(trackId)).findFirst()
                .orElseThrow(() -> new LibraryException(Reason.UNKNOWN_TRACK));
    }

    /**
     * Valide un telechargement termine : {@code stagingPath(id)} est renomme en {@code .ogg} et la piste ajoutee en fin de liste.
     * Les limites sont reverifiees ici, c'est le point de passage obligatoire quel que soit le fournisseur.
     */
    public synchronized TrackInfo commit(String trackId, String title, long durationMs, double bpm, byte[] wave)
            throws LibraryException {
        return commit(trackId, title, durationMs, bpm, wave, 0);
    }

    public synchronized TrackInfo commit(String trackId, String title, long durationMs, double bpm, byte[] wave, long beatOffsetMs)
            throws LibraryException {
        return commit(trackId,title,durationMs,bpm,wave,beatOffsetMs,null);
    }

    public synchronized TrackInfo commit(String trackId, String title, long durationMs, double bpm, byte[] wave, long beatOffsetMs,
            fr.killian.djparties.download.MusicAnalysis.Result analysis) throws LibraryException {
        Ids.requireId(trackId);
        List<TrackInfo> list = load();
        try {
            Path staged = stagingPath(trackId);
            if (!Files.isRegularFile(staged)) {
                throw new LibraryException(Reason.UNKNOWN_TRACK);
            }
            if (list.size() >= Limits.maxTracksPerUsb()) {
                throw new LibraryException(Reason.LIBRARY_FULL);
            }
            if (durationMs <= 0 || durationMs > Limits.maxDurationMs()) {
                throw new LibraryException(Reason.TOO_LONG);
            }
            long size = Files.size(staged);
            if (size > Limits.maxFileBytes() || list.stream().mapToLong(TrackInfo::sizeBytes).sum() + size > fr.killian.djparties.DJConfig.maxUsbMiB * 1048576L) {
                throw new LibraryException(Reason.TOO_BIG);
            }
            String clean = sanitizeTitle(title);
            Files.move(staged, audioPath(trackId), StandardCopyOption.REPLACE_EXISTING);
            if (wave != null) {
                Files.write(wavePath(trackId), wave);
            }
            String artist=clean.contains(" - ")?clean.substring(0,clean.indexOf(" - ")):"";
            TrackInfo info = analysis==null ? new TrackInfo(trackId, clean, durationMs, bpm, size, Math.max(0, Math.min(durationMs, beatOffsetMs))) :
                new TrackInfo(trackId,clean,durationMs,bpm,size,Math.max(0,Math.min(durationMs,beatOffsetMs)),artist,"",analysis.key(),analysis.rmsDb());
            if(analysis!=null)Files.write(dir.resolve(trackId+".bands"),analysis.bands());
            list.add(info);
            save(list);
            return info;
        } catch (IOException e) {
            throw new LibraryException(Reason.IO, e);
        } finally {
            // Un refus laisse le fichier d'attente : on le retire pour ne rien accumuler.
            try {
                Files.deleteIfExists(stagingPath(trackId));
            } catch (IOException ignored) {
                // sans importance : le prochain nettoyage le reprendra
            }
        }
    }

    public synchronized TrackInfo rename(String trackId, String title) throws LibraryException {
        String clean = sanitizeTitle(title);
        List<TrackInfo> list = load();
        int i = indexOf(list, trackId);
        TrackInfo renamed = list.get(i).withTitle(clean);
        list.set(i, renamed);
        save(list);
        return renamed;
    }

    public synchronized void setGrid(String trackId, double bpm, long offset) throws LibraryException {
        if (!Double.isFinite(bpm) || bpm < 40 || bpm > 400 || offset < 0) return;
        List<TrackInfo> list = load();
        int i = indexOf(list, trackId);
        TrackInfo track = list.get(i);
        list.set(i, track.withGrid(bpm, Math.min(track.durationMs(), offset)));
        save(list);
    }

    public synchronized void delete(String trackId) throws LibraryException {
        List<TrackInfo> list = load();
        int i = indexOf(list, trackId);
        list.remove(i);
        save(list);
        try {
            Files.deleteIfExists(audioPath(trackId));
            Files.deleteIfExists(wavePath(trackId));
            Files.deleteIfExists(dir.resolve(trackId+".bands"));
        } catch (IOException e) {
            throw new LibraryException(Reason.IO, e);
        }
    }

    /** Place la piste a la position donnee (0 = premiere) ; une position hors liste est ramenee dans la liste. */
    public synchronized void move(String trackId, int newIndex) throws LibraryException {
        List<TrackInfo> list = load();
        int from = indexOf(list, trackId);
        TrackInfo t = list.remove(from);
        list.add(Math.max(0, Math.min(newIndex, list.size())), t);
        save(list);
    }

    public synchronized byte[] readBands(String trackId) throws LibraryException {
        get(trackId);
        try {Path p=dir.resolve(trackId+".bands");return Files.isRegularFile(p)?Files.readAllBytes(p):new byte[0];}
        catch(IOException e){throw new LibraryException(Reason.IO,e);}
    }
    public synchronized void setMetadata(String id,String artist,String genre) throws LibraryException{
        List<TrackInfo> list=load();int i=indexOf(list,id);
        String a=artist.isBlank()?"":sanitizeTitle(artist),g=genre.isBlank()?"":sanitizeTitle(genre);
        list.set(i,list.get(i).withMetadata(a,g));save(list);
    }

    public synchronized byte[] readWave(String trackId) throws LibraryException {
        get(trackId);
        try {
            Path p = wavePath(trackId);
            return Files.isRegularFile(p) ? Files.readAllBytes(p) : new byte[0];
        } catch (IOException e) {
            throw new LibraryException(Reason.IO, e);
        }
    }

    /** Titre sans caracteres de controle ni espaces en trop, 48 caracteres au plus ; vide = refuse. */
    public static String sanitizeTitle(String title) throws LibraryException {
        if (title == null) {
            throw new LibraryException(Reason.BAD_TITLE);
        }
        String clean = title.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        if (clean.length() > Limits.MAX_TITLE_LENGTH) {
            clean = clean.substring(0, Limits.MAX_TITLE_LENGTH).trim();
        }
        if (clean.isEmpty()) {
            throw new LibraryException(Reason.BAD_TITLE);
        }
        return clean;
    }

    private static int indexOf(List<TrackInfo> list, String trackId) throws LibraryException {
        Ids.requireId(trackId);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(trackId)) {
                return i;
            }
        }
        throw new LibraryException(Reason.UNKNOWN_TRACK);
    }

    private List<TrackInfo> load() throws LibraryException {
        if (tracks != null) {
            return tracks;
        }
        Path index = dir.resolve("index.json");
        List<TrackInfo> loaded = new ArrayList<>();
        if (Files.isRegularFile(index)) {
            try (Reader r = Files.newBufferedReader(index, StandardCharsets.UTF_8)) {
                List<TrackInfo> read = GSON.fromJson(r, LIST_TYPE);
                if (read != null) {
                    loaded.addAll(read);
                }
            } catch (IOException | RuntimeException e) {
                throw new LibraryException(Reason.IO, e);
            }
        }
        tracks = loaded;
        return tracks;
    }

    /** Ecriture atomique : fichier temporaire puis renommage, pour ne jamais laisser un index a moitie ecrit. */
    private void save(List<TrackInfo> list) throws LibraryException {
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve("index.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(list, LIST_TYPE, w);
            }
            Files.move(tmp, dir.resolve("index.json"),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            tracks = list;
        } catch (IOException e) {
            tracks = null;
            throw new LibraryException(Reason.IO, e);
        }
    }

    /** Liste non modifiable, pour les tests. */
    List<TrackInfo> snapshot() throws LibraryException {
        return Collections.unmodifiableList(load());
    }
}
