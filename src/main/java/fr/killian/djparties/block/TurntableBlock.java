package fr.killian.djparties.block;

import fr.killian.djparties.block.entity.TurntableBlockEntity;
import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.menu.TurntableMenu;
import fr.killian.djparties.registry.ModBlockEntities;
import fr.killian.djparties.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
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
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Platine de DJ : deux blocs cote a cote (32 x 16 unites). La moitie MAIN (a gauche, vue du DJ) porte la logique ;
 * la moitie EXT (a droite) n'est qu'un prolongement. Casser l'une retire l'autre.
 */
public class TurntableBlock extends HorizontalDirectionalBlock implements EntityBlock {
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

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.MAIN ? new TurntableBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || state.getValue(PART) != Part.MAIN || type != ModBlockEntities.TURNTABLE.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> TurntableBlockEntity.serverTick(lvl, pos, st, (TurntableBlockEntity) be);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockPos main = mainPos(state, pos);
        if (!(level.getBlockEntity(main) instanceof TurntableBlockEntity turntable)) {
            return InteractionResult.PASS;
        }
        if(player instanceof ServerPlayer sp && !canControl(sp,main)){
            player.displayClientMessage(Component.translatable("djparties.turntable.no_access"),true);
            return InteractionResult.CONSUME;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof UsbStickItem && !turntable.hasUsb()) {
            ItemStack one = held.split(1);
            UsbStickItem.getOrCreateId(one);
            turntable.insert(one);
            level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.BLOCKS, 0.8F, 1.4F);
            return InteractionResult.CONSUME;
        }
        if (!turntable.hasUsb()) {
            player.displayClientMessage(Component.translatable("djparties.turntable.no_usb"), true);
            return InteractionResult.CONSUME;
        }
        if (!turntable.claim((ServerPlayer)player)) {
            player.displayClientMessage(Component.translatable("djparties.turntable.busy"), true);
            return InteractionResult.CONSUME;
        }
        NetworkHooks.openScreen((ServerPlayer) player,
                new SimpleMenuProvider((id, inv, p) -> new TurntableMenu(id, inv, main),
                        Component.translatable("block.djparties.turntable")), main);
        turntable.broadcast(null);
        return InteractionResult.CONSUME;
    }

    /** The same linked-regie access is checked when opening and for every later server action. */
    public static boolean canControl(ServerPlayer player,BlockPos main){
        String dim=player.level().dimension().location().toString();
        for(var n:fr.killian.djparties.regie.RegieData.get(player.server).networks.values())
            if(n.findAt(dim,main)!=null&&!fr.killian.djparties.regie.RegieService.canControl(player,n))return false;
        return true;
    }

    /** Rend la cle au joueur depuis l'ecran de la platine. */
    public static void ejectTo(Level level, BlockPos main, Player player) {
        if (level.getBlockEntity(main) instanceof TurntableBlockEntity turntable && turntable.hasUsb() && turntable.isOperator(player.getUUID()) && (!(player instanceof ServerPlayer sp)||canControl(sp,main))) {
            ItemStack usb = turntable.eject();
            if (!player.getInventory().add(usb)) {
                player.drop(usb, false);
            }
            level.playSound(null, main, SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.BLOCKS, 0.8F, 0.9F);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!level.isClientSide && !state.is(newState.getBlock()) && state.getValue(PART) == Part.MAIN
                && level.getBlockEntity(pos) instanceof TurntableBlockEntity turntable && turntable.hasUsb()) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), turntable.eject());
        }
        super.onRemove(state, level, pos, newState, moved);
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
        if (!level.isClientSide && state.getValue(PART) == Part.EXT) {
            BlockPos main=mainPos(state,pos);
            BlockState other=level.getBlockState(main);
            if(other.is(this)&&other.getValue(PART)==Part.MAIN&&other.getValue(FACING)==state.getValue(FACING)){
                // Remove MAIN explicitly. updateShape used to destroy it with its normal loot in addition
                // to the manual EXT drop. Keep the USB ejection on MAIN, but suppress its block loot.
                level.setBlock(main,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL|Block.UPDATE_SUPPRESS_DROPS|Block.UPDATE_KNOWN_SHAPE);
                if(!player.isCreative()&&player.hasCorrectToolForDrops(state))
                    Block.popResource(level,pos,new ItemStack(ModItems.TURNTABLE.get()));
            }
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
