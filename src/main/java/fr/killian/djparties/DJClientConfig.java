package fr.killian.djparties;
import net.minecraftforge.common.ForgeConfigSpec;
public final class DJClientConfig {
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.DoubleValue VOLUME;
    private static final ForgeConfigSpec.BooleanValue REDUCED,ACOUSTICS;
    public static volatile float volume=1;
    public static volatile boolean reducedEffects=false,acoustics=true;
    static{
        var b=new ForgeConfigSpec.Builder();
        VOLUME=b.comment("Volume de la musique DJ sur ce client, indépendamment du serveur.").defineInRange("volume",1.0,0.0,1.0);
        REDUCED=b.comment("Désactive les faisceaux et particules décoratives animés sur ce client.").define("reducedEffects",false);
        ACOUSTICS=b.comment("Atténuation par murs et réverbération approximative de la salle.").define("roomAcoustics",true);
        SPEC=b.build();
    }
    static void apply(){volume=VOLUME.get().floatValue();reducedEffects=REDUCED.get();acoustics=ACOUSTICS.get();}
    private DJClientConfig(){}
}
