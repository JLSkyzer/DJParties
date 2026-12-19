package fr.killian.djparties.registry;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.menu.ComputerMenu;
import fr.killian.djparties.menu.TurntableMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, DJParties.MOD_ID);

    public static final RegistryObject<MenuType<ComputerMenu>> COMPUTER = TYPES.register("computer",
            () -> IForgeMenuType.create((id, inventory, buf) -> new ComputerMenu(id, inventory, buf.readBlockPos())));

    public static final RegistryObject<MenuType<TurntableMenu>> TURNTABLE = TYPES.register("turntable",
            () -> IForgeMenuType.create((id, inventory, buf) -> new TurntableMenu(id, inventory, buf.readBlockPos())));

    public static final RegistryObject<MenuType<fr.killian.djparties.menu.RegieMenu>> REGIE = TYPES.register("regie",
            () -> IForgeMenuType.create((id, inventory, buf) -> new fr.killian.djparties.menu.RegieMenu(id, inventory, buf.readBlockPos(), buf.readUUID())));

    private ModMenus() {}
}
