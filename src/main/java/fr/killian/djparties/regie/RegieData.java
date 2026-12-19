package fr.killian.djparties.regie;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Toutes les regies du monde (donnees sauvegardees avec le monde, dans la dimension principale). */
public final class RegieData extends SavedData {
    private static final String NAME = "djparties_regie";
    public final Map<UUID, Network> networks = new LinkedHashMap<>();

    public static RegieData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(RegieData::load, RegieData::new, NAME);
    }

    public static RegieData load(CompoundTag tag) {
        RegieData d = new RegieData();
        for (Tag t : tag.getList("Networks", Tag.TAG_COMPOUND)) {
            Network n = Network.load((CompoundTag) t);
            d.networks.put(n.id, n);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        networks.values().forEach(n -> list.add(n.save()));
        tag.put("Networks", list);
        return tag;
    }
}
