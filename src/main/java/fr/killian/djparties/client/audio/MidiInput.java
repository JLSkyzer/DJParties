package fr.killian.djparties.client.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.sound.midi.*;
import java.util.Properties;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraftforge.fml.loading.FMLPaths;

/** Optional MIDI input. Opens only when explicitly enabled from the DJ screen.
 * Remappable CC/note numbers in djparties-midi.properties, no system settings touched. */
public final class MidiInput implements AutoCloseable {
    public record Control(boolean note,int channel,int number,int value){}
    private final ConcurrentLinkedQueue<Control> queue=new ConcurrentLinkedQueue<>();
    private MidiDevice device;
    private Transmitter transmitter;
    private int index=-1;
    private String label="MIDI OFF";
    private final Properties config=new Properties();
    private static final String[] DEFAULTS={"crossfader=7","master=8","gain=9","tempo=10","low=11","mid=12","high=13","filter=14","fx=15","play=36","sync=37","pad1=40","pad2=41","pad3=42","pad4=43","pad5=44","pad6=45","pad7=46","pad8=47"};
    public MidiInput(){
        for(String row:DEFAULTS){String[] s=row.split("=");config.setProperty(s[0],s[1]);}
    }
    public String label(){return label;}
    public boolean active(){return device!=null;}
    public boolean bound(String name,int number){try{return Integer.parseInt(config.getProperty(name,"-1"))==number;}catch(NumberFormatException e){return false;}}
    public Control poll(){return queue.poll();}
    public void next(){
        closeDevice();
        try{
            Path p=FMLPaths.GAMEDIR.get().resolve("djparties-midi.properties");
            if(Files.isRegularFile(p)){try(var r=Files.newBufferedReader(p)){config.load(r);}}
            else try(var w=Files.newBufferedWriter(p)){config.store(w,"DJParties MIDI mapping: channels 1 / 2 = decks A / B; change CC and note numbers.");}
            List<MidiDevice.Info> choices=new ArrayList<>();
            for(MidiDevice.Info info:MidiSystem.getMidiDeviceInfo()){
                MidiDevice probe=MidiSystem.getMidiDevice(info);
                if(!(probe instanceof Sequencer)&&probe.getMaxTransmitters()!=0)choices.add(info);
            }
            index++;
            if(index>=choices.size()){index=-1;label=choices.isEmpty()?"NO MIDI":"MIDI OFF";return;}
            device=MidiSystem.getMidiDevice(choices.get(index));device.open();transmitter=device.getTransmitter();
            transmitter.setReceiver(new Receiver(){
                public void send(MidiMessage msg,long timestamp){
                    if(msg instanceof ShortMessage s && queue.size()<256){
                        if(s.getCommand()==ShortMessage.CONTROL_CHANGE)queue.add(new Control(false,s.getChannel(),s.getData1(),s.getData2()));
                        else if(s.getCommand()==ShortMessage.NOTE_ON&&s.getData2()>0)queue.add(new Control(true,s.getChannel(),s.getData1(),s.getData2()));
                    }
                }
                public void close(){}
            });
            label=choices.get(index).getName();
        }catch(Exception e){closeDevice(); label="MIDI ERROR";}
    }
    private void closeDevice(){if(transmitter!=null)transmitter.close();if(device!=null)device.close();transmitter=null;device=null;queue.clear();}
    @Override public void close(){closeDevice();label="MIDI OFF";}
}
