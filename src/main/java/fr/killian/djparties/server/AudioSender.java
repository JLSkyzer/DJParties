package fr.killian.djparties.server;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import fr.killian.djparties.storage.DJStorage;
import fr.killian.djparties.storage.Limits;
import fr.killian.djparties.storage.LibraryException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** Lecture disque hors du thread du serveur, plafond global et rotation equitable entre joueurs. */
@Mod.EventBusSubscriber(modid = DJParties.MOD_ID)
public final class AudioSender {
    private static final int CHUNKS_PER_TICK = 3, GLOBAL_CHUNKS = 24, MAX_QUEUE = 4, MAX_READS = 24;
    private static final ExecutorService IO = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "djparties-audio-io"); t.setDaemon(true); return t;
    });
    private static final Map<UUID, ArrayDeque<Transfer>> QUEUES = new HashMap<>();
    private static final ArrayDeque<UUID> ORDER = new ArrayDeque<>();
    private record Transfer(String trackId, CompletableFuture<byte[]> data, int index) {}
    private static final java.util.concurrent.atomic.AtomicInteger pendingReads=new java.util.concurrent.atomic.AtomicInteger();

    public static void enqueue(ServerPlayer player, UUID usbId, String trackId) {
        UUID id = player.getUUID();
        ArrayDeque<Transfer> queue = QUEUES.get(id);
        if (queue != null && (queue.size() >= MAX_QUEUE || queue.stream().anyMatch(t -> t.trackId().equals(trackId)))) return;
        if (pendingReads.get() >= MAX_READS || QUEUES.values().stream().mapToInt(ArrayDeque::size).sum() >= MAX_READS) return;
        try {
            Path path = DJStorage.usb(usbId).audioPath(trackId);
            long max = Limits.maxFileBytes();
            pendingReads.incrementAndGet();
            CompletableFuture<byte[]> future = CompletableFuture.supplyAsync(() -> {
                try {
                    if (Files.size(path) > max) throw new IOException("audio trop volumineux");
                    return Files.readAllBytes(path);
                } catch (IOException e) {
                    throw new java.util.concurrent.CompletionException(e);
                }
            }, IO);
            future.whenComplete((data,error)->pendingReads.updateAndGet(v->Math.max(0,v-1)));
            if (queue == null) {
                queue = new ArrayDeque<>(); QUEUES.put(id, queue); ORDER.addLast(id);
            }
            queue.addLast(new Transfer(trackId, future, 0));
        } catch (LibraryException e) {
            player.displayClientMessage(Component.translatable("djparties.error.unknown_track"), true);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ORDER.isEmpty()) return;
        int budget = GLOBAL_CHUNKS;
        int turns = ORDER.size();
        while (turns-- > 0 && budget > 0 && !ORDER.isEmpty()) {
            UUID id = ORDER.pollFirst();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            ArrayDeque<Transfer> queue = QUEUES.get(id);
            if (player == null || queue == null || queue.isEmpty()) { QUEUES.remove(id); continue; }
            for (int i = 0; i < CHUNKS_PER_TICK && budget > 0 && !queue.isEmpty(); i++) {
                Transfer t = queue.peekFirst();
                if (!t.data().isDone()) break;
                if (t.data().isCompletedExceptionally() || t.data().isCancelled()) {
                    queue.pollFirst();
                    player.displayClientMessage(Component.translatable("djparties.error.unknown_track"), true);
                    continue;
                }
                byte[] all = t.data().join();
                int total = Math.max(1, (all.length + Packets.MAX_AUDIO_CHUNK - 1) / Packets.MAX_AUDIO_CHUNK);
                int from = t.index() * Packets.MAX_AUDIO_CHUNK;
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        new Packets.AudioChunk(t.trackId(), t.index(), total,
                        Arrays.copyOfRange(all, from, Math.min(all.length, from + Packets.MAX_AUDIO_CHUNK))));
                budget--;
                queue.pollFirst();
                if (t.index() + 1 < total) queue.addFirst(new Transfer(t.trackId(), t.data(), t.index() + 1));
            }
            if (queue.isEmpty()) QUEUES.remove(id); else ORDER.addLast(id);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        QUEUES.remove(id); ORDER.remove(id);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppedEvent event) {
        QUEUES.clear(); ORDER.clear();
    }

    private AudioSender() {}
}
