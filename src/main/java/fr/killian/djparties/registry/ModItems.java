package fr.killian.djparties.registry;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.item.UsbStickItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, DJParties.MOD_ID);

    public static final RegistryObject<Item> USB_STICK = ITEMS.register("usb_stick", UsbStickItem::new);
    public static final RegistryObject<Item> TURNTABLE =
            ITEMS.register("turntable", () -> new BlockItem(ModBlocks.TURNTABLE.get(), new Item.Properties()));
    public static final RegistryObject<Item> COMPUTER =
            ITEMS.register("computer", () -> new BlockItem(ModBlocks.COMPUTER.get(), new Item.Properties()));

    private ModItems() {}
}
