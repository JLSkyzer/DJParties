package fr.killian.djparties.regie;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ShowTimelineTest {
    @Test void triggersOnlyCrossedCuesAndResetsBetweenTracks(){
        ShowTimeline t=new ShowTimeline();
        assertTrue(t.add(new ShowTimeline.Cue("a",1000,1)));
        assertTrue(t.add(new ShowTimeline.Cue("a",3000,2)));
        assertEquals(-1,t.advance("a",500)); assertEquals(1,t.advance("a",1500)); assertEquals(-1,t.advance("a",1600));
        assertEquals(2,t.advance("a",4000)); assertEquals(-1,t.advance("b",4000));
        assertEquals(2,t.advance("a",4000)); assertEquals(1,t.advance("a",1500));
    }
}
