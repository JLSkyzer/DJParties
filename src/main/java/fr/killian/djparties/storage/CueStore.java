package fr.killian.djparties.storage;

import com.google.gson.Gson;
import fr.killian.djparties.storage.LibraryException.Reason;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.UUID;

/**
 * Les 4 balises (cue points) d'un joueur sur une piste : {@code <racine>/<uuidJoueur>/<idPiste>.json}.
 * Enregistrement immediat a chaque changement. Valeur -1 = balise non posee.
 */
public final class CueStore {
    public static final long UNSET = -1L;
    private static final Gson GSON = new Gson();

    private final Path root;

    public CueStore(Path root) {
        this.root = root;
    }

    public synchronized long[] get(UUID player, String trackId) throws LibraryException {
        Path file = file(player, trackId);
        long[] cues = new long[Limits.CUE_SLOTS];
        Arrays.fill(cues, UNSET);
        if (Files.isRegularFile(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                long[] read = GSON.fromJson(r, long[].class);
                if (read != null) {
                    System.arraycopy(read, 0, cues, 0, Math.min(read.length, cues.length));
                }
            } catch (IOException | RuntimeException e) {
                throw new LibraryException(Reason.IO, e);
            }
        }
        return cues;
    }

    /** Pose (positionMs >= 0) ou efface (UNSET) la balise {@code slot} ; renvoie les 4 balises a jour. */
    public synchronized long[] set(UUID player, String trackId, int slot, long positionMs) throws LibraryException {
        if (slot < 0 || slot >= Limits.CUE_SLOTS || positionMs < UNSET) {
            throw new LibraryException(Reason.BAD_SLOT);
        }
        long[] cues = get(player, trackId);
        cues[slot] = positionMs;
        Path file = file(player, trackId);
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(cues, w);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new LibraryException(Reason.IO, e);
        }
        return cues;
    }

    private Path file(UUID player, String trackId) throws LibraryException {
        return root.resolve(player.toString()).resolve(Ids.requireId(trackId) + ".json");
    }
}
