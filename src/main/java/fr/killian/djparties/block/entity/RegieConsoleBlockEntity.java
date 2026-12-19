package fr.killian.djparties.block.entity;

import fr.killian.djparties.registry.ModBlockEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Porte l'identifiant de la regie de cette console (moitie principale seulement). Les donnees de la regie vivent dans {@code RegieData}. */
public class RegieConsoleBlockEntity extends BlockEntity {
    private UUID network;

    public RegieConsoleBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.REGIE_CONSOLE.get(), pos, state);
    }

    public UUID network() {
        return network;
    }

    public void setNetwork(UUID id) {
        network = id;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (network != null) {
            tag.putUUID("Network", network);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        network = tag.hasUUID("Network") ? tag.getUUID("Network") : null;
    }
}
