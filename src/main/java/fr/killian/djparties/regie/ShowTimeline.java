package fr.killian.djparties.regie;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Ordres de rappel de scène attachés à un morceau. */
public final class ShowTimeline {
    public static final int MAX_CUES = 128;
    public record Cue(String track, long ms, int scene) {}
    private final List<Cue> cues = new ArrayList<>();
    private String previousTrack = "";
    private long previousMs = -1;
    public List<Cue> cues() { return List.copyOf(cues); }
    public boolean add(Cue cue) {
        if (cue.track().isBlank() || cue.track().length()>40 || cue.ms()<0 || cue.ms()>600000 || cue.scene()<0 || cue.scene()>=Network.SCENES) return false;
        cues.removeIf(c -> c.track().equals(cue.track()) && c.ms()==cue.ms());
        if (cues.size() >= MAX_CUES) return false;
        cues.add(cue);
        cues.sort(Comparator.comparing(Cue::track).thenComparingLong(Cue::ms));
        return true;
    }
    public void remove(String track,long ms) { cues.removeIf(c -> c.track().equals(track) && c.ms()==ms); }
    public void reset() { previousTrack=""; previousMs=-1; }
    /** Après une avance/reprise, ne déclenche que le dernier état pertinent, jamais une rafale d'effets. */
    public int advance(String track,long ms) {
        long from = track.equals(previousTrack) && ms>=previousMs ? previousMs : -1;
        int result=-1;
        for(Cue c:cues) if(c.track().equals(track)&&c.ms()>from&&c.ms()<=ms) result=c.scene();
        previousTrack=track; previousMs=ms; return result;
    }
}
