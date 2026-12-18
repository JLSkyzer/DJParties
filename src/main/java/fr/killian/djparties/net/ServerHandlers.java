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
            }
        } catch (LibraryException e) {
            refuse(player, e);
        }
        LibraryService.sendLibrary(player, usb.get());
    }

    static void onStartDownload(StartDownload msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        session(ctx.get()).ifPresent(usb -> DownloadService.start(player, usb, msg.url()));
    }

    static void onSetCue(SetCue msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        Optional<UUID> usb = session(ctx.get());
        if (usb.isEmpty()) {
            return;
        }
        try {
            DJStorage.usb(usb.get()).get(msg.trackId());
            DJStorage.cues().set(player.getUUID(), msg.trackId(), msg.slot(), msg.positionMs());
        } catch (LibraryException e) {
            refuse(player, e);
        }
        LibraryService.sendLibrary(player, usb.get());
    }

    static void onEjectUsb(EjectUsb msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null && player.containerMenu instanceof ComputerMenu menu) {
            ComputerBlock.ejectTo(player.level(), menu.pos(), player);
        } else if (player != null && player.containerMenu instanceof TurntableMenu menu) {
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
        if (player.level().isLoaded(msg.pos()) && player.distanceToSqr(Vec3.atCenterOf(msg.pos())) <= 160.0 * 160.0
                && player.level().getBlockEntity(msg.pos()) instanceof TurntableBlockEntity t) {
            MixState s = t.state();
            if (s.usbId != null && (msg.trackId().equals(s.a.trackId) || msg.trackId().equals(s.b.trackId))) {
                AudioSender.enqueue(player, s.usbId, msg.trackId());
            }
        }
    }

    static void onMixUpdate(MixUpdate msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null && player.containerMenu instanceof TurntableMenu menu
                && player.level().getBlockEntity(menu.pos()) instanceof TurntableBlockEntity t) {
            t.applyFromDj(player, msg.state());
        }
    }

    private ServerHandlers() {}
}
