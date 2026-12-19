package fr.killian.djparties.client.audio;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class ClientTurntablesTest {
    /** Ouvrir l'ecran de la platine pendant qu'on l'ecoute ne doit pas recreer le mixeur (c'etait la micro-coupure). */
    @Test
    void reopeningTheScreenKeepsTheSameMixerSession() {
        BlockPos pos = new BlockPos(1, 2, 3);
        try {
            MixSession first = ClientTurntables.local(pos);
            first.demote();                       // ecran ferme : la session continue comme celle d'un auditeur
            assertFalse(first.isLocal());
            MixSession again = ClientTurntables.local(pos);
            assertSame(first, again, "la session qui joue deja est reprise, pas recreee");
            assertTrue(again.isLocal());
            assertEquals(1, ClientTurntables.sessionCount());
        } finally {
            ClientTurntables.closeAll();
        }
    }
}
