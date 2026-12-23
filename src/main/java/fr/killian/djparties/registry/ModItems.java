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

    public static final RegistryObject<Item> REGIE_CONSOLE =
            ITEMS.register("regie_console", () -> new BlockItem(ModBlocks.REGIE_CONSOLE.get(), new Item.Properties()));
    public static final RegistryObject<Item> REGIE_RACK =
            ITEMS.register("regie_rack", () -> new BlockItem(ModBlocks.REGIE_RACK.get(), new Item.Properties()));
    public static final RegistryObject<Item> SMOKE_MACHINE =
            ITEMS.register("smoke_machine", () -> new BlockItem(ModBlocks.SMOKE_MACHINE.get(), new Item.Properties()));
    public static final RegistryObject<Item> SPARK_MACHINE =
            ITEMS.register("spark_machine", () -> new BlockItem(ModBlocks.SPARK_MACHINE.get(), new Item.Properties()));
    public static final RegistryObject<Item> WATER_CANNON =
            ITEMS.register("water_cannon", () -> new BlockItem(ModBlocks.WATER_CANNON.get(), new Item.Properties()));
    public static final RegistryObject<Item> FLAME_THROWER =
            ITEMS.register("flame_thrower", () -> new BlockItem(ModBlocks.FLAME_THROWER.get(), new Item.Properties()));
    public static final RegistryObject<Item> CONFETTI_CANNON =
            ITEMS.register("confetti_cannon", () -> new BlockItem(ModBlocks.CONFETTI_CANNON.get(), new Item.Properties()));

    public static final RegistryObject<Item> STROBE =
            ITEMS.register("stage_strobe", () -> new BlockItem(ModBlocks.STROBE.get(), new Item.Properties()));
    public static final RegistryObject<Item> SPOT =
            ITEMS.register("stage_spot", () -> new BlockItem(ModBlocks.SPOT.get(), new Item.Properties()));
    public static final RegistryObject<Item> MIRROR_BALL =
            ITEMS.register("mirror_ball", () -> new BlockItem(ModBlocks.MIRROR_BALL.get(), new Item.Properties()));
    public static final RegistryObject<Item> DANCE_FLOOR =
            ITEMS.register("dance_floor", () -> new BlockItem(ModBlocks.DANCE_FLOOR.get(), new Item.Properties()));
    public static final RegistryObject<Item> LINK_REMOTE = ITEMS.register("link_remote", fr.killian.djparties.item.LinkRemoteItem::new);

    public static final RegistryObject<Item> SPEAKER = ITEMS.register("speaker", () -> new BlockItem(ModBlocks.SPEAKER.get(), new Item.Properties()));
    public static final RegistryObject<Item> SUBWOOFER = ITEMS.register("subwoofer", () -> new BlockItem(ModBlocks.SUBWOOFER.get(), new Item.Properties()));
    public static final RegistryObject<Item> MONITOR = ITEMS.register("monitor", () -> new BlockItem(ModBlocks.MONITOR.get(), new Item.Properties()));
    public static final RegistryObject<Item> LINE_ARRAY = ITEMS.register("line_array", () -> new BlockItem(ModBlocks.LINE_ARRAY.get(), new Item.Properties()));
    public static final RegistryObject<Item> LASER=ITEMS.register("stage_laser",()->new BlockItem(ModBlocks.LASER.get(),new Item.Properties()));
    public static final RegistryObject<Item> LED_PANEL=ITEMS.register("led_panel",()->new BlockItem(ModBlocks.LED_PANEL.get(),new Item.Properties()));
    private ModItems() {}
}
