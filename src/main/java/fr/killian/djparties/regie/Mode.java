package fr.killian.djparties.regie;

/**
 * Mode d'un effet ou d'un groupe de lumieres.
 * OFF eteint ; ON allume en continu ; BEAT = a chaque temps de la musique ; BAR = a chaque mesure (4 temps) ;
 * ALT (lumieres) = un groupe sur deux, en alternance a chaque temps ; STROBE (lumieres) = clignotement rapide.
 */
public enum Mode {
    OFF, ON, BEAT, BAR, ALT, STROBE, BASS, MID, HIGH;

    public static final Mode[] FOR_EFFECTS = {OFF, ON, BEAT, BAR};
    public static final Mode[] FOR_LIGHTS = {OFF, ON, BEAT, ALT, STROBE};

    public static Mode byOrdinal(int i) {
        Mode[] all = values();
        return i >= 0 && i < all.length ? all[i] : OFF;
    }

    public boolean allowedForEffects() {
        return this == OFF || this == ON || this == BEAT || this == BAR;
    }

    public boolean allowedForLights() {
        return this != BAR;
    }

    public boolean needsBeat() {
        return this == BEAT || this == BAR || this == ALT || this == BASS || this == MID || this == HIGH;
    }
}
