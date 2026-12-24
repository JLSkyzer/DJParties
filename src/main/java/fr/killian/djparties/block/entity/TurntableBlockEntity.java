package fr.killian.djparties.block.entity;

import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.dj.MixPatch;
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
    private final fr.killian.djparties.dj.AutoDjPro autoDj = new fr.killian.djparties.dj.AutoDjPro();
    private static final int MAX_OPERATORS=8;
    private static final class Operator {long sequence,lastApplyMs;boolean network;}
    private final java.util.LinkedHashMap<UUID,Operator> operators=new java.util.LinkedHashMap<>();
    private final UUID[] scratchOwners=new UUID[2];
    private UUID lastActor;
    private int ticks;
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

    /** Immutable musical plan for instrumentation on the server thread. */
    public fr.killian.djparties.dj.AutoDjPlanner.Plan autoDjPlan(){return autoDj.currentPlan();}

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
        setChanged();
        broadcast(null);
        operators.clear();
        java.util.Arrays.fill(scratchOwners,null);
        lastActor=null;
        return out;
    }

    private void resetDecks() {
        autoDj.stop(state);autoSet.stop(state);
        for (int i = 0; i < 2; i++) {
            DeckState d = state.deck(i);
            d.trackId = "";
            d.playing = false;
            d.positionMs = 0;
            d.durationMs = 0;
            d.bpm = 0;
            d.loop = false;
            d.scratch=false;d.scratchRate=0;
            d.seekSerial++;
        }
    }

    /** Legacy accessor used by the single-client harness, not an authorization check. */
    public UUID dj(){return operators.keySet().stream().findFirst().orElse(null);}
    public int operatorCount(){return operators.size();}
    public boolean isOperator(UUID player){return operators.containsKey(player);}
    public boolean claim(ServerPlayer player){if(!claim(player.getUUID()))return false;operators.get(player.getUUID()).network=true;return true;}
    public boolean claim(UUID player){
        if(!hasUsb())return false;
        if(operators.containsKey(player))return true;
        if(operators.size()>=MAX_OPERATORS)return false;
        operators.put(player,new Operator());return true;
    }
    public void release(UUID player){
        if(operators.remove(player)==null)return;
        for(int i=0;i<2;i++)if(player.equals(scratchOwners[i])){
            state.deck(i).scratch=false;state.deck(i).scratchRate=0;scratchOwners[i]=null;
        }
        broadcast(null);
    }

    public void setAutoPlay(boolean enabled,int seconds,String playlist,UUID owner){setAutoPlay(enabled,seconds,playlist,owner,false);}
    public void setAutoPlay(boolean enabled, int seconds, String playlist, UUID owner,boolean pro) {
        lastActor=owner;
        autoDj.stop(state);autoSet.stop(state);
        java.util.Arrays.fill(scratchOwners,null);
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
                int ms=Math.max(1,Math.min(30,seconds))*1000;
                if(pro){
                    UUID usb=state.usbId;
                    autoDj.start(state,chosen,ms,t->{try{return DJStorage.usb(usb).readBands(t.id());}catch(LibraryException e){return new byte[0];}});
                }else autoSet.start(state,chosen,ms);
            }
            catch (LibraryException e) { autoDj.stop(state);autoSet.stop(state); }
        }
        broadcast(null);
    }

    /** Reglages recus du DJ : on garde ce qui est plausible et on remplace tout ce que le serveur connait mieux (duree, tempo des pistes). */
    public void applyFromDj(ServerPlayer player,long sequence,MixPatch patch){
        if(applyPatch(player.getUUID(),sequence,patch))broadcast(null);
        else if(isOperator(player.getUUID()))sendStateTo(player);
    }

    /** Internal test/harness entry point: use the same field delta and server validation. */
    public boolean applyState(UUID player,MixState in){
        Operator operator=operators.get(player);if(operator==null)return false;
        in=in.copy();in.usbId=state.usbId;
        return applyPatch(player,operator.sequence+1,MixPatch.between(state,in));
    }

    public boolean applyPatch(UUID player,long sequence,MixPatch patch){
        Operator operator=operators.get(player);
        if(operator==null||sequence<=operator.sequence||sequence<=0)return false;
        operator.sequence=sequence;
        if(state.usbId==null||!state.usbId.equals(patch.values().usbId)||state.autoPlay||patch.empty())return false;
        long nowMs=System.currentTimeMillis();
        if(nowMs-operator.lastApplyMs<40)return false;
        operator.lastApplyMs=nowMs;
        MixState in=state.copy();patch.applyTo(in);
        for(int i=0;i<2;i++){
            int mask=i==0?patch.aMask():patch.bMask();
            DeckState d=in.deck(i),old=state.deck(i),desired=patch.values().deck(i);
            if((mask&MixPatch.LOAD)!=0)scratchOwners[i]=null;
            if((mask&MixPatch.SCRATCH)!=0&&d.trackId.equals(desired.trackId)){
                if(d.scratch)scratchOwners[i]=player;
                else if(scratchOwners[i]!=null&&!scratchOwners[i].equals(player)){
                    d.scratch=old.scratch;d.scratchRate=old.scratchRate;d.positionMs=old.positionMs;
                }else scratchOwners[i]=null;
            }
        }
        lastActor=player;
        in.usbId = state.usbId;
        in.autoPlay = false;in.autoPro=false;in.autoStatus="";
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
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.MixSync(worldPosition,state.copy(),ack(player.getUUID()),operatorCount()));
    }

    private long ack(UUID player){Operator op=operators.get(player);return op==null?0:op.sequence;}
    public void broadcast(ServerPlayer except) {
        if (level == null || level.isClientSide) {
            return;
        }
        refreshSpeakers();
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;
        for (ServerPlayer player : serverLevel.players()) {
            if (player == except) continue;
            if (canHear(player,8) || isOperator(player.getUUID()))
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Packets.MixSync(worldPosition,state.copy(),ack(player.getUUID()),operatorCount()));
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
                    DJStorage.recordPlay(info,worldPosition.toShortString(),lastActor);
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
        if(level instanceof net.minecraft.server.level.ServerLevel sl && !be.operators.isEmpty()){
            for(UUID id:java.util.List.copyOf(be.operators.keySet())){
                ServerPlayer sp=sl.getServer().getPlayerList().getPlayer(id);
                if(be.operators.get(id).network&&(sp==null||!(sp.containerMenu instanceof fr.killian.djparties.menu.TurntableMenu menu)||!menu.pos().equals(pos)||!menu.stillValid(sp)))be.release(id);
            }
        }
        if (!be.state.anyPlaying() && !be.state.autoPlay&&!be.state.a.scratch&&!be.state.b.scratch){
            if(!be.operators.isEmpty()&&++be.ticks%SYNC_PERIOD_TICKS==0)be.broadcast(null);
            return;
        }
        long dt=Math.max(50,Math.min(1000,elapsed));
        boolean ended = false;
        for (int i = 0; i < 2; i++) {
            DeckState d = be.state.deck(i);
            if (!d.playing&&!d.scratch)continue;
            d.positionMs=Math.max(0,d.positionMs+Math.round(dt*(d.scratch?d.scratchRate:d.tempo)));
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
            boolean pro=be.state.autoPro;String phase=be.state.autoStatus;
            if(pro)be.autoDj.tick(be.state,dt);else be.autoSet.tick(be.state,dt);
            be.updateHistory();
            if (ended || ++be.ticks % (pro?2:4) == 0 || !be.state.autoPlay || !phase.equals(be.state.autoStatus)) be.broadcast(null);
            return;
        }
        if (ended) {
            be.broadcast(null);
        } else if (++be.ticks % SYNC_PERIOD_TICKS == 0) {
            be.broadcast(null);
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
