package fr.killian.djparties.client.audio;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.dj.MixState;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Toutes les platines que ce joueur entend. Une session par platine, creee a la reception d'un etat, fermee quand
 * il n'en vient plus (4,5 s), quand le joueur est hors de portee ou quitte le monde. 2 sessions au plus.
 */
@Mod.EventBusSubscriber(modid = DJParties.MOD_ID, value = Dist.CLIENT)
public final class ClientTurntables {
    private static final long EXPIRE_MS = 4500;
    private static final int MAX_SESSIONS = 2;
    private static final Map<BlockPos, MixSession> SESSIONS = new HashMap<>();
    private static net.minecraft.client.multiplayer.ClientLevel activeLevel;

    /** Etat venu du serveur. */
    public static void onSync(BlockPos pos, MixState state) {
        checkLevel();
        MixSession s = SESSIONS.get(pos);
        if (s == null) {
            if (SESSIONS.size() >= MAX_SESSIONS || tooFar(pos, state, 8)) {
                return;
            }
            s = new MixSession(pos, false);
            SESSIONS.put(pos, s);
        }
        s.update(state, true);
    }

    /** Etat du DJ lui-meme (ecran de la platine ouvert) : il se rend sa propre session, sans attendre le serveur. */
    public static MixSession local(BlockPos pos) {
        checkLevel();
        MixSession s = SESSIONS.get(pos);
        if (s == null) {
            s = new MixSession(pos, true);
            SESSIONS.put(pos, s);
        } else if (!s.isLocal()) {
            s.promote();   // on garde la session qui joue deja : pas de coupure
        }
        return s;
    }

    public static void closeAt(BlockPos pos) {
        MixSession s = SESSIONS.remove(pos);
        if (s != null) {
            s.close();
        }
    }

    public static MixSession get(BlockPos pos) {
        return SESSIONS.get(pos);
    }

    public static float nearbyPeak(BlockPos pos) {
        float peak=0;
        for(var s:SESSIONS.values())if(s.pos.distSqr(pos)<128*128)peak=Math.max(peak,s.core().masterPeak());
        return peak;
    }
    public static int sessionCount() {
        return SESSIONS.size();
    }

    public static void closeAll() {
        SESSIONS.values().forEach(MixSession::close);
        SESSIONS.clear();
    }

    private static void checkLevel() {
        var mc = Minecraft.getInstance();
        if (mc == null) return;
        var current = mc.level;
        if (current != activeLevel) {
            closeAll();
            activeLevel = current;
        }
    }

    private static boolean tooFar(BlockPos pos, MixState state, int margin) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return true;
        if (!state.speakers.isEmpty()) return !fr.killian.djparties.dj.SpatialAudio.within(state.speakers, mc.player.getX(),mc.player.getY(),mc.player.getZ(),margin);
        double range = state.radius + margin;
        return mc.player.distanceToSqr(Vec3.atCenterOf(pos)) > range * range;
    }

    /** Attenuation de distance : plein volume a moins de 3 blocs, puis decroissance quadratique jusqu'au rayon choisi par le DJ. */
    public static float distanceGain(double distance, double radius) {
        if (distance <= 3) {
            return 1f;
        }
        if (distance >= radius) {
            return 0f;
        }
        double t = 1 - (distance - 3) / (radius - 3);
        return (float) (t * t);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        checkLevel();
        if (SESSIONS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            closeAll();
            return;
        }
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        float master=mc.options.getSoundSourceVolume(SoundSource.MASTER)*mc.options.getSoundSourceVolume(SoundSource.RECORDS)*fr.killian.djparties.DJClientConfig.volume;
        long now = System.currentTimeMillis();
        Iterator<MixSession> it = SESSIONS.values().iterator();
        while (it.hasNext()) {
            MixSession s = it.next();
            MixState st = s.core().state();
            double distance = ear.distanceTo(Vec3.atCenterOf(s.pos));
            boolean expired = now - s.lastSyncMs() > EXPIRE_MS && !s.isLocal();
            if (expired || !s.isLocal() && tooFar(s.pos, st, 16)) {
                s.close();
                it.remove();
                continue;
            }
            if (st.speakers.isEmpty()) {
                s.setListenerGain(distanceGain(distance, st.radius)*(1-s.occlusion()*0.5f));
                s.core().setSpatial(0,0);
            } else {
                var hearing=fr.killian.djparties.dj.SpatialAudio.hear(st.speakers,ear.x,ear.y,ear.z,mc.gameRenderer.getMainCamera().getYRot());
                s.setListenerGain(hearing.gain()*(1-s.occlusion()*0.5f));
                s.core().setSpatial(hearing.pan(),hearing.bass());
            }
            if(fr.killian.djparties.DJClientConfig.acoustics&&!s.isLocal()&&mc.level.getGameTime()%10==0){
                BlockPos origin=s.pos;
                if(!st.speakers.isEmpty()){
                    var nearest=st.speakers.stream().min(java.util.Comparator.comparingDouble(v->v.distanceSquared(ear.x,ear.y,ear.z))).orElse(null);
                    if(nearest!=null)origin=new BlockPos(nearest.x(),nearest.y(),nearest.z());
                }
                Vec3 end=Vec3.atCenterOf(origin);
                var hit=mc.level.clip(new net.minecraft.world.level.ClipContext(ear,end,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));
                boolean blocked=hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&!hit.getBlockPos().equals(origin);
                int walls=0;
                for(var axis:new Vec3[]{new Vec3(6,0,0),new Vec3(-6,0,0),new Vec3(0,0,6),new Vec3(0,0,-6)}){
                    var h=mc.level.clip(new net.minecraft.world.level.ClipContext(ear,ear.add(axis),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));
                    if(h.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK)walls++;
                }
                s.setRoom(blocked?1:0,walls*0.05f);
            }else if(!fr.killian.djparties.DJClientConfig.acoustics||s.isLocal())s.setRoom(0,0);
            s.setVolume(master);
            s.tick();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        closeAll();
    }

    private ClientTurntables() {}
}
