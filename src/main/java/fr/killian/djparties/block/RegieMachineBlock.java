package fr.killian.djparties.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Machine de la regie (fumee, spark, lance-eau, lance-feu, lance-confettis) : un bloc, pose au sol, l'avant (la buse) vers
 * le joueur qui la pose le dos tourne. Les modeles sont dessines face au nord.
 */
public class RegieMachineBlock extends HorizontalDirectionalBlock {
    public enum Kind {
        SMOKE(2.3, 0, 2.8, 13.7, 13.0, 14.2),
        SPARK(2.5, 0, 2.5, 13.5, 16.0, 13.5),
        WATER(3.0, 0, 0.0, 13.0, 12.0, 15.0),
        FLAME(3.0, 0, 0.0, 13.0, 12.0, 15.2),
        CONFETTI(3.0, 0, 0.0, 13.0, 12.0, 15.0);

        final VoxelShape[] shapes;

        Kind(double x1, double y1, double z1, double x2, double y2, double z2) {
            shapes = RegieShapes.horizontal(x1, y1, z1, x2, y2, z2);
        }
    }

    private final Kind kind;

    public RegieMachineBlock(Kind kind) {
        super(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F, 6.0F).sound(SoundType.METAL)
                .requiresCorrectToolForDrops().noOcclusion());
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public Kind kind() {
        return kind;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return kind.shapes[state.getValue(FACING).get2DDataValue()];
    }
}
