package fr.killian.djparties.registry;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.block.entity.ComputerBlockEntity;
import fr.killian.djparties.block.entity.TurntableBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, DJParties.MOD_ID);

    public static final RegistryObject<BlockEntityType<ComputerBlockEntity>> COMPUTER = TYPES.register("computer",
            () -> BlockEntityType.Builder.of(ComputerBlockEntity::new, ModBlocks.COMPUTER.get()).build(null));

    public static final RegistryObject<BlockEntityType<TurntableBlockEntity>> TURNTABLE = TYPES.register("turntable",
            () -> BlockEntityType.Builder.of(TurntableBlockEntity::new, ModBlocks.TURNTABLE.get()).build(null));

    public static final RegistryObject<BlockEntityType<fr.killian.djparties.block.entity.StageFxBlockEntity>> STAGE_FX = TYPES.register("stage_fx",
            () -> BlockEntityType.Builder.of(fr.killian.djparties.block.entity.StageFxBlockEntity::new, ModBlocks.SPOT.get(), ModBlocks.MIRROR_BALL.get(),ModBlocks.LASER.get(),ModBlocks.LED_PANEL.get()).build(null));
    public static final RegistryObject<BlockEntityType<fr.killian.djparties.block.entity.RegieConsoleBlockEntity>> REGIE_CONSOLE = TYPES.register("regie_console",
            () -> BlockEntityType.Builder.of(fr.killian.djparties.block.entity.RegieConsoleBlockEntity::new, ModBlocks.REGIE_CONSOLE.get()).build(null));

    private ModBlockEntities() {}
}
