package fr.killian.djparties.block.entity;

import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.net.Packets;
import fr.killian.djparties.registry.ModBlockEntities;
import fr.killian.djparties.storage.DJStorage;
import fr.killian.djparties.storage.LibraryException;
import fr.killian.djparties.storage.TrackInfo;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.PacketDistributor;

/**
 * Platine (moitie principale) : garde la cle USB, l'etat des deux pistes et de la table, et le DJ en place.
 * Le DJ envoie ses reglages ; le serveur les valide (pistes reelles de la cle, bornes), fait avancer les lectures
 * pour ceux qui arrivent en cours de route, et diffuse a tous les joueurs a portee.
 */
public class TurntableBlockEntity extends BlockEntity {
    private static final int SYNC_PERIOD_TICKS = 20;

    private ItemStack usb = ItemStack.EMPTY;
    private final MixState state = new MixState();
    private UUID dj;
    private int ticks;
    private long lastApplyMs;

    public TurntableBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.TURNTABLE.get(), pos, blockState);
    }

    public boolean hasUsb() {
        return !usb.isEmpty();
    }

    public Optional<UUID> usbId() {
        return usb.isEmpty() ? Optional.empty() : UsbStickItem.getId(usb);
    }

    public MixState state() {
        return state;
    }

    public void insert(ItemStack stack) {
        usb = stack;
        state.usbId = UsbStickItem.getId(stack).orElse(null);
        resetDecks();
        setChanged();
    }

    public ItemStack eject() {
        ItemStack out = usb;
        usb = ItemStack.EMPTY;
        state.usbId = null;
        resetDecks();
        dj = null;
        setChanged();
        broadcast(null);
        return out;
    }

    private void resetDecks() {
        for (int i = 0; i < 2; i++) {
            DeckState d = state.deck(i);
            d.trackId = "";
            d.playing = false;
            d.positionMs = 0;
            d.durationMs = 0;
            d.bpm = 0;
            d.loop = false;
            d.seekSerial++;
        }
    }

    public UUID dj() {
        return dj;
    }

    /** Un seul DJ a la fois : renvoie faux si quelqu'un d'autre tient deja la platine. */
    public boolean claim(UUID player) {
        if (dj != null && !dj.equals(player)) {
            return false;
        }
        dj = player;
        return true;
    }

    public void release(UUID player) {
        if (player.equals(dj)) {
            dj = null;
        }
    }

    /** Reglages recus du DJ : on garde ce qui est plausible et on remplace tout ce que le serveur connait mieux (duree, tempo des pistes). */
    public void applyFromDj(ServerPlayer player, MixState in) {
        if (applyState(player.getUUID(), in)) {
            broadcast(player);
        }
    }

    /** La partie sans reseau de {@link #applyFromDj} : faux si le message est ignore (pas le DJ, pas de cle, trop rapproche). */
    public boolean applyState(UUID player, MixState in) {
        if (!player.equals(dj) || state.usbId == null) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastApplyMs < 40) {
            return false; // 25 messages par seconde suffisent a un geste de souris ; le reste est ignore (client mal eleve)
        }
        lastApplyMs = nowMs;
        in.usbId = state.usbId;
        in.clamp();
        for (int i = 0; i < 2; i++) {
            DeckState d = in.deck(i);
            long maxDuration = 0;
            if (d.hasTrack()) {
                try {
                    TrackInfo info = DJStorage.usb(state.usbId).get(d.trackId);
                    maxDuration = info.durationMs();
                    d.durationMs = info.durationMs();
                    d.bpm = info.bpm();
                } catch (LibraryException e) {
                    d.trackId = "";
                }
            }
            d.clamp(maxDuration);
        }
        state.copyFrom(in);
        setChanged();
        return true;
    }

    /** A l'ouverture de l'ecran : le DJ recupere l'etat en cours (pistes chargees, lecture). */
    public void sendStateTo(ServerPlayer player) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.MixSync(worldPosition, state.copy()));
    }

    private void broadcast(ServerPlayer except) {
        if (level == null || level.isClientSide) {
            return;
        }
        double range = state.radius + 8;
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(except,
                        worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, range * range, level.dimension())),
                new Packets.MixSync(worldPosition, state.copy()));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState blockState, TurntableBlockEntity be) {
        if (!be.state.anyPlaying()) {
            return;
        }
        boolean ended = false;
        for (int i = 0; i < 2; i++) {
            DeckState d = be.state.deck(i);
            if (!d.playing) {
                continue;
            }
            d.positionMs += Math.round(50 * d.tempo);
            if (d.loop && d.positionMs >= d.loopEndMs) {
                d.positionMs = d.loopStartMs + (d.positionMs - d.loopEndMs);
            }
            if (d.positionMs >= d.durationMs) {
                d.positionMs = d.durationMs;
                d.playing = false;
                d.seekSerial++;
                ended = true;
            }
        }
        if (ended) {
            be.broadcast(null);
        } else if (++be.ticks % SYNC_PERIOD_TICKS == 0) {
            ServerPlayer djPlayer = be.dj == null || !(level instanceof net.minecraft.server.level.ServerLevel sl)
                    ? null : sl.getServer().getPlayerList().getPlayer(be.dj);
            be.broadcast(djPlayer);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!usb.isEmpty()) {
            tag.put("Usb", usb.save(new CompoundTag()));
        }
        tag.putFloat("Crossfader", state.crossfader);
        tag.putFloat("Master", state.master);
        tag.putInt("Radius", state.radius);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        usb = tag.contains("Usb") ? ItemStack.of(tag.getCompound("Usb")) : ItemStack.EMPTY;
        state.usbId = UsbStickItem.getId(usb).orElse(null);
        if (tag.contains("Radius")) {
            state.crossfader = tag.getFloat("Crossfader");
            state.master = tag.getFloat("Master");
            state.radius = tag.getInt("Radius");
            state.clamp();
        }
    }
}
