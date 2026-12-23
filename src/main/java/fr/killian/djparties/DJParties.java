package fr.killian.djparties;

import fr.killian.djparties.net.ModNetwork;
import fr.killian.djparties.registry.ModBlockEntities;
import fr.killian.djparties.registry.ModBlocks;
import fr.killian.djparties.registry.ModCreativeTabs;
import fr.killian.djparties.registry.ModItems;
import fr.killian.djparties.registry.ModMenus;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(DJParties.MOD_ID)
public final class DJParties {
    public static final String MOD_ID = "djparties";

    public DJParties() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ModBlocks.BLOCKS.register(bus);
        fr.killian.djparties.registry.ModSounds.SOUNDS.register(bus);
        ModItems.ITEMS.register(bus);
        ModBlockEntities.TYPES.register(bus);
        ModMenus.TYPES.register(bus);
        ModCreativeTabs.TABS.register(bus);
        fr.killian.djparties.light.SLBlocks.init(bus);
        fr.killian.djparties.light.RecipeUnlocker.register(MOD_ID, net.minecraftforge.common.MinecraftForge.EVENT_BUS, 2);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, DJConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,DJClientConfig.SPEC);
        bus.addListener((ModConfigEvent e) -> {
            if (e.getConfig().getSpec() == DJConfig.SPEC) {
                DJConfig.apply();
            }else if(e.getConfig().getSpec()==DJClientConfig.SPEC){DJClientConfig.apply();}
        });
        bus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(ModNetwork::register));
    }
}
