package fr.killian.djparties.server;

import com.mojang.logging.LogUtils;
import fr.killian.djparties.download.DownloadException;
import fr.killian.djparties.download.ToolLocator;
import fr.killian.djparties.download.TrackDownloader;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import fr.killian.djparties.storage.DJStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import org.slf4j.Logger;

/** Telechargements des joueurs : 2 a la fois sur le serveur, 1 par joueur. */
public final class DownloadService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();
    private static ExecutorService pool;
    private static TrackDownloader downloader;

    public static synchronized void init(Path gameDir) {
        Path base = gameDir.resolve("djparties");
        Path work = base.resolve("tmp");
        try{Files.createDirectories(base.resolve("imports"));}catch(IOException e){LOGGER.warn("Import folder unavailable",e);}
        deleteContents(work); // restes d'un arret brutal
        downloader = new TrackDownloader(new ToolLocator(base.resolve("tools")), work);
        pool = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "djparties-download");
            t.setDaemon(true);
            return t;
        });
    }

    public static synchronized void shutdown() {
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
        ACTIVE.clear();
    }

    public static void start(ServerPlayer player, UUID usbId, String url) {
        ExecutorService executor;
        TrackDownloader dl;
        synchronized (DownloadService.class) {
            executor = pool;
            dl = downloader;
        }
        if (executor == null) {
            return;
        }
        UUID playerId = player.getUUID();
        MinecraftServer server = player.getServer();
        if (!ACTIVE.add(playerId)) {
            status(player, DownloadException.BUSY, true, false, 0);
            return;
        }
        status(player, "djparties.stage.queued", false, false, 0);
        executor.execute(() -> {
            try {
                long[] lastSent = {0};
                int[] lastPercent = {-1};
                String[] lastKey = {""};
                TrackDownloader.Progress progress = (stage, percent) -> {
                    String key = "djparties.stage." + stage.name().toLowerCase();
                    long now = System.currentTimeMillis();
                    // Un message par changement d'etape, sinon au plus 4 par seconde et seulement si le pourcentage a bouge.
                    if (key.equals(lastKey[0]) && (percent == lastPercent[0] || now - lastSent[0] < 250)) {
                        return;
                    }
                    lastKey[0] = key;
                    lastPercent[0] = percent;
                    lastSent[0] = now;
                    server.execute(() -> status(server, playerId, key, false, false, percent));
                };
                var track = url.startsWith("local:") ? dl.importLocal(url.substring(6).strip(),DJStorage.usb(usbId),progress) : dl.download(url,DJStorage.usb(usbId),progress);
                LOGGER.info("[DJParties] {} a ajoute « {} » ({} ms) a la cle {}", player.getGameProfile().getName(), track.title(), track.durationMs(), usbId);
                server.execute(() -> {
                    status(server, playerId, "djparties.stage.done", false, true, 100);
                    ServerPlayer p = server.getPlayerList().getPlayer(playerId);
                    if (p != null) {
                        LibraryService.sendLibrary(p, usbId);
                    }
                });
            } catch (DownloadException e) {
                LOGGER.warn("[DJParties] telechargement refuse ({}) : {}", e.translationKey, e.getMessage());
                server.execute(() -> status(server, playerId, e.translationKey, true, false, 0));
            } catch (RuntimeException e) {
                LOGGER.error("[DJParties] telechargement : erreur inattendue", e);
                server.execute(() -> status(server, playerId, DownloadException.FAILED, true, false, 0));
            } finally {
                ACTIVE.remove(playerId);
            }
        });
    }

    private static void status(MinecraftServer server, UUID playerId, String key, boolean error, boolean done, int percent) {
        ServerPlayer p = server.getPlayerList().getPlayer(playerId);
        if (p != null) {
            status(p, key, error, done, percent);
        }
    }

    private static void status(ServerPlayer player, String key, boolean error, boolean done, int percent) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.DownloadStatus(key, error, done, percent));
    }

    private static void deleteContents(Path dir) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).filter(p -> !p.equals(dir)).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // nettoyage au mieux
        }
    }

    private DownloadService() {}
}
