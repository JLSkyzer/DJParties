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
        LIBRARIES.clear();
    }

    private static void open(MinecraftServer server) {
        LIBRARIES.clear();
        root = server.getWorldPath(LevelResource.ROOT).resolve("djparties");
        cues = new CueStore(root.resolve("cues"));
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

    private DJStorage() {}
}
