package fr.killian.djparties.net;

import fr.killian.djparties.menu.RegieMenu;
import fr.killian.djparties.regie.RegieOp;
import fr.killian.djparties.regie.RegieService;
import fr.killian.djparties.regie.RegieSnapshot;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Paquets de la regie. Le serveur ne fait confiance qu'au menu ouvert par le joueur : l'identifiant de regie du paquet n'est jamais lu. */
public final class RegiePackets {
    /** Un ordre d'operateur. */
    public record Command(int op, int a, int b, String text) {
        void encode(FriendlyByteBuf buf) {
            buf.writeByte(op);
            buf.writeVarInt(a);
            buf.writeVarInt(b);
            buf.writeUtf(text, 120);
        }

        static Command decode(FriendlyByteBuf buf) {
            return new Command(buf.readByte(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(120));
        }
    }

    /** L'etat complet de la regie, diffuse par le serveur. */
    public record State(RegieSnapshot snapshot) {
        void encode(FriendlyByteBuf buf) {
            snapshot.encode(buf);
        }

        static State decode(FriendlyByteBuf buf) {
            return new State(RegieSnapshot.decode(buf));
        }
    }

    static void onCommand(Command msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null && player.containerMenu instanceof RegieMenu menu) {
            RegieService.command(player.server, player, menu.network(), RegieOp.byOrdinal(msg.op()), msg.a(), msg.b(), msg.text());
        }
    }

    private RegiePackets() {}
}
