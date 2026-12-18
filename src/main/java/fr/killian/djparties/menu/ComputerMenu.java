package fr.killian.djparties.menu;

import fr.killian.djparties.block.entity.ComputerBlockEntity;
import fr.killian.djparties.registry.ModMenus;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Menu de l'ordinateur : sans case, il sert d'identite a la session (quelle cle, quel bloc, quel joueur). */
public class ComputerMenu extends AbstractContainerMenu implements UsbSession {
    private final BlockPos pos;
    private final Player player;

    public ComputerMenu(int id, Inventory inventory, BlockPos pos) {
        super(ModMenus.COMPUTER.get(), id);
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
        return player.level().getBlockEntity(pos) instanceof ComputerBlockEntity c ? c.usbId() : Optional.empty();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockEntity(pos) instanceof ComputerBlockEntity c && c.hasUsb()
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64;
    }
}
