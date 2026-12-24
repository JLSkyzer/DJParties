package fr.killian.djparties.net;

import fr.killian.djparties.block.ComputerBlock;
import fr.killian.djparties.block.TurntableBlock;
import fr.killian.djparties.block.entity.TurntableBlockEntity;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.menu.ComputerMenu;
import fr.killian.djparties.menu.TurntableMenu;
import fr.killian.djparties.menu.UsbSession;
import fr.killian.djparties.net.Packets.*;
import fr.killian.djparties.server.AudioSender;
import fr.killian.djparties.server.DownloadService;
import fr.killian.djparties.server.LibraryService;
import fr.killian.djparties.storage.DJStorage;
import fr.killian.djparties.storage.LibraryException;
import fr.killian.djparties.storage.UsbLibrary;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** Reception cote serveur. Chaque paquet est relie a la cle du menu que le joueur a ouvert, jamais a un identifiant envoye par lui. */
public final class ServerHandlers {
    private static Optional<UUID> session(NetworkEvent.Context ctx) {
        ServerPlayer player = ctx.getSender();
        if (player != null && player.containerMenu instanceof UsbSession s) {
            if(player.containerMenu instanceof TurntableMenu menu&&!menu.stillValid(player))return Optional.empty();
            return s.usbId();
        }
        return Optional.empty();
    }

    private static void refuse(ServerPlayer player, LibraryException e) {
        player.displayClientMessage(Component.translatable(e.reason.translationKey), true);
    }

    static void onRequestLibrary(RequestLibrary msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        session(ctx.get()).ifPresent(usb -> LibraryService.sendLibrary(player, usb));
        // Explicit initial snapshot request from the opening menu prevents a packet arriving before its screen exists.
        if(player!=null&&player.containerMenu instanceof TurntableMenu menu&&menu.stillValid(player)
                &&player.level().getBlockEntity(menu.pos()) instanceof TurntableBlockEntity t)t.sendStateTo(player);
    }

    static void onEditTrack(EditTrack msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        Optional<UUID> usb = session(ctx.get());
        if (usb.isEmpty()) {
            return;
        }
        UsbLibrary lib = DJStorage.usb(usb.get());
        try {
            switch (msg.op()) {
                case RENAME -> lib.rename(msg.trackId(), msg.text());
                case DELETE -> lib.delete(msg.trackId());
                case MOVE -> lib.move(msg.trackId(), msg.index());
                case PLAYLIST_ADD, PLAYLIST_REMOVE -> {
                    lib.get(msg.trackId());
                    DJStorage.playlists().change(player.getUUID(), usb.get(), msg.text(), msg.trackId(), msg.op() == Packets.EditOp.PLAYLIST_ADD);
                }
                case METADATA -> {String[] parts=msg.text().split("\\t",2);lib.setMetadata(msg.trackId(),parts[0],parts.length>1?parts[1]:"");}
                case GRID -> {
                    try { lib.setGrid(msg.trackId(), Double.parseDouble(msg.text()), msg.index()); }
                    catch (NumberFormatException ignored) {}
                }
            }
        } catch (LibraryException e) {
            refuse(player, e);
        }
        LibraryService.sendLibrary(player, usb.get());
    }

    static void onStartDownload(StartDownload msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if(player==null)return;
        if(msg.url().startsWith("local:") ? !player.hasPermissions(2) : (!fr.killian.djparties.DJConfig.allowDownload || fr.killian.djparties.DJConfig.downloadOpsOnly && !player.hasPermissions(2))){
            player.displayClientMessage(Component.translatable("djparties.error.download_disabled"),true); return;
        }
        session(ctx.get()).ifPresent(usb -> DownloadService.start(player, usb, msg.url()));
    }

    static void onSetCue(SetCue msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        Optional<UUID> usb = session(ctx.get());
        if (usb.isEmpty()) {
            return;
        }
        try {
            var track = DJStorage.usb(usb.get()).get(msg.trackId());
            DJStorage.cues().set(player.getUUID(), msg.trackId(), msg.slot(), Math.min(track.durationMs(), msg.positionMs()));
        } catch (LibraryException e) {
            refuse(player, e);
        }
        LibraryService.sendLibrary(player, usb.get());
    }

    static void onEjectUsb(EjectUsb msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null && player.containerMenu instanceof ComputerMenu menu) {
            ComputerBlock.ejectTo(player.level(), menu.pos(), player);
        } else if (player != null && player.containerMenu instanceof TurntableMenu menu && menu.stillValid(player)) {
            TurntableBlock.ejectTo(player.level(), menu.pos(), player);
        }
    }

    static void onRequestWave(RequestWave msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        session(ctx.get()).ifPresent(usb -> LibraryService.sendWave(player, usb, msg.trackId()));
    }

    static void onRequestAudio(RequestAudio msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) {
            return;
        }
        if (msg.pos() == null) {
            session(ctx.get()).ifPresent(usb -> AudioSender.enqueue(player, usb, msg.trackId()));
            return;
        }
        // Auditeur : seulement une piste actuellement chargee sur une platine proche.
        if (player.level().isLoaded(msg.pos())
                && player.level().getBlockEntity(msg.pos()) instanceof TurntableBlockEntity t) {
            MixState s = t.state();
            if (t.canHear(player, 8) && s.usbId != null
                    && (msg.trackId().equals(s.a.trackId) || msg.trackId().equals(s.b.trackId))) {
                AudioSender.enqueue(player, s.usbId, msg.trackId());
            }
        }
    }

    static void onAutoPlay(Packets.AutoPlay msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null && player.containerMenu instanceof TurntableMenu menu && menu.stillValid(player)
                && player.level().getBlockEntity(menu.pos()) instanceof TurntableBlockEntity t
                && t.isOperator(player.getUUID())) t.setAutoPlay(msg.enabled(), msg.fadeSeconds(), msg.playlist(), player.getUUID(),msg.pro());
    }

    static void onMixUpdate(MixUpdate msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null && player.containerMenu instanceof TurntableMenu menu && menu.containerId==msg.menuId() && menu.stillValid(player)
                && player.level().getBlockEntity(menu.pos()) instanceof TurntableBlockEntity t) {
            t.applyFromDj(player, msg.sequence(),msg.patch());
        }
    }

    private ServerHandlers() {}
}
