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
    private final fr.killian.djparties.dj.AutoSet autoSet = new fr.killian.djparties.dj.AutoSet();
    private UUID dj;
    private int ticks;
    private long lastApplyMs;
    private long transportNs;
    private final String[] historyActive={"",""};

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
        autoSet.stop(state);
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

    public void setAutoPlay(boolean enabled, int seconds, String playlist, UUID owner) {
        if (enabled && state.usbId != null) {
            try {
                var all = DJStorage.usb(state.usbId).list();
                java.util.List<TrackInfo> chosen = all;
                if (!playlist.isBlank()) {
                    var ids = DJStorage.playlists().get(owner, state.usbId).getOrDefault(playlist, java.util.List.of());
                    var byId = new java.util.HashMap<String, TrackInfo>();
                    all.forEach(t -> byId.put(t.id(), t));
                    chosen = ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
                }
                autoSet.start(state, chosen, Math.max(1, Math.min(30, seconds)) * 1000);
            }
            catch (LibraryException e) { autoSet.stop(state); }
        } else autoSet.stop(state);
        broadcast(null);
    }

    /** Reglages recus du DJ : on garde ce qui est plausible et on remplace tout ce que le serveur connait mieux (duree, tempo des pistes). */
    public void applyFromDj(ServerPlayer player, MixState in) {
        if (applyState(player.getUUID(), in)) {
            broadcast(player);
        }
    }

    /** La partie sans reseau de {@link #applyFromDj} : faux si le message est ignore (pas le DJ, pas de cle, trop rapproche). */
    public boolean applyState(UUID player, MixState in) {
        if (!player.equals(dj) || state.usbId == null || state.autoPlay) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastApplyMs < 40) {
            return false; // 25 messages par seconde suffisent a un geste de souris ; le reste est ignore (client mal eleve)
        }
        lastApplyMs = nowMs;
        in.usbId = state.usbId;
        in.autoPlay = false;
        in.queuedTracks=0;in.nextTitle="";
        in.speakers = state.speakers;
        in.clamp();
        in.radius = Math.min(in.radius,fr.killian.djparties.DJConfig.maxAudioRange);
        for (int i = 0; i < 2; i++) {
            DeckState d = in.deck(i);
            long maxDuration = 0;
            if (d.hasTrack()) {
                try {
                    TrackInfo info = DJStorage.usb(state.usbId).get(d.trackId);
                    maxDuration = info.durationMs();
                    d.durationMs = info.durationMs();
                    d.bpm = info.bpm();
                    d.beatOffsetMs = info.beatOffsetMs();
                } catch (LibraryException e) {
                    d.trackId = "";
                }
            }
            d.clamp(maxDuration);
        }
        state.copyFrom(in);
        updateHistory();
        setChanged();
        return true;
    }

    /** A l'ouverture de l'ecran : le DJ recupere l'etat en cours (pistes chargees, lecture). */
    public void sendStateTo(ServerPlayer player) {
        refreshSpeakers();
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.MixSync(worldPosition, state.copy()));
    }

    private void broadcast(ServerPlayer except) {
        if (level == null || level.isClientSide) {
            return;
        }
        refreshSpeakers();
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;
        for (ServerPlayer player : serverLevel.players()) {
            if (player == except) continue;
            if (canHear(player,8) || player.getUUID().equals(dj))
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.MixSync(worldPosition,state.copy()));
        }
    }

    private void updateHistory(){
        if(state.usbId==null)return;
        for(int i=0;i<2;i++){
            DeckState d=state.deck(i);
            String current=d.playing?d.trackId:"";
            if(current.equals(historyActive[i]))continue;
            historyActive[i]=current;
            if(!current.isBlank()){
                try{
                    TrackInfo info=DJStorage.usb(state.usbId).get(current);
                    DJStorage.recordPlay(info,worldPosition.toShortString(),dj);
                }catch(LibraryException ignored){}
            }
        }
    }

    private void refreshSpeakers() {
        if (level instanceof net.minecraft.server.level.ServerLevel sl)
            state.speakers = fr.killian.djparties.regie.RegieService.speakersFor(sl, worldPosition);
    }
    public boolean canHear(ServerPlayer player, int margin) {
        if (!state.speakers.isEmpty()) return fr.killian.djparties.dj.SpatialAudio.within(state.speakers,player.getX(),player.getY(),player.getZ(),margin);
        double range = state.radius + margin;
        return player.distanceToSqr(worldPosition.getX()+0.5,worldPosition.getY()+0.5,worldPosition.getZ()+0.5) <= range*range;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState blockState, TurntableBlockEntity be) {
        long now=System.nanoTime();
        long elapsed=be.transportNs==0?50:Math.round((now-be.transportNs)/1e6);
        be.transportNs=now;
        if (!be.state.anyPlaying() && !be.state.autoPlay) return;
        long dt=Math.max(50,Math.min(1000,elapsed));
        boolean ended = false;
        for (int i = 0; i < 2; i++) {
            DeckState d = be.state.deck(i);
            if (!d.playing) {
                continue;
            }
            d.positionMs += Math.round(dt * d.tempo);
            if (d.loop && d.positionMs >= d.loopEndMs) {
                d.positionMs = d.loopStartMs + Math.floorMod(d.positionMs-d.loopStartMs,d.loopEndMs-d.loopStartMs);
            }
            if (d.positionMs >= d.durationMs) {
                d.positionMs = d.durationMs;
                d.playing = false;
                d.seekSerial++;
                ended = true;
            }
        }
        if (be.state.autoPlay) {
            be.autoSet.tick(be.state, dt);
            be.updateHistory();
            if (ended || ++be.ticks % 4 == 0 || !be.state.autoPlay) be.broadcast(null);
            return;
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
