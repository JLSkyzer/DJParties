package fr.killian.djparties.dsp;
import fr.killian.djparties.dj.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SpatialAudioTest {
    @Test void soundFollowsSpeakersAndDoesNotStackPastUnity() {
        var s=new SpeakerSpec(100,50,100,1f,64,0,1);
        assertTrue(SpatialAudio.within(List.of(s),100,50,105,8));
        assertFalse(SpatialAudio.within(List.of(s),0,50,0,8));
        var h=SpatialAudio.hear(List.of(s,s),100,50,100,0);
        assertEquals(1,h.gain(),0.01); assertEquals(1,h.bass(),0.01);
    }
}
