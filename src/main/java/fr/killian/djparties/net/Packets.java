package fr.killian.djparties.net;

import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.storage.TrackInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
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

    public enum EditOp { RENAME, DELETE, MOVE, GRID, PLAYLIST_ADD, PLAYLIST_REMOVE, METADATA }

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

    /** Demande d'une piste. {@code pos} = platine pres de laquelle on se trouve (auditeur), ou null depuis un menu ouvert. */
    public record RequestAudio(String trackId, BlockPos pos) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(trackId, 40);
            buf.writeBoolean(pos != null);
            if (pos != null) {
                buf.writeBlockPos(pos);
            }
        }

        static RequestAudio decode(FriendlyByteBuf buf) {
            String id = buf.readUtf(40);
            return new RequestAudio(id, buf.readBoolean() ? buf.readBlockPos() : null);
        }
    }

    /** Lancement/arrêt d'une playlist, autonome même si l'écran ferme. */
    public record AutoPlay(boolean enabled, int fadeSeconds, String playlist, boolean pro) {
        public AutoPlay(boolean enabled,int fadeSeconds){this(enabled,fadeSeconds,"",false);}
        public AutoPlay(boolean enabled,int fadeSeconds,String playlist){this(enabled,fadeSeconds,playlist,false);}
        void encode(FriendlyByteBuf buf) { buf.writeBoolean(enabled); buf.writeVarInt(fadeSeconds); buf.writeUtf(playlist, 48);buf.writeBoolean(pro); }
        static AutoPlay decode(FriendlyByteBuf buf) { return new AutoPlay(buf.readBoolean(), buf.readVarInt(), buf.readUtf(48),buf.readBoolean()); }
    }

    /** Le DJ envoie l'etat de sa platine. */
    public record MixUpdate(int menuId,long sequence, fr.killian.djparties.dj.MixPatch patch) {
        public MixUpdate(MixState state){this(0,1,new fr.killian.djparties.dj.MixPatch(7,(1<<25)-1,(1<<25)-1,state));}
        public MixState state(){return patch.values();}
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId);buf.writeVarLong(sequence);buf.writeVarInt(patch.global());buf.writeVarInt(patch.aMask());buf.writeVarInt(patch.bMask());
            writeMix(buf, patch.values());
        }

        static MixUpdate decode(FriendlyByteBuf buf) {
            int menu=buf.readVarInt();long seq=buf.readVarLong();int g=buf.readVarInt(),a=buf.readVarInt(),b=buf.readVarInt();
            return new MixUpdate(menu,seq,new fr.killian.djparties.dj.MixPatch(g,a,b,readMix(buf)));
        }
    }

    /** Le serveur diffuse l'etat d'une platine aux joueurs proches. */
    public record MixSync(BlockPos pos, MixState state,long acknowledged,int operators) {
        public MixSync(BlockPos pos,MixState state){this(pos,state,0,0);}
        void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(pos);buf.writeVarLong(acknowledged);buf.writeVarInt(operators);
            writeMix(buf, state);
        }

        static MixSync decode(FriendlyByteBuf buf) {
            BlockPos pos=buf.readBlockPos();long ack=buf.readVarLong();int count=buf.readVarInt();
            return new MixSync(pos,readMix(buf),ack,count);
        }
    }

    static void writeDeck(FriendlyByteBuf buf, DeckState d) {
        buf.writeUtf(d.trackId, 40);
        buf.writeLong(d.durationMs);
        buf.writeDouble(d.bpm);
        buf.writeLong(d.beatOffsetMs);
        buf.writeBoolean(d.quantize);
        buf.writeBoolean(d.keyLock);
        buf.writeVarInt(d.brakeMs);
        buf.writeInt(d.sampleSerial);buf.writeByte(d.samplePad);buf.writeFloat(d.sampleLevel);
        buf.writeByte(d.fxMode);
        buf.writeFloat(d.fxAmount);
        buf.writeFloat(d.fxBeats);buf.writeFloat(d.echoBeats);buf.writeFloat(d.echoFeedback);
        buf.writeFloat(d.trim);
        buf.writeBoolean(d.playing);
        buf.writeLong(d.positionMs);
        buf.writeInt(d.seekSerial);
        buf.writeFloat(d.tempo);
        buf.writeFloat(d.gain);
        buf.writeFloat(d.low);
        buf.writeFloat(d.mid);
        buf.writeFloat(d.high);
        buf.writeFloat(d.filter);
        buf.writeBoolean(d.loop);
        buf.writeLong(d.loopStartMs);
        buf.writeLong(d.loopEndMs);
        buf.writeFloat(d.echo);
        buf.writeFloat(d.reverb);
        buf.writeFloat(d.flanger);
        buf.writeBoolean(d.scratch);
        buf.writeFloat(d.scratchRate);
    }

    static void readDeck(FriendlyByteBuf buf, DeckState d) {
        d.trackId = buf.readUtf(40);
        d.durationMs = buf.readLong();
        d.bpm = buf.readDouble();
        d.beatOffsetMs = buf.readLong();
        d.quantize = buf.readBoolean();
        d.keyLock = buf.readBoolean();
        d.brakeMs=buf.readVarInt();
        d.sampleSerial=buf.readInt();d.samplePad=buf.readUnsignedByte();d.sampleLevel=buf.readFloat();
        d.fxMode = buf.readUnsignedByte();
        d.fxAmount = buf.readFloat();
        d.fxBeats=buf.readFloat();d.echoBeats=buf.readFloat();d.echoFeedback=buf.readFloat();
        d.trim = buf.readFloat();
        d.playing = buf.readBoolean();
        d.positionMs = buf.readLong();
        d.seekSerial = buf.readInt();
        d.tempo = buf.readFloat();
        d.gain = buf.readFloat();
        d.low = buf.readFloat();
        d.mid = buf.readFloat();
        d.high = buf.readFloat();
        d.filter = buf.readFloat();
        d.loop = buf.readBoolean();
        d.loopStartMs = buf.readLong();
        d.loopEndMs = buf.readLong();
        d.echo = buf.readFloat();
        d.reverb = buf.readFloat();
        d.flanger = buf.readFloat();
        d.scratch = buf.readBoolean();
        d.scratchRate = buf.readFloat();
    }

    static void writeMix(FriendlyByteBuf buf, MixState m) {
        buf.writeBoolean(m.usbId != null);
        if (m.usbId != null) {
            buf.writeUUID(m.usbId);
        }
        buf.writeFloat(m.crossfader);
        buf.writeFloat(m.master);
        buf.writeVarInt(m.radius);
        buf.writeBoolean(m.autoPlay);
        buf.writeBoolean(m.autoPro);buf.writeUtf(m.autoStatus,48);
        buf.writeVarInt(m.queuedTracks);buf.writeUtf(m.nextTitle,200);
        buf.writeVarInt(m.speakers.size());
        for (var s : m.speakers) {
            buf.writeInt(s.x()); buf.writeInt(s.y()); buf.writeInt(s.z());
            buf.writeFloat(s.gain()); buf.writeVarInt(s.radius()); buf.writeByte(s.facing()); buf.writeByte(s.kind());
        }
        writeDeck(buf, m.a);
        writeDeck(buf, m.b);
    }

    static MixState readMix(FriendlyByteBuf buf) {
        MixState m = new MixState();
        m.usbId = buf.readBoolean() ? buf.readUUID() : null;
        m.crossfader = buf.readFloat();
        m.master = buf.readFloat();
        m.radius = buf.readVarInt();
        m.autoPlay = buf.readBoolean();
        m.autoPro=buf.readBoolean()&&m.autoPlay;m.autoStatus=buf.readUtf(48);
        m.queuedTracks=Math.max(0,Math.min(1000,buf.readVarInt()));m.nextTitle=buf.readUtf(200);
        int n = buf.readVarInt();
        if (n < 0 || n > 64) throw new IllegalArgumentException("Invalid speaker list");
        var speakers = new ArrayList<fr.killian.djparties.dj.SpeakerSpec>();
        for (int i=0;i<n;i++) {
            int x=buf.readInt(), y=buf.readInt(), z=buf.readInt();
            float g=buf.readFloat(); int radius=buf.readVarInt(), facing=buf.readUnsignedByte(), kind=buf.readUnsignedByte();
            if (Float.isFinite(g) && g>=0 && g<=1 && radius>=4 && radius<=192 && facing<4 && kind<4)
                speakers.add(new fr.killian.djparties.dj.SpeakerSpec(x,y,z,g,radius,facing,kind));
        }
        m.speakers=List.copyOf(speakers);
        readDeck(buf, m.a);
        readDeck(buf, m.b);
        return m;
    }

    // ---------- serveur -> client ----------

    /** La bibliotheque de la cle et les balises de CE joueur (idPiste -> 4 positions, -1 = vide). */
    public record LibrarySync(UUID usbId, List<TrackInfo> tracks, Map<String, long[]> cues, int maxTracks, int maxMinutes,
                              Map<String, List<String>> playlists) {
        public LibrarySync(UUID usbId, List<TrackInfo> tracks, Map<String, long[]> cues, int maxTracks, int maxMinutes) {
            this(usbId, tracks, cues, maxTracks, maxMinutes, Map.of());
        }
        void encode(FriendlyByteBuf buf) {
            buf.writeUUID(usbId);
            buf.writeVarInt(maxTracks);
            buf.writeVarInt(maxMinutes);
            buf.writeVarInt(tracks.size());
            for (TrackInfo t : tracks) {
                buf.writeUtf(t.id(), 40);
                buf.writeUtf(t.title(), 200);
                buf.writeLong(t.durationMs());
                buf.writeDouble(t.bpm());
                buf.writeLong(t.sizeBytes());
                buf.writeLong(t.beatOffsetMs());
                buf.writeUtf(t.artist(),48);buf.writeUtf(t.genre(),48);buf.writeUtf(t.musicalKey(),8);buf.writeDouble(t.rmsDb());
                long[] c = cues.get(t.id());
                for (int i = 0; i < fr.killian.djparties.storage.Limits.CUE_SLOTS; i++) {
                    buf.writeLong(c == null || i >= c.length ? -1 : c[i]);
                }
            }
            buf.writeVarInt(playlists.size());
            playlists.forEach((name, ids) -> {
                buf.writeUtf(name, 48); buf.writeVarInt(ids.size());
                ids.forEach(id -> buf.writeUtf(id, 40));
            });
        }

        static LibrarySync decode(FriendlyByteBuf buf) {
            UUID usb = buf.readUUID();
            int maxTracks = buf.readVarInt();
            int maxMinutes = buf.readVarInt();
            int n = buf.readVarInt();
            if (n < 0 || n > fr.killian.djparties.storage.Limits.ABSOLUTE_MAX_TRACKS) throw new IllegalArgumentException("Invalid library size");
            List<TrackInfo> tracks = new ArrayList<>();
            Map<String, long[]> cues = new HashMap<>();
            for (int i = 0; i < n; i++) {
                TrackInfo t = new TrackInfo(buf.readUtf(40),buf.readUtf(200),buf.readLong(),buf.readDouble(),buf.readLong(),buf.readLong(),buf.readUtf(48),buf.readUtf(48),buf.readUtf(8),buf.readDouble());
                tracks.add(t);
                long[] c = new long[fr.killian.djparties.storage.Limits.CUE_SLOTS];
                for (int k = 0; k < c.length; k++) {
                    c[k] = buf.readLong();
                }
                cues.put(t.id(), c);
            }
            Map<String, List<String>> playlists = new java.util.LinkedHashMap<>();
            int groups = buf.readVarInt(), entries = 0;
            if (groups < 0 || groups > fr.killian.djparties.storage.PlaylistStore.MAX_LISTS) throw new IllegalArgumentException("Invalid playlist count");
            for (int i = 0; i < groups; i++) {
                String name = buf.readUtf(48); int count = buf.readVarInt();
                if (count < 0 || count > fr.killian.djparties.storage.PlaylistStore.MAX_ENTRIES - entries) throw new IllegalArgumentException("Invalid playlist size");
                entries += count;
                List<String> ids = new ArrayList<>();
                for (int j = 0; j < count; j++) ids.add(buf.readUtf(40));
                playlists.put(name, List.copyOf(ids));
            }
            return new LibrarySync(usb, tracks, cues, maxTracks, maxMinutes, playlists);
        }
    }

    /** Etat d'un telechargement : une etape (stage) ou une erreur (cle de traduction), et l'avancement global 0 a 100. */
    public record DownloadStatus(String key, boolean error, boolean done, int percent) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(key, 100);
            buf.writeBoolean(error);
            buf.writeBoolean(done);
            buf.writeVarInt(percent);
        }

        static DownloadStatus decode(FriendlyByteBuf buf) {
            return new DownloadStatus(buf.readUtf(100), buf.readBoolean(), buf.readBoolean(), buf.readVarInt());
        }
    }

    public record WaveData(String trackId, byte[] peaks, byte[] bands) {
        public WaveData(String trackId,byte[] peaks){this(trackId,peaks,new byte[0]);}
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(trackId, 40);
            buf.writeByteArray(peaks);
            buf.writeByteArray(bands);
        }

        static WaveData decode(FriendlyByteBuf buf) {
            return new WaveData(buf.readUtf(40), buf.readByteArray(8192), buf.readByteArray(20000));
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
