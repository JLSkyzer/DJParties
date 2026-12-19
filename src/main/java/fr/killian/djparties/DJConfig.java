package fr.killian.djparties;

import fr.killian.djparties.storage.Limits;
import net.minecraftforge.common.ForgeConfigSpec;

/** Configuration du serveur : {@code config/djparties-common.toml} (creee au premier demarrage). */
public final class DJConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.IntValue MAX_TRACKS;
    private static final ForgeConfigSpec.IntValue MAX_MINUTES;
    private static final ForgeConfigSpec.IntValue LINK_RANGE, RACK_RANGE, MAX_DEVICES, EFFECT_SECONDS;
    private static final ForgeConfigSpec.BooleanValue FLAME_HURTS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("bibliotheque");
        MAX_TRACKS = b.comment("Nombre maximal de sons par cle USB (1 a " + Limits.ABSOLUTE_MAX_TRACKS + ").")
                .defineInRange("maxTracksPerUsb", Limits.DEFAULT_MAX_TRACKS, 1, Limits.ABSOLUTE_MAX_TRACKS);
        MAX_MINUTES = b.comment("Duree maximale d'un son, en minutes (1 a " + Limits.ABSOLUTE_MAX_MINUTES + "). Chaque minute pese ~10 Mo de memoire chez chaque auditeur pendant la lecture.")
                .defineInRange("maxTrackMinutes", Limits.DEFAULT_MAX_MINUTES, 1, Limits.ABSOLUTE_MAX_MINUTES);
        b.pop();
        b.push("regie");
        LINK_RANGE = b.comment("Portee sans fil de la console de regie, en blocs.").defineInRange("linkRange", 64, 8, 512);
        RACK_RANGE = b.comment("Portee d'un rack de liaison (qui doit lui-meme etre a portee de la console), en blocs.").defineInRange("rackRange", 128, 8, 1024);
        MAX_DEVICES = b.comment("Nombre maximal d'appareils lies a une regie.").defineInRange("maxDevices", 64, 1, 512);
        EFFECT_SECONDS = b.comment("Un effet laisse en marche continue s'arrete seul apres ce nombre de secondes (securite).").defineInRange("effectMaxSeconds", 120, 5, 3600);
        FLAME_HURTS = b.comment("Le lance-feu enflamme les creatures devant lui. Il ne pose et ne detruit jamais de bloc, quel que soit ce reglage.").define("flameHurts", false);
        b.pop();
        SPEC = b.build();
    }

    /** Recopie la configuration chargee dans {@link Limits} (au chargement et a chaque rechargement du fichier). */
    public static void apply() {
        Limits.set(MAX_TRACKS.get(), MAX_MINUTES.get());
        fr.killian.djparties.regie.RegieSettings.linkRange = LINK_RANGE.get();
        fr.killian.djparties.regie.RegieSettings.rackRange = RACK_RANGE.get();
        fr.killian.djparties.regie.RegieSettings.maxDevices = MAX_DEVICES.get();
        fr.killian.djparties.regie.RegieSettings.effectMaxSeconds = EFFECT_SECONDS.get();
        fr.killian.djparties.regie.RegieSettings.flameHurts = FLAME_HURTS.get();
    }

    private DJConfig() {}
}
