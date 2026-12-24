package fr.killian.djparties.dj;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class MixPatchTest {
 @Test void distinctControlsDoNotOverwriteEachOther(){
  var base=new MixState();var x=base.copy();var y=base.copy();x.a.low=-.8f;x.crossfader=.6f;y.a.high=.7f;y.b.gain=.3f;
  var actual=base.copy();MixPatch.between(base,x).applyTo(actual);MixPatch.between(base,y).applyTo(actual);
  assertEquals(-.8f,actual.a.low);assertEquals(.7f,actual.a.high);assertEquals(.3f,actual.b.gain);assertEquals(.6f,actual.crossfader);
 }
 @Test void aStaleVolumeChangeDoesNotRewindOrReplaceTrack(){
  var base=new MixState();base.a.trackId="old";base.a.positionMs=1000;var wish=base.copy();wish.a.gain=.2f;wish.a.positionMs=1500;
  var actual=base.copy();actual.a.trackId="new";actual.a.positionMs=6500;MixPatch.between(base,wish).applyTo(actual);
  assertEquals("new",actual.a.trackId);assertEquals(6500,actual.a.positionMs);assertEquals(.2f,actual.a.gain);
 }
 @Test void sequentialSeekEventsGetDistinctAuthoritativeCounters(){
  var base=new MixState();base.a.trackId="x";var wish=base.copy();wish.a.seekSerial++;wish.a.positionMs=2000;
  var actual=base.copy();actual.a.seekSerial=9;MixPatch.between(base,wish).applyTo(actual);MixPatch.between(base,wish).applyTo(actual);
  assertEquals(11,actual.a.seekSerial);assertEquals(2000,actual.a.positionMs);actual.a.trackId="replacement";actual.a.positionMs=500;MixPatch.between(base,wish).applyTo(actual);assertEquals(500,actual.a.positionMs);
 }
 @Test void localClockAloneIsNotAGesture(){var x=new MixState();var y=x.copy();y.a.positionMs=5000;assertTrue(MixPatch.between(x,y).empty());}
}
