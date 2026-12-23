package fr.killian.djparties.regie;

/** Reglages de la regie (config/djparties-common.toml, section [regie]). Valeurs par defaut quand la configuration n'est pas chargee (tests). */
public final class RegieSettings {
    public static volatile int linkRange = 64;
    public static volatile int rackRange = 128;
    public static volatile int maxDevices = 64;
    public static volatile int effectMaxSeconds = 120;
    public static volatile boolean flameHurts = false;
    public static volatile boolean allowStrobe=true;

    public static void reset() {
        linkRange = 64;
        rackRange = 128;
        maxDevices = 64;
        effectMaxSeconds = 120;
        flameHurts = false;
        allowStrobe=true;
    }

    private RegieSettings() {}
}
