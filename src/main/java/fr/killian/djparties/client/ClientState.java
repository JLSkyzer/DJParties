package fr.killian.djparties.client;

import fr.killian.djparties.storage.TrackInfo;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Ce que le client sait de la bibliotheque ouverte. Ecrit par les paquets (fil principal), lu par les ecrans. */
public final class ClientState {
    public record Library(UUID usbId, List<TrackInfo> tracks, Map<String, long[]> cues, int maxTracks, int maxMinutes, Map<String, List<String>> playlists) {
        public Library(UUID usbId, List<TrackInfo> tracks, Map<String,long[]> cues, int maxTracks, int maxMinutes) {
            this(usbId, tracks, cues, maxTracks, maxMinutes, Map.of());
        }
    }

    /** {@code percent} : avancement global 0 a 100 envoye par le serveur. */
    public record Status(String key, boolean error, boolean done, long atMillis, int percent) {}

    public static volatile Library library;
    public static volatile Status status;
    public static final Map<String, byte[]> WAVES = new ConcurrentHashMap<>();
    public static final Map<String, byte[]> BANDS = new ConcurrentHashMap<>();

    public static void reset() {
        library = null;
        status = null;
    }

    private ClientState() {}

    /** Derniere etat de la regie ouverte, tel que le serveur l'a diffuse. */
    public static volatile fr.killian.djparties.regie.RegieSnapshot regie;
    public static volatile long regieAt;
}
