package fr.killian.djparties.registry;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.menu.ComputerMenu;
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

    private ModMenus() {}
}
