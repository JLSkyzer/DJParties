package fr.killian.djparties.regie;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** Ce qu'un operateur voit de sa regie : tout est calcule par le serveur, le client ne fait que l'afficher. */
public record RegieSnapshot(UUID id, String name, String owner, boolean canManage, boolean openAccess, boolean emergency,
                            Mode[] effects, Mode[] groups, List<DeviceView> devices, boolean[] sceneSaved,
                            double bpm, long beat, int viewers, List<String> log, List<GuestView> guests,
                            int linkRange, int rackRange, int maxDevices) {
    public static final int OK = 0, OUT_OF_RANGE = 1, UNLOADED = 2, MISSING = 3;

    /** active : l'effet est en train de fonctionner ; lit : la lumiere est allumee. */
    public record DeviceView(UUID id, DeviceType type, String name, int group, BlockPos pos, int status, boolean active, boolean lit) {}

    public record GuestView(UUID id, String name) {}

    public RegieSnapshot withManage(boolean manage) {
        return new RegieSnapshot(id, name, owner, manage, openAccess, emergency, effects, groups, devices, sceneSaved, bpm, beat, viewers, log, guests,
                linkRange, rackRange, maxDevices);
    }

    public void encode(FriendlyByteBuf b) {
        b.writeUUID(id);
        b.writeUtf(name, 64);
        b.writeUtf(owner, 32);
        b.writeBoolean(canManage);
        b.writeBoolean(openAccess);
        b.writeBoolean(emergency);
        for (Mode m : effects) {
            b.writeByte(m.ordinal());
        }
        for (Mode m : groups) {
            b.writeByte(m.ordinal());
        }
        b.writeVarInt(devices.size());
        for (DeviceView d : devices) {
            b.writeUUID(d.id());
            b.writeByte(d.type().ordinal());
            b.writeUtf(d.name(), Device.MAX_NAME * 4);
            b.writeByte(d.group());
            b.writeBlockPos(d.pos());
            b.writeByte(d.status());
            b.writeBoolean(d.active());
            b.writeBoolean(d.lit());
        }
        for (boolean s : sceneSaved) {
            b.writeBoolean(s);
        }
        b.writeDouble(bpm);
        b.writeLong(beat);
        b.writeVarInt(viewers);
        b.writeVarInt(log.size());
        for (String l : log) {
            b.writeUtf(l, 200);
        }
        b.writeVarInt(guests.size());
        for (GuestView g : guests) {
            b.writeUUID(g.id());
            b.writeUtf(g.name(), 32);
        }
        b.writeVarInt(linkRange);
        b.writeVarInt(rackRange);
        b.writeVarInt(maxDevices);
    }

    public static RegieSnapshot decode(FriendlyByteBuf b) {
        UUID id = b.readUUID();
        String name = b.readUtf(64), owner = b.readUtf(32);
        boolean manage = b.readBoolean(), open = b.readBoolean(), emergency = b.readBoolean();
        Mode[] effects = new Mode[DeviceType.EFFECT_COUNT], groups = new Mode[Device.GROUPS];
        for (int i = 0; i < effects.length; i++) {
            effects[i] = Mode.byOrdinal(b.readByte());
        }
        for (int i = 0; i < groups.length; i++) {
            groups[i] = Mode.byOrdinal(b.readByte());
        }
        int n = b.readVarInt();
        List<DeviceView> devices = new ArrayList<>();
        for (int i = 0; i < n && i < 512; i++) {
            devices.add(new DeviceView(b.readUUID(), DeviceType.byOrdinal(b.readByte()), b.readUtf(Device.MAX_NAME * 4), b.readByte(),
                    b.readBlockPos(), b.readByte(), b.readBoolean(), b.readBoolean()));
        }
        boolean[] scenes = new boolean[Network.SCENES];
        for (int i = 0; i < scenes.length; i++) {
            scenes[i] = b.readBoolean();
        }
        double bpm = b.readDouble();
        long beat = b.readLong();
        int viewers = b.readVarInt();
        int ln = b.readVarInt();
        List<String> log = new ArrayList<>();
        for (int i = 0; i < ln && i < 32; i++) {
            log.add(b.readUtf(200));
        }
        int gn = b.readVarInt();
        List<GuestView> guests = new ArrayList<>();
        for (int i = 0; i < gn && i < 64; i++) {
            guests.add(new GuestView(b.readUUID(), b.readUtf(32)));
        }
        return new RegieSnapshot(id, name, owner, manage, open, emergency, effects, groups, devices, scenes, bpm, beat, viewers, log, guests,
                b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    public int count(DeviceType type) {
        int n = 0;
        for (DeviceView d : devices) {
            if (d.type() == type) {
                n++;
            }
        }
        return n;
    }

    public int countGroup(int group) {
        int n = 0;
        for (DeviceView d : devices) {
            if (d.type() == DeviceType.LIGHT && d.group() == group) {
                n++;
            }
        }
        return n;
    }
}
