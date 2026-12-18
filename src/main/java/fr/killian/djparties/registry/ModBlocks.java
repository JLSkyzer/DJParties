package fr.killian.djparties.registry;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.block.ComputerBlock;
import fr.killian.djparties.block.TurntableBlock;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, DJParties.MOD_ID);

    public static final RegistryObject<Block> TURNTABLE = BLOCKS.register("turntable", TurntableBlock::new);
    public static final RegistryObject<Block> COMPUTER = BLOCKS.register("computer", ComputerBlock::new);

    private ModBlocks() {}
}
