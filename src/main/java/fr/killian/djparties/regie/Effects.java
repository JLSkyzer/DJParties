package fr.killian.djparties.regie;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/**
 * Ce que chaque machine envoie quand elle fonctionne : des particules et des sons, rien d'autre. Aucun bloc n'est jamais pose, casse
 * ni enflamme ; le lance-feu ne brule les creatures que si la configuration le demande. Les machines sont illimitees (pas de consommable).
 * Une machine est dessinee face au nord : sa buse est du cote de son orientation.
 */
public final class Effects {
    /** Duree d'une impulsion (mode « temps »), en ticks. */
    public static int pulseTicks(DeviceType t) {
        return switch (t) {
            case SMOKE -> 12;
            case SPARK -> 10;
            case WATER -> 10;
            case FLAME -> 8;
            case CONFETTI -> 12;
            default -> 1;
        };
    }

    /** Un effet envoie ses particules tous les n ticks. */
    public static int period(DeviceType t) {
        return switch (t) {
            case SMOKE, SPARK -> 2;
            case CONFETTI -> 12;
            default -> 1;
        };
    }

    public static void emit(ServerLevel level, BlockPos pos, BlockState state, DeviceType type, long tick) {
        if (tick % period(type) != 0) {
            return;
        }
        Direction f = state.hasProperty(HorizontalDirectionalBlock.FACING) ? state.getValue(HorizontalDirectionalBlock.FACING) : Direction.NORTH;
        double fx = f.getStepX(), fz = f.getStepZ();
        double cx = pos.getX() + 0.5, cy = pos.getY(), cz = pos.getZ() + 0.5;
        RandomSource r = level.random;
        switch (type) {
            case SMOKE -> {
                for (int i = 0; i < 3; i++) {
                    jet(level, ParticleTypes.CLOUD, cx + fx * 0.5, cy + 0.3, cz + fz * 0.5, fx * 0.22 + spread(r, 0.05), 0.05 + r.nextDouble() * 0.03, fz * 0.22 + spread(r, 0.05));
                }
                jet(level, ParticleTypes.LARGE_SMOKE, cx + fx * 0.5, cy + 0.3, cz + fz * 0.5, fx * 0.12, 0.04, fz * 0.12);
                if (tick % 10 == 0) {
                    sound(level,pos,fr.killian.djparties.registry.ModSounds.SMOKE.get(),0.45f,1f);
                }
            }
            case SPARK -> {
                for (int i = 0; i < 6; i++) {
                    jet(level, ParticleTypes.ELECTRIC_SPARK, cx + spread(r, 0.08), cy + 0.85, cz + spread(r, 0.08), spread(r, 0.12), 0.25 + r.nextDouble() * 0.2, spread(r, 0.12));
                }
                for (int i = 0; i < 3; i++) {
                    jet(level, ParticleTypes.FIREWORK, cx + spread(r, 0.08), cy + 0.85, cz + spread(r, 0.08), spread(r, 0.16), 0.28 + r.nextDouble() * 0.2, spread(r, 0.16));
                }
                if (tick % 10 == 0) {
                    sound(level,pos,fr.killian.djparties.registry.ModSounds.SPARK.get(),0.45f,1f);
                }
            }
            case WATER -> {
                for (int i = 0; i < 6; i++) {
                    jet(level, ParticleTypes.SPLASH, cx + fx * 0.5, cy + 0.45, cz + fz * 0.5, fx * 0.55 + spread(r, 0.03), 0.38 + spread(r, 0.04), fz * 0.55 + spread(r, 0.03));
                }
                jet(level, ParticleTypes.FALLING_WATER, cx + fx * 0.5, cy + 0.45, cz + fz * 0.5, fx * 0.5, 0.3, fz * 0.5);
                if (tick % 8 == 0) {
                    sound(level,pos,fr.killian.djparties.registry.ModSounds.WATER.get(),0.55f,1f);
                }
            }
            case FLAME -> {
                for (int i = 0; i < 5; i++) {
                    jet(level, ParticleTypes.FLAME, cx + fx * 0.5, cy + 0.4, cz + fz * 0.5, fx * 0.32 + spread(r, 0.04), 0.1 + spread(r, 0.03), fz * 0.32 + spread(r, 0.04));
                }
                jet(level, ParticleTypes.SMOKE, cx + fx * 0.7, cy + 0.5, cz + fz * 0.7, fx * 0.15, 0.06, fz * 0.15);
                if (tick % 6 == 0) {
                    sound(level,pos,fr.killian.djparties.registry.ModSounds.FLAME.get(),0.65f,1f);
                }
                if (RegieSettings.flameHurts && tick % 10 == 0) {
                    AABB zone = new AABB(cx + fx * 2.0 - 1.2, cy - 0.2, cz + fz * 2.0 - 1.2, cx + fx * 2.0 + 1.2, cy + 1.8, cz + fz * 2.0 + 1.2);
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, zone)) {
                        e.setSecondsOnFire(2);
                    }
                }
            }
            case CONFETTI -> {
                for (int i = 0; i < 26; i++) {
                    Vector3f color = new Vector3f(0.3F + r.nextFloat() * 0.7F, 0.3F + r.nextFloat() * 0.7F, 0.3F + r.nextFloat() * 0.7F);
                    int pick = r.nextInt(4);
                    if (pick == 0) {
                        color = new Vector3f(1.0F, 0.85F, 0.1F);
                    } else if (pick == 1) {
                        color = new Vector3f(0.2F, 0.7F, 1.0F);
                    } else if (pick == 2) {
                        color = new Vector3f(1.0F, 0.2F, 0.6F);
                    }
                    jet(level, new DustParticleOptions(color, 1.3F + r.nextFloat() * 0.5F), cx + fx * 0.4, cy + 0.75, cz + fz * 0.4,
                            fx * 0.2 + spread(r, 0.18), 0.45 + r.nextDouble() * 0.3, fz * 0.2 + spread(r, 0.18));
                }
                sound(level,pos,fr.killian.djparties.registry.ModSounds.CONFETTI.get(),0.65f,1f);
            }
            default -> {}
        }
    }

    private static double spread(RandomSource r, double amount) {
        return (r.nextDouble() - 0.5) * 2 * amount;
    }

    /** Une particule avec une vitesse (compte nul : le client lit les trois composantes comme une vitesse). */
    private static void jet(ServerLevel level, ParticleOptions p, double x, double y, double z, double vx, double vy, double vz) {
        level.sendParticles(p, x, y, z, 0, vx, vy, vz, 1.0);
    }

    private static void sound(ServerLevel level, BlockPos pos, SoundEvent e, float volume, float pitch) {
        level.playSound(null, pos, e, SoundSource.BLOCKS, volume, pitch);
    }

    private Effects() {}
}
