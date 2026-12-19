package fr.killian.djparties.regie;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Un appareil lie a une regie : sa position (dimension comprise), son nom, et pour les lumieres son groupe (0 a 7). */
public final class Device {
    public static final int GROUPS = 8;
    public static final int MAX_NAME = 24;

    public final UUID id;
    public final DeviceType type;
    public final String dimension;
    public final BlockPos pos;
    public String name;
    public int group;
    /** Transitoire : un rack dont le bloc a disparu ne relaie plus rien (mis a jour a chaque tick de la regie). */
    public boolean missing;

    public Device(UUID id, DeviceType type, String dimension, BlockPos pos, String name, int group) {
        this.id = id;
        this.type = type;
        this.dimension = dimension;
        this.pos = pos.immutable();
        this.name = clean(name);
        this.group = Math.max(0, Math.min(GROUPS - 1, group));
    }

    public static String clean(String s) {
        String t = s == null ? "" : s.replaceAll("[\\p{Cntrl}]", " ").strip();
        return t.length() > MAX_NAME ? t.substring(0, MAX_NAME).strip() : t;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putInt("Type", type.ordinal());
        t.putString("Dim", dimension);
        t.putLong("Pos", pos.asLong());
        t.putString("Name", name);
        t.putInt("Group", group);
        return t;
    }

    public static Device load(CompoundTag t) {
        return new Device(t.getUUID("Id"), DeviceType.byOrdinal(t.getInt("Type")), t.getString("Dim"), BlockPos.of(t.getLong("Pos")),
                t.getString("Name"), t.getInt("Group"));
    }
}
