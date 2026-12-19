package fr.killian.djparties.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/** Sol lumineux : un bloc plein dont les dalles changent de couleur (8 motifs) ; en mode « temps » de la regie, de motif a chaque temps. */
public class DanceFloorBlock extends Block {
    public static final int PATTERNS = 8;
    public static final IntegerProperty PATTERN = IntegerProperty.create("pattern", 0, PATTERNS - 1);

    public DanceFloorBlock() {
        super(Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5F, 6.0F).sound(SoundType.GLASS)
                .lightLevel(s -> s.getValue(StageLights.ON) ? 13 : 0));
        registerDefaultState(stateDefinition.any().setValue(StageLights.ON, false).setValue(PATTERN, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(StageLights.ON, PATTERN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && player.isShiftKeyDown() && state.getValue(StageLights.ON)) {
            level.setBlock(pos, state.setValue(PATTERN, (state.getValue(PATTERN) + 1) % PATTERNS), 3);   // majuscule + clic : motif suivant
            return InteractionResult.CONSUME;
        }
        return StageLights.toggle(state, level, pos);
    }
}
