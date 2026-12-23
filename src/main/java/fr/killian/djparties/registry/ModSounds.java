package fr.killian.djparties.registry;
import fr.killian.djparties.DJParties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(ForgeRegistries.SOUND_EVENTS,DJParties.MOD_ID);
    private static RegistryObject<SoundEvent> register(String name){
        return SOUNDS.register(name,()->SoundEvent.createVariableRangeEvent(new ResourceLocation(DJParties.MOD_ID,name)));
    }
    public static final RegistryObject<SoundEvent> SMOKE=register("stage.smoke"), SPARK=register("stage.spark"),
        WATER=register("stage.water"), FLAME=register("stage.flame"), CONFETTI=register("stage.confetti");
    private ModSounds(){}
}
