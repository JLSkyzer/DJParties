package fr.killian.djparties.menu;

import java.util.Optional;
import java.util.UUID;

/**
 * Un menu ouvert sur une cle USB. Le serveur ne croit jamais un identifiant de cle venu du client :
 * il le relit ici, dans le menu que ce joueur a reellement ouvert.
 */
public interface UsbSession {
    /** Cle lue maintenant (cote serveur) ; vide si elle n'est plus la. */
    Optional<UUID> usbId();
}
