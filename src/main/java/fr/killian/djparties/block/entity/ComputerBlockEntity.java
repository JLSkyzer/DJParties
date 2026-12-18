package fr.killian.djparties.block.entity;

import fr.killian.djparties.item.UsbStickItem;
import fr.killian.djparties.registry.ModBlockEntities;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Ordinateur : garde la cle USB inseree. Le contenu de la cle n'est PAS ici, il est dans le monde (voir DJStorage). */
public class ComputerBlockEntity extends BlockEntity {
    private ItemStack usb = ItemStack.EMPTY;

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMPUTER.get(), pos, state);
    }

    public boolean hasUsb() {
        return !usb.isEmpty();
    }

    public Optional<UUID> usbId() {
        return usb.isEmpty() ? Optional.empty() : UsbStickItem.getId(usb);
    }

    public void insert(ItemStack stack) {
        usb = stack;
        setChanged();
    }

    /** Retire la cle et la rend. */
    public ItemStack eject() {
        ItemStack out = usb;
        usb = ItemStack.EMPTY;
        setChanged();
        return out;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (!usb.isEmpty()) {
            tag.put("Usb", usb.save(new CompoundTag()));
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        usb = tag.contains("Usb") ? ItemStack.of(tag.getCompound("Usb")) : ItemStack.EMPTY;
    }
}
