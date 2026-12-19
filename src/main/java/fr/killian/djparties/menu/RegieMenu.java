package fr.killian.djparties.menu;

import fr.killian.djparties.block.entity.RegieConsoleBlockEntity;
import fr.killian.djparties.regie.RegieService;
import fr.killian.djparties.registry.ModMenus;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Menu de la console de regie (sans case). Plusieurs joueurs peuvent l'ouvrir en meme temps : le serveur leur diffuse le meme etat. */
public class RegieMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    private final UUID network;

    public RegieMenu(int id, Inventory inventory, BlockPos pos, UUID network) {
        super(ModMenus.REGIE.get(), id);
        this.pos = pos;
        this.network = network;
    }

    public BlockPos pos() {
        return pos;
    }

    public UUID network() {
        return network;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer sp) {
            RegieService.close(sp, network);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockEntity(pos) instanceof RegieConsoleBlockEntity be && network.equals(be.network())
                && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 100;
    }
}
