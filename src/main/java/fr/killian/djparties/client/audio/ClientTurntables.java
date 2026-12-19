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

    /** Etat venu du serveur. */
    public static void onSync(BlockPos pos, MixState state) {
        MixSession s = SESSIONS.get(pos);
        if (s == null) {
            if (SESSIONS.size() >= MAX_SESSIONS || tooFar(pos, state.radius + 8)) {
                return;
            }
            s = new MixSession(pos, false);
            SESSIONS.put(pos, s);
        }
        s.update(state, true);
    }

    /** Etat du DJ lui-meme (ecran de la platine ouvert) : il se rend sa propre session, sans attendre le serveur. */
    public static MixSession local(BlockPos pos) {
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

    public static int sessionCount() {
        return SESSIONS.size();
    }

    public static void closeAll() {
        SESSIONS.values().forEach(MixSession::close);
        SESSIONS.clear();
    }

    private static boolean tooFar(BlockPos pos, double range) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null || mc.player.distanceToSqr(Vec3.atCenterOf(pos)) > range * range;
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
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            closeAll();
            return;
        }
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        float master = mc.options.getSoundSourceVolume(SoundSource.MASTER) * mc.options.getSoundSourceVolume(SoundSource.RECORDS);
        long now = System.currentTimeMillis();
        Iterator<MixSession> it = SESSIONS.values().iterator();
        while (it.hasNext()) {
            MixSession s = it.next();
            MixState st = s.core().state();
            double distance = ear.distanceTo(Vec3.atCenterOf(s.pos));
            boolean expired = now - s.lastSyncMs() > EXPIRE_MS && !s.isLocal();
            if (expired || distance > st.radius + 16) {
                s.close();
                it.remove();
                continue;
            }
            s.setListenerGain(distanceGain(distance, st.radius));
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
