package fr.killian.djparties.server;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import fr.killian.djparties.storage.DJStorage;
import fr.killian.djparties.storage.LibraryException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/**
 * Envoie un fichier audio a un joueur par morceaux de 30 Ko, quelques-uns par tick, pour ne pas saturer sa connexion
 * ni celle des autres. Une piste ne se renvoie pas tant que la precedente demande n'est pas finie.
 */
@Mod.EventBusSubscriber(modid = DJParties.MOD_ID)
public final class AudioSender {
    private static final int CHUNKS_PER_TICK = 3;
    private static final Map<UUID, ArrayDeque<Packets.AudioChunk>> QUEUES = new HashMap<>();

    /** A appeler sur le fil du serveur. */
    public static void enqueue(ServerPlayer player, UUID usbId, String trackId) {
        ArrayDeque<Packets.AudioChunk> queue = QUEUES.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
        if (queue.stream().anyMatch(c -> c.trackId().equals(trackId))) {
            return;
        }
        try {
            byte[] all = Files.readAllBytes(DJStorage.usb(usbId).audioPath(trackId));
            int total = Math.max(1, (all.length + Packets.MAX_AUDIO_CHUNK - 1) / Packets.MAX_AUDIO_CHUNK);
            for (int i = 0; i < total; i++) {
                int from = i * Packets.MAX_AUDIO_CHUNK;
                queue.add(new Packets.AudioChunk(trackId, i, total,
                        Arrays.copyOfRange(all, from, Math.min(all.length, from + Packets.MAX_AUDIO_CHUNK))));
            }
        } catch (LibraryException | IOException e) {
            player.displayClientMessage(Component.translatable("djparties.error.unknown_track"), true);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || QUEUES.isEmpty() || event.getServer() == null) {
            return;
        }
        Iterator<Map.Entry<UUID, ArrayDeque<Packets.AudioChunk>>> it = QUEUES.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            ArrayDeque<Packets.AudioChunk> queue = entry.getValue();
            if (player == null || queue.isEmpty()) {
                it.remove();
                continue;
            }
            for (int i = 0; i < CHUNKS_PER_TICK && !queue.isEmpty(); i++) {
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), queue.poll());
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        QUEUES.remove(event.getEntity().getUUID());
    }

    private AudioSender() {}
}
