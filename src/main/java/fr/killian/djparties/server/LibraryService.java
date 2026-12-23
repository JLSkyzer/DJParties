package fr.killian.djparties.server;

import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import fr.killian.djparties.storage.DJStorage;
import fr.killian.djparties.storage.LibraryException;
import fr.killian.djparties.storage.TrackInfo;
import fr.killian.djparties.storage.UsbLibrary;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

/** Envoie a un joueur le contenu d'une cle (liste, balises, formes d'onde). */
public final class LibraryService {
    public static void sendLibrary(ServerPlayer player, UUID usbId) {
        try {
            UsbLibrary lib = DJStorage.usb(usbId);
            List<TrackInfo> tracks = lib.list();
            Map<String, long[]> cues = new HashMap<>();
            for (TrackInfo t : tracks) {
                cues.put(t.id(), DJStorage.cues().get(player.getUUID(), t.id()));
            }
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.LibrarySync(usbId, tracks, cues,
                    fr.killian.djparties.storage.Limits.maxTracksPerUsb(), (int) (fr.killian.djparties.storage.Limits.maxDurationMs() / 60_000), DJStorage.playlists().get(player.getUUID(), usbId)));
        } catch (LibraryException e) {
            player.displayClientMessage(Component.translatable(e.reason.translationKey), true);
        }
    }

    public static void sendWave(ServerPlayer player, UUID usbId, String trackId) {
        try {
            byte[] wave = DJStorage.usb(usbId).readWave(trackId);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.WaveData(trackId, wave,DJStorage.usb(usbId).readBands(trackId)));
        } catch (LibraryException e) {
            player.displayClientMessage(Component.translatable(e.reason.translationKey), true);
        }
    }

    private LibraryService() {}
}
