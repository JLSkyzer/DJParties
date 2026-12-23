package fr.killian.djparties.client.audio;
import java.util.Properties;
import java.nio.file.Files;
import net.minecraftforge.fml.loading.FMLPaths;
/** Remappable GLFW keyboard shortcuts, only interpreted by the DJ screen. */
public final class DjKeys {
    private final Properties config=new Properties();
    public void load(){
        config.setProperty("playActive","32");config.setProperty("playA","81");config.setProperty("playB","69");
        config.setProperty("syncA","65");config.setProperty("syncB","68");
        config.setProperty("cueA","85");config.setProperty("cueB","73");config.setProperty("brake","66");
        for(int i=1;i<=8;i++)config.setProperty("pad"+i,Integer.toString(48+i));
        try{
            var p=FMLPaths.GAMEDIR.get().resolve("djparties-keybindings.properties");
            if(Files.isRegularFile(p)){try(var r=Files.newBufferedReader(p)){config.load(r);}}
            else try(var w=Files.newBufferedWriter(p)){config.store(w,"DJParties GLFW key codes; Shift chooses deck B for pads.");}
        }catch(Exception ignored){}
    }
    public boolean is(String action,int key){try{return Integer.parseInt(config.getProperty(action,"-1"))==key;}catch(NumberFormatException e){return false;}}
    public int pad(int key){for(int i=1;i<=8;i++)if(is("pad"+i,key))return i-1;return -1;}
}
