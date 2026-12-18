package fr.killian.djparties.net;

import fr.killian.djparties.storage.TrackInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/** Les paquets du mod. Client vers serveur : jamais un identifiant de cle, le serveur le relit dans le menu ouvert. */
public final class Packets {
    public static final int MAX_URL = 400;
    public static final int MAX_AUDIO_CHUNK = 30_000;

    // ---------- client -> serveur ----------

    public record RequestLibrary() {
        void encode(FriendlyByteBuf buf) {}

        static RequestLibrary decode(FriendlyByteBuf buf) {
            return new RequestLibrary();
        }
    }

    public enum EditOp { RENAME, DELETE, MOVE }

    public record EditTrack(EditOp op, String trackId, String text, int index) {
        void encode(FriendlyByteBuf buf) {
            buf.writeEnum(op);
            buf.writeUtf(trackId, 40);
            buf.writeUtf(text, 200);
            buf.writeVarInt(index);
        }

        static EditTrack decode(FriendlyByteBuf buf) {
            return new EditTrack(buf.readEnum(EditOp.class), buf.readUtf(40), buf.readUtf(200), buf.readVarInt());
        }
    }

    public record StartDownload(String url) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(url, MAX_URL);
        }

        static StartDownload decode(FriendlyByteBuf buf) {
            return new StartDownload(buf.readUtf(MAX_URL));
        }
    }

    public record SetCue(String trackId, int slot, long positionMs) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(trackId, 40);
            buf.writeByte(slot);
            buf.writeLong(positionMs);
        }

        static SetCue decode(FriendlyByteBuf buf) {
            return new SetCue(buf.readUtf(40), buf.readByte(), buf.readLong());
        }
    }

    public record EjectUsb() {
        void encode(FriendlyByteBuf buf) {}

        static EjectUsb decode(FriendlyByteBuf buf) {
            return new EjectUsb();
        }
    }

    public record RequestWave(String trackId) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(trackId, 40);
        }

        static RequestWave decode(FriendlyByteBuf buf) {
            return new RequestWave(buf.readUtf(40));
        }
    }

    public record RequestAudio(String trackId) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(trackId, 40);
        }

        static RequestAudio decode(FriendlyByteBuf buf) {
            return new RequestAudio(buf.readUtf(40));
        }
    }

    // ---------- serveur -> client ----------

    /** La bibliotheque de la cle et les balises de CE joueur (idPiste -> 4 positions, -1 = vide). */
    public record LibrarySync(UUID usbId, List<TrackInfo> tracks, Map<String, long[]> cues) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUUID(usbId);
            buf.writeVarInt(tracks.size());
            for (TrackInfo t : tracks) {
                buf.writeUtf(t.id(), 40);
                buf.writeUtf(t.title(), 200);
                buf.writeLong(t.durationMs());
                buf.writeDouble(t.bpm());
                buf.writeLong(t.sizeBytes());
                long[] c = cues.get(t.id());
                for (int i = 0; i < 4; i++) {
                    buf.writeLong(c == null ? -1 : c[i]);
                }
            }
        }

        static LibrarySync decode(FriendlyByteBuf buf) {
            UUID usb = buf.readUUID();
            int n = buf.readVarInt();
            List<TrackInfo> tracks = new ArrayList<>();
            Map<String, long[]> cues = new HashMap<>();
            for (int i = 0; i < n; i++) {
                TrackInfo t = new TrackInfo(buf.readUtf(40), buf.readUtf(200), buf.readLong(), buf.readDouble(), buf.readLong());
                tracks.add(t);
                long[] c = new long[4];
                for (int k = 0; k < 4; k++) {
                    c[k] = buf.readLong();
                }
                cues.put(t.id(), c);
            }
            return new LibrarySync(usb, tracks, cues);
        }
    }

    /** Etat d'un telechargement : une etape (stage) ou une erreur (cle de traduction). */
    public record DownloadStatus(String key, boolean error, boolean done) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(key, 100);
            buf.writeBoolean(error);
            buf.writeBoolean(done);
        }

        static DownloadStatus decode(FriendlyByteBuf buf) {
            return new DownloadStatus(buf.readUtf(100), buf.readBoolean(), buf.readBoolean());
        }
    }

    public record WaveData(String trackId, byte[] peaks) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(trackId, 40);
            buf.writeByteArray(peaks);
        }

        static WaveData decode(FriendlyByteBuf buf) {
            return new WaveData(buf.readUtf(40), buf.readByteArray(8192));
        }
    }

    public record AudioChunk(String trackId, int index, int total, byte[] data) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(trackId, 40);
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeByteArray(data);
        }

        static AudioChunk decode(FriendlyByteBuf buf) {
            return new AudioChunk(buf.readUtf(40), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_AUDIO_CHUNK));
        }
    }

    private Packets() {}
}
