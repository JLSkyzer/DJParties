package fr.killian.djparties.block;

import fr.killian.djparties.block.entity.RegieConsoleBlockEntity;
import fr.killian.djparties.menu.RegieMenu;
import fr.killian.djparties.regie.Network;
import fr.killian.djparties.regie.RegieService;
import fr.killian.djparties.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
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
import java.util.UUID;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Console de regie (l'« ordinateur de bord ») : deux blocs cote a cote comme la platine. MAIN (a gauche, vue de l'operateur) :
 * ecran et clavier ; EXT (a droite) : controleur. Casser l'une retire l'autre.
 */
public class RegieConsoleBlock extends HorizontalDirectionalBlock implements EntityBlock {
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
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);

    public RegieConsoleBlock() {
        super(Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.0F, 6.0F)
                .sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.MAIN));
    }

    /** Direction qui mene de la moitie donnee a l'autre : EXT est a droite de l'operateur, donc a gauche de la face avant. */
    public static Direction towardsOther(BlockState state) {
        Direction facing = state.getValue(FACING);
        return state.getValue(PART) == Part.MAIN ? facing.getCounterClockWise() : facing.getClockWise();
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
            if (placer instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof RegieConsoleBlockEntity be) {
                Network n = RegieService.create(level.getServer(), sp, level, pos);
                be.setNetwork(n.id);
            }
        }
    }

    public static BlockPos mainPos(BlockState state, BlockPos pos) {
        return state.getValue(PART) == Part.MAIN ? pos : pos.relative(towardsOther(state));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.MAIN ? new RegieConsoleBlockEntity(pos, state) : null;
    }

    /** Un clic droit ouvre la regie ; la liaison d'un appareil passe par la telecommande de liaison. */
    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).getItem() instanceof fr.killian.djparties.item.LinkRemoteItem) {
            return InteractionResult.PASS;   // la telecommande traite elle-meme le clic
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos main = mainPos(state, pos);
        if (!(level.getBlockEntity(main) instanceof RegieConsoleBlockEntity be) || be.network() == null) {
            return InteractionResult.PASS;
        }
        ServerPlayer sp = (ServerPlayer) player;
        Network n = RegieService.get(sp.server, be.network());
        if (n == null) {
            // la regie n'existe plus (monde restaure ?) : on en refait une au nom de ce joueur
            n = RegieService.create(sp.server, sp, level, main);
            be.setNetwork(n.id);
        }
        if (!RegieService.canControl(sp, n)) {
            sp.displayClientMessage(Component.translatable("djparties.regie.not_allowed", n.ownerName), true);
            return InteractionResult.CONSUME;
        }
        UUID id = n.id;
        NetworkHooks.openScreen(sp, new SimpleMenuProvider((cid, inv, p) -> new RegieMenu(cid, inv, main, id),
                Component.translatable("block.djparties.regie_console")), buf -> {
            buf.writeBlockPos(main);
            buf.writeUUID(id);
        });
        RegieService.open(sp.server, sp, id);
        return InteractionResult.CONSUME;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && state.getValue(PART) == Part.MAIN && !level.isClientSide
                && level.getBlockEntity(pos) instanceof RegieConsoleBlockEntity be && be.network() != null) {
            RegieService.delete(level.getServer(), be.network());
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    /** Si l'autre moitie disparait, celle-ci disparait aussi. */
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

    /** La moitie EXT n'a pas de table de butin : c'est elle qui rend l'objet quand on la casse en survie. */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && state.getValue(PART) == Part.EXT && !player.isCreative()
                && player.hasCorrectToolForDrops(state)) {
            Block.popResource(level, pos, new ItemStack(ModItems.REGIE_CONSOLE.get()));
        }
        super.playerWillDestroy(level, pos, state, player);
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
        return SHAPE;
    }
}
