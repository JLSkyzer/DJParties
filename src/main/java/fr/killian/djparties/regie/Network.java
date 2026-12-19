package fr.killian.djparties.regie;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * Une regie : sa console, ses appareils lies, ses reglages et qui a le droit de la piloter. Tout est decide cote serveur.
 * Les champs « transitoires » (horloge, journal) ne sont pas sauvegardes.
 */
public final class Network {
    public static final int SCENES = 4;
    public static final int LOG_LINES = 6;

    public record Scene(Mode[] groups, Mode[] effects) {
        Scene copy() {
            return new Scene(groups.clone(), effects.clone());
        }
    }

    public final UUID id;
    public String name;
    public UUID owner;
    public String ownerName;
    public boolean openAccess;
    public String consoleDim;
    public BlockPos consolePos;
    public final Map<UUID, String> guests = new LinkedHashMap<>();
    public final List<Device> devices = new ArrayList<>();
    public final Mode[] effects = new Mode[DeviceType.EFFECT_COUNT];
    public final Mode[] groups = new Mode[Device.GROUPS];
    public final Scene[] scenes = new Scene[SCENES];
    public boolean emergency;

    // transitoire
    public final Deque<String> log = new ArrayDeque<>();
    public final long[] effectSince = new long[DeviceType.EFFECT_COUNT];
    public final long[] pulseUntil = new long[DeviceType.EFFECT_COUNT];
    public final long[] flashUntil = new long[Device.GROUPS];
    public final boolean[] altOn = new boolean[Device.GROUPS];
    public final boolean[] groupDirty = new boolean[Device.GROUPS];
    public long lastBeat = -1;
    public long lastSend;
    public double lastBpm;
    public long beatCount;
    public boolean dirty;

    public Network(UUID id, String name, UUID owner, String ownerName, String consoleDim, BlockPos consolePos) {
        this.id = id;
        this.name = name;
        this.owner = owner;
        this.ownerName = ownerName;
        this.consoleDim = consoleDim;
        this.consolePos = consolePos.immutable();
        Arrays.fill(effects, Mode.OFF);
        Arrays.fill(groups, Mode.OFF);
    }

    public Device find(UUID deviceId) {
        for (Device d : devices) {
            if (d.id.equals(deviceId)) {
                return d;
            }
        }
        return null;
    }

    public Device findAt(String dimension, BlockPos pos) {
        for (Device d : devices) {
            if (d.dimension.equals(dimension) && d.pos.equals(pos)) {
                return d;
            }
        }
        return null;
    }

    public int count(DeviceType type) {
        int n = 0;
        for (Device d : devices) {
            if (d.type == type) {
                n++;
            }
        }
        return n;
    }

    public int countInGroup(int group) {
        int n = 0;
        for (Device d : devices) {
            if (d.type == DeviceType.LIGHT && d.group == group) {
                n++;
            }
        }
        return n;
    }

    public void note(String line) {
        log.addLast(line);
        while (log.size() > LOG_LINES) {
            log.removeFirst();
        }
        dirty = true;
    }

    // ------------------------------------------------------------------ sauvegarde

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putString("Name", name);
        t.putUUID("Owner", owner);
        t.putString("OwnerName", ownerName);
        t.putBoolean("Open", openAccess);
        t.putString("ConsoleDim", consoleDim);
        t.putLong("ConsolePos", consolePos.asLong());
        t.putBoolean("Emergency", emergency);
        ListTag g = new ListTag();
        guests.forEach((uuid, n) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("Id", uuid);
            e.putString("Name", n);
            g.add(e);
        });
        t.put("Guests", g);
        ListTag d = new ListTag();
        devices.forEach(dev -> d.add(dev.save()));
        t.put("Devices", d);
        t.putIntArray("Effects", Arrays.stream(effects).mapToInt(Enum::ordinal).toArray());
        t.putIntArray("Groups", Arrays.stream(groups).mapToInt(Enum::ordinal).toArray());
        ListTag sc = new ListTag();
        for (int i = 0; i < SCENES; i++) {
            CompoundTag e = new CompoundTag();
            e.putInt("Slot", i);
            if (scenes[i] != null) {
                e.putIntArray("Groups", Arrays.stream(scenes[i].groups()).mapToInt(Enum::ordinal).toArray());
                e.putIntArray("Effects", Arrays.stream(scenes[i].effects()).mapToInt(Enum::ordinal).toArray());
                sc.add(e);
            }
        }
        t.put("Scenes", sc);
        return t;
    }

    public static Network load(CompoundTag t) {
        Network n = new Network(t.getUUID("Id"), t.getString("Name"), t.getUUID("Owner"), t.getString("OwnerName"),
                t.getString("ConsoleDim"), BlockPos.of(t.getLong("ConsolePos")));
        n.openAccess = t.getBoolean("Open");
        n.emergency = t.getBoolean("Emergency");
        for (Tag e : t.getList("Guests", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            n.guests.put(c.getUUID("Id"), c.getString("Name"));
        }
        for (Tag e : t.getList("Devices", Tag.TAG_COMPOUND)) {
            n.devices.add(Device.load((CompoundTag) e));
        }
        readModes(t.getIntArray("Effects"), n.effects, true);
        readModes(t.getIntArray("Groups"), n.groups, false);
        for (Tag e : t.getList("Scenes", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            int slot = c.getInt("Slot");
            if (slot >= 0 && slot < SCENES) {
                Mode[] g = new Mode[Device.GROUPS], ef = new Mode[DeviceType.EFFECT_COUNT];
                Arrays.fill(g, Mode.OFF);
                Arrays.fill(ef, Mode.OFF);
                readModes(c.getIntArray("Groups"), g, false);
                readModes(c.getIntArray("Effects"), ef, true);
                n.scenes[slot] = new Scene(g, ef);
            }
        }
        // apres un redemarrage, rien ne doit repartir tout seul : les effets repartent eteints
        Arrays.fill(n.effects, Mode.OFF);
        n.emergency = false;
        return n;
    }

    private static void readModes(int[] in, Mode[] out, boolean effects) {
        for (int i = 0; i < out.length && i < in.length; i++) {
            Mode m = Mode.byOrdinal(in[i]);
            out[i] = effects ? (m.allowedForEffects() ? m : Mode.OFF) : (m.allowedForLights() ? m : Mode.OFF);
        }
    }
}
