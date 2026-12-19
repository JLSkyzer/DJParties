package fr.killian.djparties.item;

import fr.killian.djparties.block.RegieConsoleBlock;
import fr.killian.djparties.block.entity.RegieConsoleBlockEntity;
import fr.killian.djparties.regie.Network;
import fr.killian.djparties.regie.RegieService;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Telecommande de liaison. Clic sur une console : elle retient cette regie. Clic sur une machine, une lumiere, un rack ou une platine :
 * l'appareil est lie sans fil a la regie (un second clic le delie). La liaison est enregistree cote serveur, la telecommande ne garde
 * que l'identifiant de la regie.
 */
public class LinkRemoteItem extends Item {
    public LinkRemoteItem() {
        super(new Item.Properties().stacksTo(1));
    }

    public static UUID boundNetwork(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.hasUUID("Network") ? t.getUUID("Network") : null;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return boundNetwork(stack) != null;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!(ctx.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        BlockPos pos = ctx.getClickedPos();
        BlockState state = level.getBlockState(pos);
        ItemStack stack = ctx.getItemInHand();
        if (state.getBlock() instanceof RegieConsoleBlock) {
            BlockPos main = RegieConsoleBlock.mainPos(state, pos);
            if (level.getBlockEntity(main) instanceof RegieConsoleBlockEntity be && be.network() != null) {
                Network n = RegieService.get(player.server, be.network());
                if (n == null || !RegieService.canControl(player, n)) {
                    player.displayClientMessage(Component.translatable("djparties.regie.not_allowed", n == null ? "?" : n.ownerName), true);
                    return InteractionResult.CONSUME;
                }
                stack.getOrCreateTag().putUUID("Network", n.id);
                player.displayClientMessage(Component.translatable("djparties.remote.bound", n.name), true);
            }
            return InteractionResult.CONSUME;
        }
        UUID id = boundNetwork(stack);
        Network n = id == null ? null : RegieService.get(player.server, id);
        if (n == null) {
            player.displayClientMessage(Component.translatable(id == null ? "djparties.remote.unbound" : "djparties.remote.gone"), true);
            return InteractionResult.CONSUME;
        }
        RegieService.LinkResult r = RegieService.toggleLink(player.server, player, n, level, pos);
        player.displayClientMessage(Component.translatable("djparties.remote.result." + r.name().toLowerCase(), n.name,
                RegieService.rangeFor(n)), true);
        return InteractionResult.CONSUME;
    }
}
