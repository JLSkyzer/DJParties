package fr.killian.djparties.dj;

import fr.killian.djparties.storage.TrackInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AutoDjProTest {
    static TrackInfo track(String id,long time,double bpm,String key,double rms){return new TrackInfo(id,id,time,bpm,10,0,"","",key,rms);}
    static byte[] bands(long time,int energy){byte[] b=new byte[(int)(time/100)*3];Arrays.fill(b,(byte)energy);return b;}
    static AutoDjPlanner.Profile profile(TrackInfo t,int energy){return new AutoDjPlanner.Profile(t,bands(t.durationMs(),energy));}
    static void transport(MixState mix,long dt){
        for(int i=0;i<2;i++){DeckState d=mix.deck(i);if(!d.playing)continue;d.positionMs+=Math.round(dt*d.tempo);
            if(d.loop&&d.positionMs>=d.loopEndMs)d.positionMs=d.loopStartMs+Math.floorMod(d.positionMs-d.loopStartMs,d.loopEndMs-d.loopStartMs);
            if(d.positionMs>=d.durationMs){d.positionMs=d.durationMs;d.playing=false;d.seekSerial++;}}
    }
    @Test void harmonicAndTempoSelectionWorks(){
        TrackInfo a=track("a",60000,120,"C",-18),bad=track("bad",60000,80,"F#",-6),good=track("good",60000,124,"Am",-19);
        assertEquals(0,AutoDjPlanner.harmonicDistance("C","Am"));assertEquals(.25,AutoDjPlanner.harmonicDistance("C","G"));assertEquals(1,AutoDjPlanner.harmonicDistance("C","F#"));
        assertEquals(1,AutoDjPlanner.chooseNext(a,1,List.of(bad,good)));
        assertTrue(AutoDjPlanner.canMatch(a,good,1));assertFalse(AutoDjPlanner.canMatch(a,bad,1));assertEquals(120f/124,AutoDjPlanner.rate(a,good,1),.0001);
    }
    @Test void firstCueUsesActualEnergyAndFallsBackWithoutBands(){
        TrackInfo a=track("a",60000,120,"C",-20);byte[] b=bands(60000,0);Arrays.fill(b,120,b.length,(byte)160);
        long cue=AutoDjPlanner.firstCue(new AutoDjPlanner.Profile(a,b));assertEquals(4000,cue);
        assertEquals(0,AutoDjPlanner.firstCue(new AutoDjPlanner.Profile(a,new byte[0])));
        assertFalse(new AutoDjPlanner.Profile(a,new byte[]{1,2,3}).analyzed());
    }
    @Test void planUsesStyleAndFinitePhraseBoundaries(){
        TrackInfo a=track("a",60000,120,"C",-18),b=track("b",60000,122,"Am",-15),c=track("c",60000,120,"F#",-18),d=track("d",60000,75,"C",-20);
        var roll=AutoDjPlanner.plan(profile(a,50),profile(b,200),0,1,16000);assertEquals(AutoDjPlanner.Style.ROLL,roll.style());assertTrue(roll.useLoop());assertEquals(0,roll.startMs()%4000);assertTrue(roll.startMs()+roll.fadeMs()<=60000);
        assertEquals(AutoDjPlanner.Style.BLEND,AutoDjPlanner.plan(profile(a,140),profile(b,150),0,1,8000).style());
        var filter=AutoDjPlanner.plan(profile(a,140),profile(c,150),0,1,8000);assertEquals(AutoDjPlanner.Style.FILTER,filter.style());assertTrue(filter.useLoop());assertEquals(2,filter.loopBeats());
        var echo=AutoDjPlanner.plan(profile(a,140),profile(d,150),0,1,8000);assertEquals(AutoDjPlanner.Style.ECHO,echo.style());assertFalse(echo.beatMatched());assertTrue(echo.fadeMs()<=4000);
        var shortPlan=AutoDjPlanner.plan(profile(track("x",700,0,"",0),0),profile(track("y",700,0,"",0),0),600,1,16000);assertTrue(shortPlan.fadeMs()>=250);assertTrue(shortPlan.startMs()<=700);
    }
    @Test void rollingTransitionUsesRealControlsAndReleasesLoop(){
        TrackInfo a=track("a",45000,120,"C",-18),b=track("b",45000,122,"Am",-14);MixState s=new MixState();AutoDjPro dj=new AutoDjPro();
        dj.start(s,List.of(a,b),16000,t->bands(t.durationMs(),t.id().equals("a")?40:200));
        assertTrue(s.autoPlay&&s.autoPro);assertEquals("b",s.b.trackId);assertFalse(s.b.playing);assertEquals(1,s.queuedTracks);
        assertEquals(AutoDjPlanner.Style.ROLL,dj.currentPlan().style());s.a.positionMs=dj.currentPlan().startMs();boolean loop=false,release=false,fx=false,eq=false;float previous=-1;
        for(int i=0;i<600&&s.a.playing;i++){transport(s,50);dj.tick(s,50);loop|=s.b.loop;if(loop&&!s.b.loop)release=true;fx|=s.a.fxAmount>0||s.b.fxAmount>0;eq|=s.a.low<0&&s.b.low<0;assertTrue(s.crossfader+1e-5>=previous);previous=s.crossfader;assertTrue(s.a.gain<=1&&s.b.gain<=1&&s.a.echo<=1&&s.b.fxAmount<=1);}
        assertTrue(loop&&release&&fx&&eq,"loop, release, effects and EQ all observed");assertFalse(s.a.playing);assertTrue(s.b.playing);assertFalse(s.b.loop);assertEquals(1,s.crossfader,.001);assertEquals(0,s.b.fxAmount);assertEquals(0,s.b.low);
    }
    @Test void fullPlaylistNoRepeatsAndFinalStop(){
        TrackInfo a=track("a",18000,120,"C",-18),b=track("b",22000,121,"Am",-16),c=track("c",20000,75,"F#",-21);
        MixState s=new MixState();AutoDjPro dj=new AutoDjPro();dj.start(s,List.of(a,b,a,c),8000,t->new byte[0]);
        java.util.Set<String> heard=new java.util.HashSet<>();Map<String,Integer> starts=new HashMap<>();String[] last={"",""};boolean echo=false;
        for(int tick=0;tick<2000&&s.autoPlay;tick++){transport(s,50);dj.tick(s,50);for(int i=0;i<2;i++){DeckState d=s.deck(i);String id=d.playing?d.trackId:"";if(!id.isEmpty()&&!id.equals(last[i])){heard.add(id);starts.merge(id,1,Integer::sum);}last[i]=id;}echo|=s.autoStatus.contains("ECHO");}
        assertFalse(s.autoPlay);assertFalse(s.autoPro);assertEquals(java.util.Set.of("a","b","c"),heard);assertEquals(Map.of("a",1,"b",1,"c",1),starts);assertTrue(echo);assertEquals(0,s.queuedTracks);assertFalse(s.a.loop||s.b.loop);
    }
    @Test void stopDuringLoopReturnsManualControlAndPreservesCurrentPlayback(){
        TrackInfo a=track("a",45000,120,"C",-18),b=track("b",45000,122,"Am",-16);MixState s=new MixState();AutoDjPro dj=new AutoDjPro();dj.start(s,List.of(a,b),16000,t->bands(t.durationMs(),t.id().equals("a")?30:220));
        s.a.positionMs=dj.currentPlan().startMs();dj.tick(s,50);assertTrue(s.b.playing&&s.b.loop);dj.stop(s);assertFalse(s.autoPlay||s.autoPro||s.a.loop||s.b.loop);assertTrue(s.a.playing&&s.b.playing);assertEquals(0,s.b.fxAmount);assertEquals("",s.autoStatus);
    }
    @Test void unknownOrInvalidMetadataDoesNotCreateNonFiniteControls(){
        TrackInfo a=track("a",1200,0,"",Double.NaN),b=track("b",1100,0,"",0);MixState s=new MixState();AutoDjPro dj=new AutoDjPro();dj.start(s,List.of(a,b),8000,t->null);
        for(int i=0;i<150&&s.autoPlay;i++){transport(s,50);dj.tick(s,50);assertTrue(Float.isFinite(s.crossfader)&&Float.isFinite(s.a.tempo)&&Float.isFinite(s.b.trim));}
        assertFalse(s.autoPlay);assertEquals(1,AutoDjPlanner.trim(a));assertEquals(1,AutoDjPlanner.trim(b));
    }
}
