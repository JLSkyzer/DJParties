package fr.killian.djparties.block;

import fr.killian.djparties.block.entity.StageFxBlockEntity;
import fr.killian.djparties.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Stroboscope et projecteur : s'allument a la main ou par la regie. Le faisceau du projecteur est dessine cote client. */
public class StageLightBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public enum Kind {
        STROBE(15, RegieShapes.horizontal(3, 0, 3, 13, 7, 13)), SPOT(15, RegieShapes.horizontal(2,0,2,14,12,14)), LASER(8,RegieShapes.horizontal(2,0,2,14,6,14)), LED_PANEL(12,RegieShapes.horizontal(0,0,0,16,16,4));

        final int light;
        final VoxelShape[] shapes;

        Kind(int light, VoxelShape[] shapes) {
            this.light = light;
            this.shapes = shapes;
        }
    }

    public static final net.minecraft.world.level.block.state.properties.IntegerProperty COLOR = net.minecraft.world.level.block.state.properties.IntegerProperty.create("color",0,8);
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty INTENSITY = net.minecraft.world.level.block.state.properties.IntegerProperty.create("intensity",0,3);
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty SPEED = net.minecraft.world.level.block.state.properties.IntegerProperty.create("speed",0,3);
    private final Kind kind;

    public StageLightBlock(Kind kind) {
        super(Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5F, 6.0F).sound(SoundType.METAL).noOcclusion()
                .lightLevel(s -> s.getValue(StageLights.ON) ? kind.light * s.getValue(INTENSITY) / 3 : 0));
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(StageLights.ON, false).setValue(COLOR,0).setValue(INTENSITY,3).setValue(SPEED,1));
    }

    public Kind kind() {
        return kind;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, StageLights.ON, COLOR, INTENSITY, SPEED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return StageLights.toggle(state, level, pos);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return kind != Kind.STROBE ? new StageFxBlockEntity(pos,state) : null;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide && kind != Kind.STROBE && type == ModBlockEntities.STAGE_FX.get()
                ? (lvl, pos, st, be) -> StageFxBlockEntity.clientTick(lvl, pos, st) : null;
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
