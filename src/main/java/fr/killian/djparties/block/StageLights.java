package fr.killian.djparties.block;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Ce que les lumieres de scene ont en commun : une propriete ON, un clic droit qui les commute, et les outils de la regie. */
public final class StageLights {
    public static final BooleanProperty ON = BooleanProperty.create("on");

    public static boolean isStageLight(BlockState s) {
        return s.getBlock() instanceof StageLightBlock || s.getBlock() instanceof MirrorBallBlock || s.getBlock() instanceof DanceFloorBlock;
    }

    public static boolean isOn(BlockState s) {
        return isStageLight(s) && s.getValue(ON);
    }

    public static BlockState withOn(BlockState s, boolean on) {
        return isStageLight(s) ? s.setValue(ON, on) : s;
    }

    /** Clic droit a la main : allume ou eteint. Marche sans regie. */
    static InteractionResult toggle(BlockState state, Level level, BlockPos pos) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        boolean on = !state.getValue(ON);
        level.setBlock(pos, state.setValue(ON, on), 3);
        level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.BLOCKS, 0.6F, on ? 1.5F : 1.1F);
        return InteractionResult.CONSUME;
    }

    private StageLights() {}
}
