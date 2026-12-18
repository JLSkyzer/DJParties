package fr.killian.djparties.block;

import fr.killian.djparties.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Platine de DJ : deux blocs cote a cote (32 x 16 unites). La moitie MAIN (a gauche, vue du DJ) porte la logique ;
 * la moitie EXT (a droite) n'est qu'un prolongement. Casser l'une retire l'autre.
 */
public class TurntableBlock extends HorizontalDirectionalBlock {
    public enum Part implements StringRepresentable {
        MAIN("main"), EXT("ext");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 7, 16);

    public TurntableBlock() {
        super(Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.0F, 6.0F)
                .sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.MAIN));
    }

    /** Direction qui mene de la moitie donnee a l'autre : EXT est a droite du DJ, donc a gauche de la face avant. */
    public static Direction towardsOther(BlockState state) {
        Direction facing = state.getValue(FACING);
        return state.getValue(PART) == Part.MAIN ? facing.getCounterClockWise() : facing.getClockWise();
    }

    /** Position de la moitie MAIN (celle qui porte la logique) quelle que soit la moitie touchee. */
    public static BlockPos mainPos(BlockState state, BlockPos pos) {
        return state.getValue(PART) == Part.MAIN ? pos : pos.relative(towardsOther(state));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos other = context.getClickedPos().relative(facing.getCounterClockWise());
        if (!context.getLevel().getBlockState(other).canBeReplaced(context)
                || !context.getLevel().getWorldBorder().isWithinBounds(other)) {
            return null;
        }
        return defaultBlockState().setValue(FACING, facing).setValue(PART, Part.MAIN);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) {
            level.setBlock(pos.relative(towardsOther(state)), state.setValue(PART, Part.EXT), Block.UPDATE_ALL);
        }
    }

    /** Si l'autre moitie disparait, celle-ci disparait aussi (sans rien lacher : une seule platine rendue). */
    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos neighborPos) {
        if (direction == towardsOther(state)) {
            boolean intact = neighbor.is(this) && neighbor.getValue(FACING) == state.getValue(FACING)
                    && neighbor.getValue(PART) != state.getValue(PART);
            if (!intact) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    /** La moitie EXT n'a pas de table de butin (sinon une explosion en rendrait deux) : c'est elle qui rend l'objet quand on la casse. */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && state.getValue(PART) == Part.EXT && !player.isCreative()
                && player.hasCorrectToolForDrops(state)) {
            Block.popResource(level, pos, new ItemStack(ModItems.TURNTABLE.get()));
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
