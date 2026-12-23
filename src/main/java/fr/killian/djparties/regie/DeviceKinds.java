package fr.killian.djparties.regie;

import fr.killian.djparties.block.RegieMachineBlock;
import fr.killian.djparties.block.RegieRackBlock;
import fr.killian.djparties.block.StageLights;
import fr.killian.djparties.block.TurntableBlock;
import fr.killian.djparties.light.blocks.LampBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Ce qu'un bloc est pour une regie : un effet, un rack, une platine, une lumiere commutable, ou rien. */
public final class DeviceKinds {
    public static DeviceType of(BlockState state) {
        if (state.getBlock() instanceof RegieMachineBlock m) {
            return switch (m.kind()) {
                case SMOKE -> DeviceType.SMOKE;
                case SPARK -> DeviceType.SPARK;
                case WATER -> DeviceType.WATER;
                case FLAME -> DeviceType.FLAME;
                case CONFETTI -> DeviceType.CONFETTI;
            };
        }
        if (state.getBlock() instanceof fr.killian.djparties.block.SpeakerBlock) return DeviceType.SPEAKER;
        if (state.getBlock() instanceof RegieRackBlock) {
            return DeviceType.RACK;
        }
        if (state.getBlock() instanceof TurntableBlock) {
            return DeviceType.TURNTABLE;
        }
        if (state.getBlock() instanceof LampBlock || StageLights.isStageLight(state)) {
            return DeviceType.LIGHT;
        }
        return null;
    }

    /** La position a enregistrer : pour la platine, toujours sa moitie principale. */
    public static BlockPos anchor(BlockState state, BlockPos pos) {
        return state.getBlock() instanceof TurntableBlock ? TurntableBlock.mainPos(state, pos) : pos;
    }

    public static boolean matches(DeviceType type, BlockState state) {
        DeviceType actual = of(state);
        return actual == type && (type != DeviceType.TURNTABLE || state.getValue(TurntableBlock.PART) == TurntableBlock.Part.MAIN);
    }

    /** Etat allume d'une lumiere (faux pour tout autre bloc). */
    public static boolean isLit(BlockState state) {
        if (state.getBlock() instanceof LampBlock) {
            return state.getValue(LampBlock.ON);
        }
        return StageLights.isOn(state);
    }

    /** Allume ou eteint une lumiere ; rend le nouvel etat, ou le meme si ce n'est pas une lumiere commutable. */
    public static BlockState withLit(BlockState state, boolean on) {
        if (state.getBlock() instanceof LampBlock) {
            return state.setValue(LampBlock.ON, on);
        }
        return StageLights.withOn(state, on);
    }

    private DeviceKinds() {}
}
