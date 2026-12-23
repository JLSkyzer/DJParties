package fr.killian.djparties.registry;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.block.ComputerBlock;
import fr.killian.djparties.block.DanceFloorBlock;
import fr.killian.djparties.block.MirrorBallBlock;
import fr.killian.djparties.block.RegieConsoleBlock;
import fr.killian.djparties.block.StageLightBlock;
import fr.killian.djparties.block.RegieMachineBlock;
import fr.killian.djparties.block.RegieMachineBlock.Kind;
import fr.killian.djparties.block.RegieRackBlock;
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

    public static final RegistryObject<Block> REGIE_CONSOLE = BLOCKS.register("regie_console", RegieConsoleBlock::new);
    public static final RegistryObject<Block> REGIE_RACK = BLOCKS.register("regie_rack", RegieRackBlock::new);
    public static final RegistryObject<Block> SMOKE_MACHINE = BLOCKS.register("smoke_machine", () -> new RegieMachineBlock(Kind.SMOKE));
    public static final RegistryObject<Block> SPARK_MACHINE = BLOCKS.register("spark_machine", () -> new RegieMachineBlock(Kind.SPARK));
    public static final RegistryObject<Block> WATER_CANNON = BLOCKS.register("water_cannon", () -> new RegieMachineBlock(Kind.WATER));
    public static final RegistryObject<Block> FLAME_THROWER = BLOCKS.register("flame_thrower", () -> new RegieMachineBlock(Kind.FLAME));
    public static final RegistryObject<Block> CONFETTI_CANNON = BLOCKS.register("confetti_cannon", () -> new RegieMachineBlock(Kind.CONFETTI));

    public static final RegistryObject<Block> STROBE = BLOCKS.register("stage_strobe", () -> new StageLightBlock(StageLightBlock.Kind.STROBE));
    public static final RegistryObject<Block> SPOT = BLOCKS.register("stage_spot", () -> new StageLightBlock(StageLightBlock.Kind.SPOT));
    public static final RegistryObject<Block> MIRROR_BALL = BLOCKS.register("mirror_ball", MirrorBallBlock::new);
    public static final RegistryObject<Block> DANCE_FLOOR = BLOCKS.register("dance_floor", DanceFloorBlock::new);

    public static final RegistryObject<Block> SPEAKER = BLOCKS.register("speaker", () -> new fr.killian.djparties.block.SpeakerBlock(fr.killian.djparties.block.SpeakerBlock.Kind.SPEAKER));
    public static final RegistryObject<Block> SUBWOOFER = BLOCKS.register("subwoofer", () -> new fr.killian.djparties.block.SpeakerBlock(fr.killian.djparties.block.SpeakerBlock.Kind.SUBWOOFER));
    public static final RegistryObject<Block> MONITOR = BLOCKS.register("monitor", () -> new fr.killian.djparties.block.SpeakerBlock(fr.killian.djparties.block.SpeakerBlock.Kind.MONITOR));
    public static final RegistryObject<Block> LINE_ARRAY = BLOCKS.register("line_array", () -> new fr.killian.djparties.block.SpeakerBlock(fr.killian.djparties.block.SpeakerBlock.Kind.LINE_ARRAY));
    public static final RegistryObject<Block> LASER=BLOCKS.register("stage_laser",()->new StageLightBlock(StageLightBlock.Kind.LASER));
    public static final RegistryObject<Block> LED_PANEL=BLOCKS.register("led_panel",()->new StageLightBlock(StageLightBlock.Kind.LED_PANEL));
    private ModBlocks() {}
}
