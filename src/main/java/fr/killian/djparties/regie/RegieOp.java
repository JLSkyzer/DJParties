package fr.killian.djparties.regie;

/** Les ordres qu'un operateur peut envoyer. Le serveur controle chacun (droits, bornes, portee) : le client ne decide de rien. */
public enum RegieOp {
    /** a = effet (0 a 4), b = mode */
    SET_EFFECT,
    /** a = groupe (0 a 7), b = mode */
    SET_GROUP,
    /** a = 1 arret d'urgence, 0 le leve */
    EMERGENCY,
    /** a = emplacement (0 a 3) */
    SCENE_SAVE,
    SCENE_LOAD,
    /** s = identifiant de l'appareil */
    REMOVE_DEVICE,
    /** s = identifiant, texte = nouveau nom (separes par un tabulateur) */
    RENAME_DEVICE,
    /** s = identifiant, a = groupe */
    SET_DEVICE_GROUP,
    /** s = identifiant : un essai d'une seconde, pour reconnaitre l'appareil */
    TEST_DEVICE,
    /** a = 1 : tout joueur peut piloter */
    OPEN_ACCESS,
    /** s = nom d'un joueur connecte */
    ADD_GUEST,
    /** s = identifiant du joueur */
    REMOVE_GUEST,
    /** s = nouveau nom de la regie */
    RENAME_NETWORK, SCENE_NAME, SHOW_ADD, SHOW_REMOVE, SHOW_ENABLE, SET_STYLE;

    public static RegieOp byOrdinal(int i) {
        RegieOp[] all = values();
        return i >= 0 && i < all.length ? all[i] : null;
    }
}
