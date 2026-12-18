package fr.killian.djparties.item;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Cle USB. Son contenu vit cote serveur, indexe par l'identifiant unique stocke dans l'item.
 * L'identifiant est attribue au premier usage cote serveur (pas a la creation de l'item,
 * pour que les piles de cles vierges restent empilables).
 */
public class UsbStickItem extends Item {
    public static final String TAG_ID = "UsbId";

    public UsbStickItem() {
        super(new Item.Properties().stacksTo(1));
    }

    /** Identifiant de la cle, ou vide si elle est vierge. */
    public static Optional<UUID> getId(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.hasUUID(TAG_ID) ? Optional.of(tag.getUUID(TAG_ID)) : Optional.empty();
    }

    /** Attribue un identifiant si la cle n'en a pas, puis le renvoie. A appeler cote serveur seulement. */
    public static UUID getOrCreateId(ItemStack stack) {
        Optional<UUID> existing = getId(stack);
        if (existing.isPresent()) {
            return existing.get();
        }
        UUID id = UUID.randomUUID();
        stack.getOrCreateTag().putUUID(TAG_ID, id);
        return id;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            getOrCreateId(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        if (getId(stack).isEmpty()) {
            lines.add(Component.translatable("item.djparties.usb_stick.blank"));
        } else if (flag.isAdvanced()) {
            lines.add(Component.literal(getId(stack).get().toString()));
        }
    }
}
