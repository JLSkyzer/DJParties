package fr.killian.djparties;

import fr.killian.djparties.storage.Limits;
import net.minecraftforge.common.ForgeConfigSpec;

/** Configuration du serveur : {@code config/djparties-common.toml} (creee au premier demarrage). */
public final class DJConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.IntValue MAX_TRACKS;
    private static final ForgeConfigSpec.IntValue MAX_MINUTES;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("bibliotheque");
        MAX_TRACKS = b.comment("Nombre maximal de sons par cle USB (1 a " + Limits.ABSOLUTE_MAX_TRACKS + ").")
                .defineInRange("maxTracksPerUsb", Limits.DEFAULT_MAX_TRACKS, 1, Limits.ABSOLUTE_MAX_TRACKS);
        MAX_MINUTES = b.comment("Duree maximale d'un son, en minutes (1 a " + Limits.ABSOLUTE_MAX_MINUTES + "). Chaque minute pese ~10 Mo de memoire chez chaque auditeur pendant la lecture.")
                .defineInRange("maxTrackMinutes", Limits.DEFAULT_MAX_MINUTES, 1, Limits.ABSOLUTE_MAX_MINUTES);
        b.pop();
        SPEC = b.build();
    }

    /** Recopie la configuration chargee dans {@link Limits} (au chargement et a chaque rechargement du fichier). */
    public static void apply() {
        Limits.set(MAX_TRACKS.get(), MAX_MINUTES.get());
    }

    private DJConfig() {}
}
