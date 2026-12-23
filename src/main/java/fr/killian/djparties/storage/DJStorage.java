package fr.killian.djparties.storage;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.server.DownloadService;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

/** Point d'acces serveur : {@code <monde>/djparties/usb/<usbId>/} et {@code <monde>/djparties/cues/<uuidJoueur>/}. */
@Mod.EventBusSubscriber(modid = DJParties.MOD_ID)
public final class DJStorage {
    private static final Map<UUID, UsbLibrary> LIBRARIES = new ConcurrentHashMap<>();
    private static volatile Path root;
    private static volatile CueStore cues;
    private static volatile PlaylistStore playlists;

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        open(event.getServer());
        DownloadService.init(FMLPaths.GAMEDIR.get());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        DownloadService.shutdown();
        root = null;
        cues = null;
        playlists = null;
        LIBRARIES.clear();
    }

    private static void open(MinecraftServer server) {
        LIBRARIES.clear();
        root = server.getWorldPath(LevelResource.ROOT).resolve("djparties");
        cues = new CueStore(root.resolve("cues"));
        playlists = new PlaylistStore(root.resolve("playlists"));
    }

    /** Une instance unique par cle : leurs verrous protegent les ecritures concurrentes. */
    public static UsbLibrary usb(UUID usbId) {
        Path r = root;
        if (r == null) {
            throw new IllegalStateException("serveur non demarre");
        }
        return LIBRARIES.computeIfAbsent(usbId, id -> new UsbLibrary(r.resolve("usb").resolve(id.toString())));
    }

    public static CueStore cues() {
        CueStore c = cues;
        if (c == null) {
            throw new IllegalStateException("serveur non demarre");
        }
        return c;
    }

    public static PlaylistStore playlists() { return playlists; }

    private static final java.util.concurrent.ExecutorService HISTORY_IO=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"djparties-history");t.setDaemon(true);return t;});
    /** Journal CSV exportable par l'administrateur du monde. */
    public static void recordPlay(TrackInfo track,String table,UUID dj){
        Path current=root;if(current==null)return;
        String line=java.time.Instant.now()+","+csv(track.title())+","+csv(track.artist())+","+csv(track.id())+","+csv(table)+","+csv(dj==null?"AUTO":dj.toString())+"\n";
        HISTORY_IO.execute(()->{
            try{
                Path p=current.resolve("history.csv");java.nio.file.Files.createDirectories(p.getParent());
                if(!java.nio.file.Files.exists(p))java.nio.file.Files.writeString(p,"utc,title,artist,id,table,dj\n",java.nio.file.StandardOpenOption.CREATE_NEW);
                java.nio.file.Files.writeString(p,line,java.nio.file.StandardOpenOption.APPEND);
            }catch(java.io.IOException e){com.mojang.logging.LogUtils.getLogger().warn("DJParties history write failed",e);}
        });
    }
    private static String csv(String s){if(!s.isEmpty()&&"=+-@".indexOf(s.charAt(0))>=0)s="'"+s;return "\""+s.replace("\"","\"\"")+"\"";}
    private DJStorage() {}
}
