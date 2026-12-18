package fr.killian.djparties.block;

import fr.killian.djparties.block.entity.ComputerBlockEntity;
import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.menu.ComputerMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

/** Ordinateur : clic droit avec une cle USB pour l'inserer, clic droit pour ouvrir la bibliotheque. */
public class ComputerBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final BooleanProperty USB = BooleanProperty.create("usb");

    public ComputerBlock() {
        super(Properties.of().mapColor(MapColor.METAL).strength(2.0F, 6.0F)
                .sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(USB, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, USB);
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
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ComputerBlockEntity(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof UsbStickItem && !computer.hasUsb()) {
            ItemStack one = held.split(1);
            UsbStickItem.getOrCreateId(one);
            computer.insert(one);
            level.setBlock(pos, state.setValue(USB, true), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.BLOCKS, 0.8F, 1.4F);
            return InteractionResult.CONSUME;
        }
        if (!computer.hasUsb()) {
            player.displayClientMessage(Component.translatable("djparties.computer.no_usb"), true);
            return InteractionResult.CONSUME;
        }
        NetworkHooks.openScreen((ServerPlayer) player,
                new SimpleMenuProvider((id, inv, p) -> new ComputerMenu(id, inv, pos),
                        Component.translatable("block.djparties.computer")), pos);
        return InteractionResult.CONSUME;
    }

    /** Rend la cle au joueur (ou la lache au sol) et ferme ce qui la lisait. */
    public static void ejectTo(Level level, BlockPos pos, Player player) {
        if (level.getBlockEntity(pos) instanceof ComputerBlockEntity computer && computer.hasUsb()) {
            ItemStack usb = computer.eject();
            BlockState state = level.getBlockState(pos);
            if (state.hasProperty(USB)) {
                level.setBlock(pos, state.setValue(USB, false), Block.UPDATE_ALL);
            }
            if (!player.getInventory().add(usb)) {
                player.drop(usb, false);
            }
            level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.get(), SoundSource.BLOCKS, 0.8F, 0.9F);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ComputerBlockEntity computer
                && computer.hasUsb()) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), computer.eject());
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
