package fr.killian.djparties.client.audio;

import com.mojang.logging.LogUtils;
import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.dsp.PcmTrack;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;

/** Decode les pistes du cache dans un fil a part et garde les 4 dernieres en memoire (~50 Mo chacune au maximum). */
public final class TrackLoader {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int KEEP = 4;
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "djparties-decoder");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, CompletableFuture<PcmTrack>> CACHE = new LinkedHashMap<>(8, 0.75f, true);

    /** Futur de la piste ; il se termine quand le fichier est dans le cache disque et decode. A appeler sur le fil principal. */
    public static synchronized CompletableFuture<PcmTrack> get(String trackId) {
        CompletableFuture<PcmTrack> f = CACHE.get(trackId);
        if (f != null && !(f.isDone() && f.isCompletedExceptionally())) {
            return f;
        }
        if (!AudioCache.has(trackId)) {
            return null; // pas encore recue : l'appelant redemandera
        }
        f = CompletableFuture.supplyAsync(() -> {
            try {
                long t0 = System.nanoTime();
                PcmTrack pcm = OggDecoder.decode(AudioCache.file(trackId));
                LOGGER.info("[DJParties] piste {} decodee : {} s en {} ms", trackId, pcm.frames / pcm.sampleRate, (System.nanoTime() - t0) / 1_000_000);
                return pcm;
            } catch (Exception e) {
                LOGGER.warn("[DJParties] decodage impossible pour {}", trackId, e);
                throw new IllegalStateException(e);
            }
        }, POOL);
        CACHE.put(trackId, f);
        while (CACHE.size() > KEEP) {
            var it = CACHE.entrySet().iterator();
            it.next();
            it.remove();
        }
        return f;
    }

    private TrackLoader() {}
}
