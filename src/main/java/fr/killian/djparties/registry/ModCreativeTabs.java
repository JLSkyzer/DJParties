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
                    })
                    .build());

    private ModCreativeTabs() {}
}
