package fr.killian.djparties.block.entity;

import fr.killian.djparties.block.MirrorBallBlock;
import fr.killian.djparties.block.StageLightBlock;
import fr.killian.djparties.block.StageLights;
import fr.killian.djparties.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Effets visuels d'un projecteur ou d'une boule a facettes : rien n'est sauvegarde ni envoye, le client dessine tout
 * (le serveur n'a aucun cout). Le faisceau du projecteur balaie la salle ; la boule lance des eclats colores autour d'elle.
 */
public class StageFxBlockEntity extends BlockEntity {
    public StageFxBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STAGE_FX.get(), pos, state);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state) {
        if (!state.getValue(StageLights.ON)) {
            return;
        }
        long t = level.getGameTime();
        RandomSource rnd = level.random;
        if (state.getBlock() instanceof StageLightBlock) {
            if (t % 2 == 0) {
                beam(level, pos, state, t);
            }
        } else if (state.getBlock() instanceof MirrorBallBlock && t % 2 == 0) {
            sparkles(level, pos, rnd, t);
        }
    }

    private static Vector3f hue(double h) {
        float r = (float) Mth.clamp(Math.abs(((h * 6) % 6) - 3) - 1, 0, 1);
        float g = (float) Mth.clamp(2 - Math.abs(((h * 6 + 2) % 6) - 3), 0, 1);
        float b = (float) Mth.clamp(2 - Math.abs(((h * 6 + 4) % 6) - 3), 0, 1);
        return new Vector3f(r, g, b);
    }

    private static void beam(Level level, BlockPos pos, BlockState state, long t) {
        double phase = (pos.getX() * 31 + pos.getZ() * 17) % 100 / 15.0;
        double face = Math.toRadians(state.getValue(HorizontalDirectionalBlock.FACING).toYRot());
        double az = face + Math.sin(t * 0.06 + phase) * 1.1;
        double tilt = 0.45 + 0.3 * Math.sin(t * 0.045 + phase * 1.7);          // ecart a la verticale, en radians
        Vec3 dir = new Vec3(Math.sin(tilt) * Math.cos(az), -Math.cos(tilt), Math.sin(tilt) * Math.sin(az));
        Vec3 from = new Vec3(pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5);
        Vec3 to = from.add(dir.scale(16));
        HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        double length = hit.getType() == HitResult.Type.MISS ? 16 : hit.getLocation().distanceTo(from);
        DustParticleOptions dust = new DustParticleOptions(hue((t * 0.004 + phase) % 1.0), 1.0F);
        for (double d = 0.8; d < length; d += 0.9) {
            Vec3 p = from.add(dir.scale(d));
            level.addParticle(dust, p.x, p.y, p.z, 0, 0, 0);
        }
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 e = hit.getLocation();
            level.addParticle(new DustParticleOptions(hue((t * 0.004 + phase) % 1.0), 2.0F), e.x, e.y + 0.05, e.z, 0, 0, 0);
        }
    }

    private static void sparkles(Level level, BlockPos pos, RandomSource rnd, long t) {
        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
        for (int i = 0; i < 5; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = 1.5 + rnd.nextDouble() * 3.0, h = (rnd.nextDouble() - 0.7) * 3.0;
            DustParticleOptions dust = new DustParticleOptions(i % 2 == 0 ? new Vector3f(1, 1, 1) : hue(rnd.nextDouble()), 0.7F);
            level.addParticle(dust, cx + Math.cos(a) * r, cy + h, cz + Math.sin(a) * r, 0, 0.01, 0);
        }
        if (rnd.nextInt(3) == 0) {
            double a = rnd.nextDouble() * Math.PI * 2;
            level.addParticle(ParticleTypes.END_ROD, cx + Math.cos(a) * 2.5, cy + rnd.nextDouble() - 0.5, cz + Math.sin(a) * 2.5, 0, 0, 0);
        }
    }
}
