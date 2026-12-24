package fr.killian.djparties.dj;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AutoDjPerformanceTest {
    @Test void constantEnergyStillGetsDenseVariedOnBeatPerformance(){
        var track=AutoDjProTest.track("steady",160_000,120,"C",-18);
        var profile=AutoDjProTest.profile(track,135);
        var events=AutoDjPerformance.plan(profile,0,148_000,1,true);
        assertTrue(events.size()>=12,"a steady track must not be left untouched");
        assertTrue(events.stream().map(AutoDjPerformance.Event::gesture).distinct().count()>=10);
        long previous=-8000;
        for(var e:events){assertEquals(0,e.at()%4000);assertTrue(e.at()-previous>=8000);assertTrue(e.at()+e.beats()*500<=148000);previous=e.at();}
        assertTrue(AutoDjPerformance.plan(new AutoDjPlanner.Profile(track,new byte[0]),0,148000,1,false).size()>=12);
        assertTrue(AutoDjPerformance.plan(AutoDjProTest.profile(track,0),0,148000,1,true).isEmpty(),"honor analyzed silence");
    }
    @Test void everyFullTrackReceivesActualLiveControlsAndFinishes(){
        var a=AutoDjProTest.track("a",150_000,120,"C",-18);var b=AutoDjProTest.track("b",145_000,122,"Am",-19);var c=AutoDjProTest.track("c",140_000,96,"F#",-17);
        var dj=new AutoDjPro();var state=new MixState();dj.start(state,List.of(a,b,c),8000,t->AutoDjProTest.bands(t.durationMs(),140));
        var seen=new HashSet<String>();var types=new HashSet<String>();var counts=new HashMap<String,Integer>();String last="";int loops=0,jumps=0;boolean wasLoop=false;int oldSeek=0;String oldTrack="";
        for(int i=0;i<18000&&state.autoPlay;i++){
            AutoDjProTest.transport(state,50);dj.tick(state,50);var d=state.deck(state.crossfader<0?0:1);String status=state.autoStatus;
            if(d.playing)seen.add(d.trackId);
            if(status.startsWith("LIVE ")){
                if(!status.equals(last)){types.add(status);counts.merge(d.trackId,1,Integer::sum);}
                if(d.loop&&!wasLoop)loops++;
                if(d.trackId.equals(oldTrack)&&d.seekSerial!=oldSeek&&(status.contains("JUMP")||status.contains("CUE")))jumps++;
                assertTrue(d.gain<=1&&d.gain>=0&&Math.abs(d.filter)<=1&&d.fxAmount<=1&&d.echo<=1);
            }
            last=status;wasLoop=d.loop;oldSeek=d.seekSerial;oldTrack=d.trackId;
        }
        assertFalse(state.autoPlay,"must finish even with repeats");assertEquals(Set.of("a","b","c"),seen);assertTrue(counts.values().stream().allMatch(n->n>=8),counts.toString());assertEquals(3,counts.size());assertTrue(types.size()>=10);assertTrue(loops>=3);assertTrue(jumps>=3);assertFalse(state.a.loop||state.b.loop);assertEquals(0,state.a.fxAmount);assertEquals(0,state.b.fxAmount);
    }
    @Test void stopDuringPerformanceDoesNotSeekOrLeaveEffect(){
        var a=AutoDjProTest.track("a",160000,120,"C",-18);var s=new MixState();var dj=new AutoDjPro();dj.start(s,List.of(a),8000,t->AutoDjProTest.bands(t.durationMs(),140));
        for(int i=0;i<600&&!s.a.loop;i++){AutoDjProTest.transport(s,50);dj.tick(s,50);}
        assertTrue(s.a.loop&&s.autoStatus.startsWith("LIVE"));long pos=s.a.positionMs;dj.stop(s);assertEquals(pos,s.a.positionMs);assertFalse(s.a.loop||s.autoPlay);assertTrue(s.a.playing);assertEquals(0,s.a.fxAmount);assertEquals(0,s.a.filter);
    }
}