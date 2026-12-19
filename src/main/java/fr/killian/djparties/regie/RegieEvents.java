package fr.killian.djparties.regie;

import fr.killian.djparties.DJParties;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DJParties.MOD_ID)
public final class RegieEvents {
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.END) {
            RegieService.onTick(e.getServer());
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        RegieService.reset();
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.containerMenu instanceof fr.killian.djparties.menu.RegieMenu m) {
            RegieService.close(p, m.network());
        }
    }

    private RegieEvents() {}
}
