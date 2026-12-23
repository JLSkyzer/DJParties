package fr.killian.djparties.regie;

import fr.killian.djparties.block.DanceFloorBlock;
import fr.killian.djparties.block.entity.TurntableBlockEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Toute la logique de la regie, cote serveur : droits, liaison sans fil, ordres des operateurs, effets, lumieres, temps de la musique,
 * et diffusion en temps reel de l'etat a tous les operateurs qui ont la console ouverte.
 */
public final class RegieService {
    /** Envoie l'etat a un operateur (le reseau en production, un espion dans les tests). */
    public interface Broadcaster {
        void send(ServerPlayer player, RegieSnapshot snapshot);
    }

    public enum LinkResult { LINKED, UNLINKED, NOT_ALLOWED, NOT_A_DEVICE, OUT_OF_RANGE, TOO_MANY, WRONG_DIMENSION }

    public static final char SEP = '\u001f';
    private static final long SEND_EVERY = 2;
    private static final long REFRESH_EVERY = 20;
    private static final long PRUNE_EVERY = 100;
    private static final int TEST_TICKS = 24;

    public static volatile Broadcaster broadcaster = (p, s) ->
            fr.killian.djparties.net.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p),
                    new fr.killian.djparties.net.RegiePackets.State(s));
    /** Retrouve un operateur connecte par son identifiant (remplace par les tests, dont les joueurs ne sont pas dans la liste du serveur). */
    public static volatile java.util.function.BiFunction<MinecraftServer, UUID, ServerPlayer> playerLookup = (server, id) -> server.getPlayerList().getPlayer(id);
    private static final Map<UUID, Set<UUID>> VIEWERS = new HashMap<>();
    private static final Map<UUID, Long> TESTS = new HashMap<>();
    private static final Map<UUID, Boolean> TEST_RESTORE = new HashMap<>();
    private static long tick;

    public static long tick() {
        return tick;
    }

    public static void reset() {
        VIEWERS.clear();
        TESTS.clear();
        TEST_RESTORE.clear();
        tick = 0;
    }

    // ------------------------------------------------------------------ outils

    public static String dimId(Level level) {
        return level.dimension().location().toString();
    }

    public static ServerLevel levelOf(MinecraftServer server, String dim) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    public static boolean canManage(ServerPlayer p, Network n) {
        return n.owner.equals(p.getUUID()) || p.hasPermissions(2);
    }

    public static boolean canControl(ServerPlayer p, Network n) {
        return canManage(p, n) || n.openAccess || n.guests.containsKey(p.getUUID());
    }

    private static double dist2(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX(), dy = a.getY() - b.getY(), dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    /** La console joint l'appareil directement, ou par un rack joignable lui-meme par la console. */
    /** Enceintes associees a la premiere platine joignable de la regie, sans charger de chunks. */
    public static java.util.List<fr.killian.djparties.dj.SpeakerSpec> speakersFor(ServerLevel level, BlockPos turntable) {
        String dim = level.dimension().location().toString();
        for (Network n : RegieData.get(level.getServer()).networks.values()) {
            Device linked=n.findAt(dim,turntable);
            if(linked==null||linked.type!=DeviceType.TURNTABLE)continue;
            Device first=n.devices.stream().filter(d->d.type==DeviceType.TURNTABLE&&d.group==linked.group&&d.dimension.equals(dim)
                    && reachable(n,dim,d.pos)&&level.hasChunkAt(d.pos)).findFirst().orElse(null);
            if(first==null||!first.pos.equals(turntable))continue;
            var result = new java.util.ArrayList<fr.killian.djparties.dj.SpeakerSpec>();
            for (Device d : n.devices) {
                if (d.type != DeviceType.SPEAKER || d.group!=first.group || !d.dimension.equals(dim) || !reachable(n, dim, d.pos) || !level.hasChunkAt(d.pos)) continue;
                BlockState s = level.getBlockState(d.pos);
                if (s.getBlock() instanceof fr.killian.djparties.block.SpeakerBlock b) {
                    result.add(new fr.killian.djparties.dj.SpeakerSpec(d.pos.getX(), d.pos.getY(), d.pos.getZ(),
                        s.getValue(fr.killian.djparties.block.SpeakerBlock.VOLUME) / 4f, b.radius(s),
                        s.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING).get2DDataValue(), b.kind().ordinal()));
                    if (result.size() >= 64) break;
                }
            }
            return java.util.List.copyOf(result);
        }
        return java.util.List.of();
    }

    public static boolean reachable(Network n, String dimension, BlockPos pos) {
        if (!dimension.equals(n.consoleDim)) {
            return false;
        }
        double r = RegieSettings.linkRange, rr = RegieSettings.rackRange;
        if (dist2(pos, n.consolePos) <= r * r) {
            return true;
        }
        for (Device rack : n.devices) {
            if (rack.type == DeviceType.RACK && !rack.missing && rack.dimension.equals(n.consoleDim) && dist2(rack.pos, n.consolePos) <= r * r
                    && dist2(rack.pos, pos) <= rr * rr) {
                return true;
            }
        }
        return false;
    }

    private static void refreshRacks(MinecraftServer server, Network n) {
        for (Device d : n.devices) {
            if (d.type == DeviceType.RACK) {
                ServerLevel level = levelOf(server, d.dimension);
                if (level != null && level.hasChunkAt(d.pos)) {
                    d.missing = !DeviceKinds.matches(DeviceType.RACK, level.getBlockState(d.pos));
                }
            }
        }
    }

    /** Portee affichee au joueur : celle de la console, sans le rack. */
    public static int rangeFor(Network n) {
        return RegieSettings.linkRange;
    }

    private static String line(ServerPlayer who, String key, String... args) {
        StringBuilder b = new StringBuilder(who == null ? "" : who.getGameProfile().getName()).append(SEP).append(key);
        for (String a : args) {
            b.append(SEP).append(a);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ reseaux

    public static Network create(MinecraftServer server, ServerPlayer owner, Level level, BlockPos console) {
        Network n = new Network(UUID.randomUUID(), owner.getGameProfile().getName() + " - Régie", owner.getUUID(),
                owner.getGameProfile().getName(), dimId(level), console);
        RegieData data = RegieData.get(server);
        data.networks.put(n.id, n);
        data.setDirty();
        return n;
    }

    public static void delete(MinecraftServer server, UUID id) {
        RegieData data = RegieData.get(server);
        if (data.networks.remove(id) != null) {
            data.setDirty();
        }
        VIEWERS.remove(id);
    }

    public static Network get(MinecraftServer server, UUID id) {
        return id == null ? null : RegieData.get(server).networks.get(id);
    }

    // ------------------------------------------------------------------ liaison sans fil

    public static LinkResult toggleLink(MinecraftServer server, ServerPlayer p, Network n, Level level, BlockPos clicked) {
        refreshRacks(server, n);
        BlockState state = level.getBlockState(clicked);
        DeviceType type = DeviceKinds.of(state);
        if (type == null) {
            return LinkResult.NOT_A_DEVICE;
        }
        if (!canControl(p, n)) {
            return LinkResult.NOT_ALLOWED;
        }
        BlockPos pos = DeviceKinds.anchor(state, clicked);
        String dim = dimId(level);
        Device existing = n.findAt(dim, pos);
        if (existing != null) {
            n.devices.remove(existing);
            n.note(line(p, "djparties.log.unlinked", type.id));
            RegieData.get(server).setDirty();
            return LinkResult.UNLINKED;
        }
        if (!dim.equals(n.consoleDim)) {
            return LinkResult.WRONG_DIMENSION;
        }
        if (n.devices.size() >= RegieSettings.maxDevices) {
            return LinkResult.TOO_MANY;
        }
        if (!reachable(n, dim, pos)) {
            return LinkResult.OUT_OF_RANGE;
        }
        n.devices.add(new Device(UUID.randomUUID(), type, dim, pos, "", 0));
        n.note(line(p, "djparties.log.linked", type.id));
        RegieData.get(server).setDirty();
        return LinkResult.LINKED;
    }

    // ------------------------------------------------------------------ ordres

    public static void command(MinecraftServer server, ServerPlayer p, UUID netId, RegieOp op, int a, int b, String s) {
        Network n = get(server, netId);
        if (n == null || op == null || !canControl(p, n)) {
            return;
        }
        boolean manage = canManage(p, n);
        boolean persist = true;
        switch (op) {
            case SET_EFFECT -> {
                Mode m = Mode.byOrdinal(b);
                if (a < 0 || a >= DeviceType.EFFECT_COUNT || !m.allowedForEffects()) {
                    return;
                }
                if (n.emergency && m != Mode.OFF) {
                    p.displayClientMessage(Component.translatable("djparties.regie.locked"), true);
                    return;
                }
                n.effects[a] = m;
                n.effectSince[a] = tick;
                n.pulseUntil[a] = 0;
                n.note(line(p, "djparties.log.effect", DeviceType.byOrdinal(a).id, m.name()));
            }
            case SET_GROUP -> {
                Mode m = Mode.byOrdinal(b);
                if (a < 0 || a >= Device.GROUPS || !m.allowedForLights()) {
                    return;
                }
                n.groups[a] = m;
                n.groupDirty[a] = true;
                n.note(line(p, "djparties.log.group", Integer.toString(a + 1), m.name()));
            }
            case SET_STYLE -> {
                if(a<0||a>=Device.GROUPS)return;
                n.styles[a]=Network.safeStyle(b);
                n.groupDirty[a]=true;
            }
            case EMERGENCY -> {
                n.emergency = a == 1;
                if (n.emergency) {
                    java.util.Arrays.fill(n.effects, Mode.OFF);
                    java.util.Arrays.fill(n.pulseUntil, 0);
                    n.showEnabled=false;
                    n.timeline.reset();
                }
                n.note(line(p, n.emergency ? "djparties.log.stop" : "djparties.log.resume"));
            }
            case SCENE_SAVE -> {
                if (a < 0 || a >= Network.SCENES) {
                    return;
                }
                n.scenes[a] = new Network.Scene(n.groups.clone(), n.effects.clone(),n.styles.clone());
                n.note(line(p, "djparties.log.scene_saved", Integer.toString(a + 1)));
            }
            case SCENE_LOAD -> {
                if (a < 0 || a >= Network.SCENES || n.scenes[a] == null) {
                    return;
                }
                Network.Scene sc = n.scenes[a];
                for (int i = 0; i < Device.GROUPS; i++) {
                    n.groups[i] = sc.groups()[i];
                    n.styles[i]=sc.styles()[i];
                    n.groupDirty[i] = true;
                }
                for (int i = 0; i < DeviceType.EFFECT_COUNT; i++) {
                    n.effects[i] = n.emergency ? Mode.OFF : sc.effects()[i];
                    n.effectSince[i] = tick;
                    n.pulseUntil[i] = 0;
                }
                n.note(line(p, "djparties.log.scene_loaded", Integer.toString(a + 1)));
            }
            case SCENE_NAME -> {
                if(a<0||a>=Network.SCENES||n.scenes[a]==null) return;
                n.sceneNames[a]=Device.clean(s);
            }
            case SHOW_ADD -> {
                if(a<0||a>=Network.SCENES||n.scenes[a]==null||n.currentTrack.isBlank()) return;
                long ms=b<0?n.currentPosition:b;
                if(!n.timeline.add(new ShowTimeline.Cue(n.currentTrack,ms,a))) return;
            }
            case SHOW_REMOVE -> {
                if(n.currentTrack.isBlank()) return;
                n.timeline.remove(n.currentTrack,b);
            }
            case SHOW_ENABLE -> {
                n.showEnabled=a==1 && !n.emergency;
                n.timeline.reset();
                persist=false;
            }
            case REMOVE_DEVICE -> {
                Device d = deviceOf(n, s);
                if (d == null) {
                    return;
                }
                n.devices.remove(d);
                n.note(line(p, "djparties.log.unlinked", d.type.id));
            }
            case RENAME_DEVICE -> {
                String[] parts = s == null ? new String[0] : s.split("\t", 2);
                Device d = parts.length == 2 ? deviceOf(n, parts[0]) : null;
                if (d == null) {
                    return;
                }
                d.name = Device.clean(parts[1]);
                n.dirty = true;
            }
            case SET_DEVICE_GROUP -> {
                Device d = deviceOf(n, s);
                if (d == null || (d.type != DeviceType.LIGHT && d.type!=DeviceType.SPEAKER && d.type!=DeviceType.TURNTABLE) || a < 0 || a >= Device.GROUPS) {
                    return;
                }
                d.group = a;
                n.groupDirty[a] = true;
            }
            case TEST_DEVICE -> {
                Device d = deviceOf(n, s);
                if (d == null || n.emergency && d.type.isEffect()) {
                    return;
                }
                TESTS.put(d.id, tick + TEST_TICKS);
                persist = false;
            }
            case OPEN_ACCESS -> {
                if (!manage) {
                    return;
                }
                n.openAccess = a == 1;
                n.note(line(p, a == 1 ? "djparties.log.open" : "djparties.log.closed"));
            }
            case ADD_GUEST -> {
                if (!manage || s == null) {
                    return;
                }
                ServerPlayer g = server.getPlayerList().getPlayerByName(s.strip());
                if (g == null) {
                    p.displayClientMessage(Component.translatable("djparties.regie.no_player", s), true);
                    return;
                }
                if (!g.getUUID().equals(n.owner)) {
                    n.guests.put(g.getUUID(), g.getGameProfile().getName());
                    n.note(line(p, "djparties.log.guest_added", g.getGameProfile().getName()));
                }
            }
            case REMOVE_GUEST -> {
                if (!manage) {
                    return;
                }
                try {
                    String name = n.guests.remove(UUID.fromString(s));
                    if (name != null) {
                        n.note(line(p, "djparties.log.guest_removed", name));
                    }
                } catch (IllegalArgumentException | NullPointerException e) {
                    return;
                }
            }
            case RENAME_NETWORK -> {
                if (!manage || s == null) {
                    return;
                }
                String t = Device.clean(s);
                if (!t.isEmpty()) {
                    n.name = t.length() > 32 ? t.substring(0, 32) : t;
                    n.dirty = true;
                }
            }
        }
        n.dirty = true;
        if (persist) {
            RegieData.get(server).setDirty();
        }
    }

    private static Device deviceOf(Network n, String id) {
        try {
            return id == null ? null : n.find(UUID.fromString(id.strip()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ operateurs a l'ecran

    public static void open(MinecraftServer server, ServerPlayer p, UUID netId) {
        Network n = get(server, netId);
        if (n == null || !canControl(p, n)) {
            return;
        }
        VIEWERS.computeIfAbsent(netId, k -> new HashSet<>()).add(p.getUUID());
        n.dirty = true;
        broadcaster.send(p, snapshot(server, n, canManage(p, n)));
    }

    public static void close(ServerPlayer p, UUID netId) {
        Set<UUID> v = VIEWERS.get(netId);
        if (v != null) {
            v.remove(p.getUUID());
            if (v.isEmpty()) {
                VIEWERS.remove(netId);
            }
        }
    }

    public static int viewers(UUID netId) {
        Set<UUID> v = VIEWERS.get(netId);
        return v == null ? 0 : v.size();
    }

    // ------------------------------------------------------------------ boucle du serveur

    private static boolean wantsBeat(Network n) {
        for (Mode m : n.effects) {
            if (m.needsBeat()) {
                return true;
            }
        }
        for (Mode m : n.groups) {
            if (m.needsBeat()) {
                return true;
            }
        }
        return false;
    }

    private static BeatClock.Reading readBeat(MinecraftServer server, Network n) {
        for (Device d : n.devices) {
            if (d.type != DeviceType.TURNTABLE || !reachable(n, d.dimension, d.pos)) {
                continue;
            }
            ServerLevel level = levelOf(server, d.dimension);
            if (level != null && level.hasChunkAt(d.pos) && level.getBlockEntity(d.pos) instanceof TurntableBlockEntity t) {
                BeatClock.Reading r = BeatClock.read(t.state());
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    public static void onTick(MinecraftServer server) {
        tick++;
        RegieData data = RegieData.get(server);
        if (data.networks.isEmpty()) {
            return;
        }
        for (Network n : new ArrayList<>(data.networks.values())) {
            process(server, data, n);
        }
    }

    private static void process(MinecraftServer server, RegieData data, Network n) {
        ServerLevel consoleLevel = levelOf(server, n.consoleDim);
        if (consoleLevel == null || !consoleLevel.hasChunkAt(n.consolePos)) {
            return;
        }
        refreshRacks(server, n);
        // temps de la musique
        long beat = -1;
        if (wantsBeat(n) || n.showEnabled || viewers(n.id)>0) {
            BeatClock.Reading r = readBeat(server, n);
            if (r != null) {
                beat = fr.killian.djparties.dj.BeatGrid.index(r.positionMs(), r.sourceBpm(), r.beatOffsetMs());
                n.lastBpm = r.bpm();
                n.currentTrack=r.track(); n.currentPosition=r.positionMs();
                if(!n.bandsTrack.equals(r.track())) {
                    n.bandsTrack=r.track();n.bands=new byte[0];
                    if(r.usb()!=null)try{
                        n.bands=fr.killian.djparties.storage.DJStorage.usb(r.usb()).readBands(r.track());
                    }catch(fr.killian.djparties.storage.LibraryException ignored){}
                }
                if (n.showEnabled && !n.emergency) {
                    int slot=n.timeline.advance(r.track(),r.positionMs());
                    if (slot>=0 && n.scenes[slot]!=null) {
                        Network.Scene scene=n.scenes[slot];
                        for(int i=0;i<Device.GROUPS;i++){ n.groups[i]=scene.groups()[i]; n.styles[i]=scene.styles()[i]; n.groupDirty[i]=true; }
                        for(int i=0;i<DeviceType.EFFECT_COUNT;i++){ n.effects[i]=scene.effects()[i]; n.effectSince[i]=tick; n.pulseUntil[i]=0; }
                        n.dirty=true;
                    }
                }
            } else {
                n.lastBpm = 0; n.currentTrack=""; n.currentPosition=0;
                n.timeline.reset();
            }
        }
        if (beat >= 0 && beat != n.lastBeat) {
            if (n.lastBeat >= 0 && beat > n.lastBeat) {
                onBeat(server, n, beat);
            }
            n.lastBeat = beat;
            n.beatCount = beat;
            n.dirty = true;
        } else if (beat < 0) {
            n.lastBeat = -1;
        }

        // effets
        for (int i = 0; i < DeviceType.EFFECT_COUNT; i++) {
            Mode m = n.effects[i];
            if (m == Mode.OFF) {
                continue;
            }
            if (n.emergency) {
                n.effects[i] = Mode.OFF;
                n.dirty = true;
                continue;
            }
            if (m == Mode.ON && tick - n.effectSince[i] > RegieSettings.effectMaxSeconds * 20L) {
                n.effects[i] = Mode.OFF;
                n.note(line(null, "djparties.log.autostop", DeviceType.byOrdinal(i).id));
                continue;
            }
            if (m == Mode.ON || tick < n.pulseUntil[i]) {
                fire(server, n, DeviceType.byOrdinal(i));
            }
        }
        // essais d'un appareil
        if (!TESTS.isEmpty()) {
            runTests(server, n);
        }
        // lumieres
        for (int g = 0; g < Device.GROUPS; g++) {
            Mode m = n.groups[g];
            if (!n.groupDirty[g] && m == Mode.OFF) {
                continue;
            }
            boolean want = switch (m) {
                case OFF -> false;
                case ON -> true;
                case BEAT -> tick < n.flashUntil[g];
                case ALT -> n.altOn[g];
                case STROBE -> !RegieSettings.allowStrobe || tick % (8-((n.styles[g]>>6)&3)*2) < (4-((n.styles[g]>>6)&3));
                case BASS, MID, HIGH -> {
                    int bin=(int)(n.currentPosition/100)*3+(m==Mode.BASS?0:m==Mode.MID?1:2);
                    yield !n.currentTrack.isBlank() && (bin<n.bands.length ? (n.bands[bin]&255)>128 : tick<n.flashUntil[g]);
                }
                default -> false;
            };
            applyGroup(server, n, g, want, m);
            n.groupDirty[g] = false;
        }
        if (tick % PRUNE_EVERY == 0) {
            prune(server, data, n);
        }
        // diffusion
        Set<UUID> viewers = VIEWERS.get(n.id);
        if (viewers != null && !viewers.isEmpty() && (n.dirty && tick - n.lastSend >= SEND_EVERY || tick - n.lastSend >= REFRESH_EVERY)) {
            n.lastSend = tick;
            n.dirty = false;
            RegieSnapshot base = snapshot(server, n, false);
            for (UUID id : new ArrayList<>(viewers)) {
                ServerPlayer p = playerLookup.apply(server, id);
                if (p == null || !canControl(p, n)) {
                    viewers.remove(id);
                    continue;
                }
                broadcaster.send(p, base.withManage(canManage(p, n)));
            }
        }
    }

    private static void onBeat(MinecraftServer server, Network n, long beat) {
        for (int i = 0; i < DeviceType.EFFECT_COUNT; i++) {
            Mode m = n.effects[i];
            if (m == Mode.BEAT || m == Mode.BAR && beat % 4 == 0) {
                n.pulseUntil[i] = tick + Effects.pulseTicks(DeviceType.byOrdinal(i));
            }
        }
        for (int g = 0; g < Device.GROUPS; g++) {
            Mode m = n.groups[g];
            if (m == Mode.BEAT) {
                n.flashUntil[g] = tick + 3;
            } else if (m == Mode.ALT) {
                n.altOn[g] = (beat + g) % 2 == 0;
            } else {
                continue;
            }
            advanceFloors(server, n, g);
        }
    }

    /** Les sols lumineux d'un groupe changent de motif a chaque temps. */
    private static void advanceFloors(MinecraftServer server, Network n, int group) {
        for (Device d : n.devices) {
            if (d.type != DeviceType.LIGHT || d.group != group || !reachable(n, d.dimension, d.pos)) {
                continue;
            }
            ServerLevel level = levelOf(server, d.dimension);
            if (level != null && level.hasChunkAt(d.pos)) {
                BlockState s = level.getBlockState(d.pos);
                if (s.getBlock() instanceof DanceFloorBlock) {
                    level.setBlock(d.pos, s.setValue(DanceFloorBlock.PATTERN, (s.getValue(DanceFloorBlock.PATTERN) + 1) % DanceFloorBlock.PATTERNS), 2);
                }
            }
        }
    }

    private static void fire(MinecraftServer server, Network n, DeviceType type) {
        for (Device d : n.devices) {
            if (d.type != type || !reachable(n, d.dimension, d.pos)) {
                continue;
            }
            ServerLevel level = levelOf(server, d.dimension);
            if (level != null && level.hasChunkAt(d.pos)) {
                BlockState s = level.getBlockState(d.pos);
                if (DeviceKinds.matches(type, s)) {
                    Effects.emit(level, d.pos, s, type, tick);
                }
            }
        }
    }

    private static void applyGroup(MinecraftServer server, Network n, int group, boolean want, Mode mode) {
        for (Device d : n.devices) {
            if (d.type != DeviceType.LIGHT || d.group != group || TESTS.containsKey(d.id) || !reachable(n, d.dimension, d.pos)) {
                continue;
            }
            // un sol lumineux « sur le temps » reste allume et change de motif a chaque temps (il ne clignote pas)
            boolean keepLit = (mode == Mode.BEAT || mode == Mode.ALT) && isFloor(server, d);
            ServerLevel level = levelOf(server,d.dimension);
            if(level!=null && level.hasChunkAt(d.pos)){
                BlockState state=level.getBlockState(d.pos);
                if(state.getBlock() instanceof fr.killian.djparties.block.StageLightBlock){
                    int style=n.styles[group];
                    BlockState next=state.setValue(fr.killian.djparties.block.StageLightBlock.COLOR,style&15)
                        .setValue(fr.killian.djparties.block.StageLightBlock.INTENSITY,(style>>4)&3)
                        .setValue(fr.killian.djparties.block.StageLightBlock.SPEED,(style>>6)&3)
                        .setValue(fr.killian.djparties.block.StageLights.ON,want);
                    if(next!=state)level.setBlock(d.pos,next,2);
                    continue;
                }
            }
            setLit(server, d, want || keepLit);
        }
    }

    private static boolean isFloor(MinecraftServer server, Device d) {
        ServerLevel level = levelOf(server, d.dimension);
        return level != null && level.hasChunkAt(d.pos) && level.getBlockState(d.pos).getBlock() instanceof DanceFloorBlock;
    }

    /** Sans prevenir les voisins : les lampes de Simply Light se remettent sur la redstone a chaque changement de voisin, et se battraient entre elles. */
    private static void setLit(MinecraftServer server, Device d, boolean on) {
        ServerLevel level = levelOf(server, d.dimension);
        if (level == null || !level.hasChunkAt(d.pos)) {
            return;
        }
        BlockState s = level.getBlockState(d.pos);
        if (DeviceKinds.matches(DeviceType.LIGHT, s) && DeviceKinds.isLit(s) != on) {
            level.setBlock(d.pos, DeviceKinds.withLit(s, on), 2);
        }
    }

    private static void runTests(MinecraftServer server, Network n) {
        for (Device d : n.devices) {
            Long until = TESTS.get(d.id);
            if (until == null) {
                continue;
            }
            ServerLevel level = levelOf(server, d.dimension);
            boolean live = tick < until && level != null && level.hasChunkAt(d.pos) && reachable(n, d.dimension, d.pos);
            if (d.type == DeviceType.LIGHT) {
                if (live) {
                    TEST_RESTORE.computeIfAbsent(d.id, k -> DeviceKinds.isLit(level.getBlockState(d.pos)));
                    setLit(server, d, (tick / 3) % 2 == 0);
                } else {
                    Boolean was = TEST_RESTORE.remove(d.id);
                    if (was != null) {
                        setLit(server, d, was);
                    }
                }
            } else if (live && d.type.isEffect() && !n.emergency) {
                BlockState s = level.getBlockState(d.pos);
                if (DeviceKinds.matches(d.type, s)) {
                    Effects.emit(level, d.pos, s, d.type, tick);
                }
            }
            if (!live) {
                TESTS.remove(d.id);
            }
        }
    }

    /** Retire les appareils dont le bloc a disparu (casse, remplace). */
    private static void prune(MinecraftServer server, RegieData data, Network n) {
        boolean changed = n.devices.removeIf(d -> {
            ServerLevel level = levelOf(server, d.dimension);
            return level != null && level.hasChunkAt(d.pos) && !DeviceKinds.matches(d.type, level.getBlockState(d.pos));
        });
        if (changed) {
            n.note(line(null, "djparties.log.pruned"));
            data.setDirty();
        }
    }

    // ------------------------------------------------------------------ etat vu par un operateur

    public static RegieSnapshot snapshot(MinecraftServer server, Network n, boolean canManage) {
        refreshRacks(server, n);
        List<RegieSnapshot.DeviceView> views = new ArrayList<>();
        for (Device d : n.devices) {
            ServerLevel level = levelOf(server, d.dimension);
            int status;
            boolean active = false, lit = false;
            if (level == null || !level.hasChunkAt(d.pos)) {
                status = RegieSnapshot.UNLOADED;
            } else {
                BlockState s = level.getBlockState(d.pos);
                if (!DeviceKinds.matches(d.type, s)) {
                    status = RegieSnapshot.MISSING;
                } else if (!reachable(n, d.dimension, d.pos)) {
                    status = RegieSnapshot.OUT_OF_RANGE;
                } else {
                    status = RegieSnapshot.OK;
                    if (d.type.isEffect()) {
                        Mode m = n.effects[d.type.ordinal()];
                        active = !n.emergency && (m == Mode.ON || tick < n.pulseUntil[d.type.ordinal()]);
                    } else if (d.type == DeviceType.LIGHT) {
                        lit = DeviceKinds.isLit(s);
                    }
                }
            }
            views.add(new RegieSnapshot.DeviceView(d.id, d.type, d.name, d.group, d.pos, status, active, lit));
        }
        List<RegieSnapshot.GuestView> guests = new ArrayList<>();
        n.guests.forEach((id, name) -> guests.add(new RegieSnapshot.GuestView(id, name)));
        boolean[] saved = new boolean[Network.SCENES];
        for (int i = 0; i < saved.length; i++) {
            saved[i] = n.scenes[i] != null;
        }
        return new RegieSnapshot(n.id, n.name, n.ownerName, canManage, n.openAccess, n.emergency, n.effects.clone(), n.groups.clone(), views, saved,
                n.lastBpm, n.beatCount, viewers(n.id), new ArrayList<>(n.log), guests, RegieSettings.linkRange, RegieSettings.rackRange,
                RegieSettings.maxDevices, java.util.Arrays.asList(n.sceneNames.clone()), n.showEnabled,
                n.currentTrack, n.currentPosition, n.timeline.cues().stream().filter(c -> c.track().equals(n.currentTrack)).toList(), n.styles.clone());
    }

    private RegieService() {}
}
