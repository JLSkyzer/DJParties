package fr.killian.djparties.regie;

/** Ce qu'un appareil lie a une regie peut etre. Les cinq premiers sont des effets (dans l'ordre de l'interface). */
public enum DeviceType {
    SMOKE("smoke", 0xFFCBD5E1), SPARK("spark", 0xFFFBBF24), WATER("water", 0xFF3B82F6), FLAME("flame", 0xFFF97316),
    CONFETTI("confetti", 0xFFEC4899),
    /** Le rack de liaison etend la portee de la console. */
    RACK("rack", 0xFF22D3EE),
    /** Une platine : donne le tempo aux modes « sur le temps ». */
    TURNTABLE("turntable", 0xFFA78BFA),
    /** Toute lumiere : lampe de Simply Light (commutable) ou lumiere de scene. */
    LIGHT("light", 0xFFF59E0B),
    SPEAKER("speaker", 0xFF38BDF8);

    public static final int EFFECT_COUNT = 5;
    public final String id;
    public final int color;

    DeviceType(String id, int color) {
        this.id = id;
        this.color = color;
    }

    public boolean isEffect() {
        return ordinal() < EFFECT_COUNT;
    }

    public static DeviceType byOrdinal(int i) {
        DeviceType[] all = values();
        return i >= 0 && i < all.length ? all[i] : LIGHT;
    }
}
