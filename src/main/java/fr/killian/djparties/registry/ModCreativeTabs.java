package fr.killian.djparties.registry;

import fr.killian.djparties.DJParties;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, DJParties.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN = TABS.register("main", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + DJParties.MOD_ID))
                    .icon(() -> new ItemStack(ModItems.TURNTABLE.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModItems.USB_STICK.get());
                        output.accept(ModItems.COMPUTER.get());
                        output.accept(ModItems.TURNTABLE.get());
                        output.accept(ModItems.REGIE_CONSOLE.get());
                        output.accept(ModItems.REGIE_RACK.get());
                        output.accept(ModItems.LINE_ARRAY.get());
                        output.accept(ModItems.MONITOR.get());
                        output.accept(ModItems.SUBWOOFER.get());
                        output.accept(ModItems.SPEAKER.get());
                        output.accept(ModItems.SMOKE_MACHINE.get());
                        output.accept(ModItems.SPARK_MACHINE.get());
                        output.accept(ModItems.WATER_CANNON.get());
                        output.accept(ModItems.FLAME_THROWER.get());
                        output.accept(ModItems.CONFETTI_CANNON.get());
                        output.accept(ModItems.STROBE.get());
                        output.accept(ModItems.SPOT.get());
                        output.accept(ModItems.LASER.get());output.accept(ModItems.LED_PANEL.get());
                        output.accept(ModItems.MIRROR_BALL.get());
                        output.accept(ModItems.DANCE_FLOOR.get());
                        output.accept(ModItems.LINK_REMOTE.get());
                    })
                    .build());

    /** Les lumieres (issues de Simply Light, MIT) : utilisables seules, sans regie. */
    public static final RegistryObject<CreativeModeTab> LIGHTS = TABS.register("lights", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + DJParties.MOD_ID + ".lights"))
                    .icon(() -> new ItemStack(fr.killian.djparties.light.SLBlocks.ILLUMINANTBLOCK_ON.getItem()))
                    .displayItems((params, output) -> fr.killian.djparties.light.SLBlocks.TAB_ORDER.forEach(block -> output.accept(block.getItem())))
                    .build());

    private ModCreativeTabs() {}
}
