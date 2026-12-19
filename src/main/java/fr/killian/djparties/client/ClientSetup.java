package fr.killian.djparties.client;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.client.ui.ComputerScreen;
import fr.killian.djparties.registry.ModMenus;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = DJParties.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(ModMenus.COMPUTER.get(), ComputerScreen::new);
            MenuScreens.register(ModMenus.TURNTABLE.get(), fr.killian.djparties.client.ui.TurntableScreen::new);
            MenuScreens.register(ModMenus.REGIE.get(), fr.killian.djparties.client.ui.RegieScreen::new);
            AudioCache.prune();
        });
    }

    private ClientSetup() {}
}
