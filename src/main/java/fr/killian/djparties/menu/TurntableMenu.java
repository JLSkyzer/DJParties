package fr.killian.djparties.menu;

import fr.killian.djparties.block.entity.TurntableBlockEntity;
import fr.killian.djparties.registry.ModMenus;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Menu de la platine (sans case) : le DJ tient la platine tant qu'il est ouvert. */
public class TurntableMenu extends AbstractContainerMenu implements UsbSession {
    private final BlockPos pos;
    private final Player player;

    public TurntableMenu(int id, Inventory inventory, BlockPos pos) {
        super(ModMenus.TURNTABLE.get(), id);
        this.pos = pos;
        this.player = inventory.player;
    }

    public BlockPos pos() {
        return pos;
    }

    @Override
    public Optional<UUID> usbId() {
        if (player.level().isClientSide) {
            return Optional.empty();
        }
        return player.level().getBlockEntity(pos) instanceof TurntableBlockEntity t ? t.usbId() : Optional.empty();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide && player.level().getBlockEntity(pos) instanceof TurntableBlockEntity t) {
            t.release(player.getUUID());
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockEntity(pos) instanceof TurntableBlockEntity t && t.hasUsb()
                && (player.level().isClientSide || t.isOperator(player.getUUID()))
                && (!(player instanceof net.minecraft.server.level.ServerPlayer sp)||fr.killian.djparties.block.TurntableBlock.canControl(sp,pos))
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 100;
    }
}
