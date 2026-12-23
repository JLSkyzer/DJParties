package fr.killian.djparties.client;

import com.mojang.logging.LogUtils;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

/**
 * Pistes recues du serveur, gardees dans {@code <jeu>/djparties-cache/<idPiste>.ogg}.
 * Tout se passe sur le fil principal du client (paquets et ecrans).
 */
public final class AudioCache {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final long MAX_CACHE_BYTES = 500L * 1024 * 1024;
    private static final int MAX_CHUNKS = 1024;
    private static final int MAX_PARTIAL = 12;

    private static final Map<String, byte[][]> PARTIAL = new HashMap<>();
    private static final Map<String, Long> REQUESTED = new HashMap<>();
    private static final long RETRY_MS = 15_000;
    private static volatile int version;

    public static Path file(String trackId) {
        if (!ID.matcher(trackId).matches()) {
            throw new IllegalArgumentException("identifiant de piste invalide");
        }
        return FMLPaths.GAMEDIR.get().resolve("djparties-cache").resolve(trackId + ".ogg");
    }

    public static boolean has(String trackId) {
        return Files.isRegularFile(file(trackId));
    }

    /** Augmente a chaque piste terminee : un ecran compare pour savoir s'il doit recharger. */
    public static int version() {
        return version;
    }

    private static boolean shouldRequest(String trackId) {
        if (has(trackId)) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long last = REQUESTED.get(trackId);
        if (last != null && now - last < RETRY_MS) {
            return false;
        }
        REQUESTED.put(trackId, now);
        return true;
    }

    /** Demande la piste au serveur (depuis un menu ouvert) si on ne l'a pas deja et qu'elle n'est pas deja demandee. */
    public static void request(String trackId) {
        if (shouldRequest(trackId)) {
            ModNetwork.CHANNEL.sendToServer(new Packets.RequestAudio(trackId, null));
        }
    }

    /** Auditeur : demande une piste chargee sur la platine {@code pos}. */
    public static void requestNear(String trackId, net.minecraft.core.BlockPos pos) {
        if (shouldRequest(trackId)) {
            ModNetwork.CHANNEL.sendToServer(new Packets.RequestAudio(trackId, pos));
        }
    }

    public static void onChunk(Packets.AudioChunk chunk) {
        if (!ID.matcher(chunk.trackId()).matches() || chunk.total() < 1 || chunk.total() > MAX_CHUNKS
                || chunk.index() < 0 || chunk.index() >= chunk.total()) {
            return;
        }
        if (!PARTIAL.containsKey(chunk.trackId()) && PARTIAL.size() >= MAX_PARTIAL) {
            var it = PARTIAL.keySet().iterator();
            if (it.hasNext()) { String id = it.next(); it.remove(); REQUESTED.remove(id); }
        }
        byte[][] parts = PARTIAL.computeIfAbsent(chunk.trackId(), k -> new byte[chunk.total()][]);
        if (parts.length != chunk.total()) {
            PARTIAL.remove(chunk.trackId());
            return;
        }
        parts[chunk.index()] = chunk.data();
        for (byte[] p : parts) {
            if (p == null) {
                return;
            }
        }
        PARTIAL.remove(chunk.trackId());
        REQUESTED.remove(chunk.trackId());
        try {
            Path target = file(chunk.trackId());
            Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            try (var out = Files.newOutputStream(tmp)) {
                for (byte[] p : parts) {
                    out.write(p);
                }
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            version++;
            // Le plafond de disque vaut aussi pendant une longue session.
            prune();
        } catch (IOException e) {
            LOGGER.warn("[DJParties] ecriture du cache impossible", e);
        }
    }

    /** Au demarrage : garde le cache sous 500 Mo en retirant les plus anciennes pistes. */
    public static void prune() {
        Path dir = FMLPaths.GAMEDIR.get().resolve("djparties-cache");
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            var list = files.filter(Files::isRegularFile)
                    .sorted(Comparator.comparingLong(p -> p.toFile().lastModified())).toList();
            long total = list.stream().mapToLong(p -> p.toFile().length()).sum();
            for (Path p : list) {
                if (total <= MAX_CACHE_BYTES) {
                    break;
                }
                total -= p.toFile().length();
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            LOGGER.warn("[DJParties] nettoyage du cache impossible", e);
        }
    }

    private AudioCache() {}
}
