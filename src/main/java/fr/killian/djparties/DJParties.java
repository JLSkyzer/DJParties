package fr.killian.djparties;

import fr.killian.djparties.registry.ModBlocks;
import fr.killian.djparties.registry.ModCreativeTabs;
import fr.killian.djparties.registry.ModItems;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.eventbus.api.IEventBus;

@Mod(DJParties.MOD_ID)
public final class DJParties {
    public static final String MOD_ID = "djparties";

    public DJParties() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ModBlocks.BLOCKS.register(bus);
        ModItems.ITEMS.register(bus);
        ModCreativeTabs.TABS.register(bus);
    }
}
