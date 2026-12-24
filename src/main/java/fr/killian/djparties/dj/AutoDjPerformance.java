package fr.killian.djparties.dj;

import java.util.ArrayList;
import java.util.List;

/** A phrase-level performance of existing recorded material, independent from the outgoing transition. */
public final class AutoDjPerformance {
    enum Gesture { LOOP, FILTER, ROLL, JUMP, GATE, PHASER, CUE_REPLAY, EQ_BREAK, ECHO, FLANGER, SPACE, TEASE }
    record Event(long at, Gesture gesture, int beats, double energy, double change) {}
    private static final Gesture[] ORDER={Gesture.LOOP,Gesture.FILTER,Gesture.ROLL,Gesture.JUMP,Gesture.GATE,Gesture.PHASER,
            Gesture.CUE_REPLAY,Gesture.EQ_BREAK,Gesture.ECHO,Gesture.FLANGER,Gesture.SPACE,Gesture.TEASE};
    private List<Event> events=List.of();
    private int index;
    private Event event;
    private long elapsed,duration,loopEnd,standbyCue;
    private boolean teasing,looping;
    private int made;

    /** Select a boundary from adjoining eight-beat phrases by actual energy, with a reliable rhythmic fallback. */
    static List<Event> plan(AutoDjPlanner.Profile profile,long start,long stop,int trackNumber,boolean canTease){
        var track=profile.track();double beat=BeatGrid.period(track.bpm());
        if(beat<=0||stop-start<8*beat)return List.of();
        long first=Math.max(8,((long)Math.ceil((Math.max(start+Math.round(beat*8),6000)-track.beatOffsetMs())/(8*beat)))*8);
        long end=Math.min(stop-Math.round(beat*8),track.durationMs()-Math.round(beat*8));
        List<Event> result=new ArrayList<>();int phase=0;
        for(long i=first;i<first+4096&&track.beatOffsetMs()+i*beat<=end;i+=16){
            // Look at this and the following phrase only, avoiding overlapping events and silence.
            long at=Math.round(track.beatOffsetMs()+i*beat),candidate=Math.round(track.beatOffsetMs()+(i+8)*beat);
            double e=profile.energy(at,at+Math.round(8*beat)),before=profile.energy(at-Math.round(4*beat),at);
            double ce=profile.energy(candidate,candidate+Math.round(8*beat)),cb=profile.energy(candidate-Math.round(4*beat),candidate);
            if(candidate<=end&&ce>=.06&&(e>=0&&e<.04||ce>=0&&cb>=0&&before>=0&&Math.abs(ce-cb)>Math.abs(e-before)+.08)){at=candidate;e=ce;before=cb;i+=8;}
            if(e>=0&&e<.035)continue; // real silent break: preserve it instead of forcing an effect
            Gesture g=ORDER[Math.floorMod(phase+Math.max(0,trackNumber-1)*3,ORDER.length)];phase++;
            if(g==Gesture.TEASE&&!canTease)g=Gesture.ECHO;
            double delta=e>=0&&before>=0?e-before:0;
            // Adapt the character of a sweep near energy rises/drops; do not make diversity dependent on large deltas.
            if(g==Gesture.FILTER&&delta<-.12)g=Gesture.EQ_BREAK;
            int beats=switch(g){case LOOP,CUE_REPLAY,EQ_BREAK,FILTER,SPACE,TEASE->8;case JUMP->4;default->4;};
            if(at+Math.round(beat*beats)<=stop)result.add(new Event(at,g,beats,e,delta));
        }
        return List.copyOf(result);
    }
    void prepare(AutoDjPlanner.Profile profile,long start,long stop,int trackNumber,boolean canTease){
        events=plan(profile,start,stop,trackNumber,canTease);index=0;event=null;elapsed=duration=0;looping=teasing=false;made=0;
    }
    int made(){return made;}
    boolean active(){return event!=null;}
    /** Execute each scheduled gesture once, even when a loop or cue replays an earlier position. */
    void tick(MixState mix,DeckState a,DeckState b,int activeDeck,long dt,AutoDjPlanner.Plan transition,String idle){
        if(event!=null){
            elapsed+=dt;
            if(elapsed>=duration){finish(mix,a,b,activeDeck);mix.autoStatus=idle;return;}
            apply(mix,a,b,activeDeck,elapsed/(double)duration);return;
        }
        while(index<events.size()&&a.positionMs-events.get(index).at()>Math.max(1200,BeatGrid.period(a.bpm)*2))index++;
        if(index>=events.size())return;
        Event next=events.get(index);if(a.positionMs<next.at())return;
        index++;event=next;elapsed=0;double beat=BeatGrid.period(a.bpm);duration=Math.max(350,Math.round(next.beats()*beat/Math.max(.01,a.tempo)));
        if(next.gesture()==Gesture.LOOP){
            long start=BeatGrid.nearest(next.at(),a.bpm,a.beatOffsetMs);long end=start+Math.round(2*beat);
            if(end<a.durationMs&&end-start>=100){a.loopStartMs=start;a.loopEndMs=end;a.positionMs=start;a.seekSerial++;a.loop=true;looping=true;loopEnd=end;}
        }else if(next.gesture()==Gesture.JUMP||next.gesture()==Gesture.CUE_REPLAY){
            int back=next.gesture()==Gesture.JUMP?4:8;long cue=BeatGrid.nearest(Math.max(0,next.at()-Math.round(back*beat)),a.bpm,a.beatOffsetMs);
            if(cue<next.at()&&cue>=0){a.positionMs=cue;a.seekSerial++;}
        }else if(next.gesture()==Gesture.TEASE&&transition!=null&&transition.beatMatched()&&b.hasTrack()){
            standbyCue=transition.cueMs();long aligned=BeatGrid.matchPhase(standbyCue,b.bpm,b.beatOffsetMs,a.positionMs,a.bpm,a.beatOffsetMs);
            b.positionMs=Math.max(0,Math.min(b.durationMs-250,aligned));b.seekSerial++;b.playing=true;b.keyLock=true;b.gain=.7f;b.low=-1;b.filter=.55f;teasing=true;
        }
        made++;mix.autoStatus="LIVE "+next.gesture().name().replace('_',' ');apply(mix,a,b,activeDeck,.015);
    }
    private void apply(MixState mix,DeckState a,DeckState b,int activeDeck,double t){
        // Smooth attacks/releases; enough depth to be audible, never silent entire bars.
        float env=(float)Math.min(1,Math.min(t/.17,(1-t)/.18));env=Math.max(0,env);
        a.low=a.mid=a.high=a.filter=a.echo=a.reverb=a.flanger=a.fxAmount=0;a.fxMode=0;
        a.gain=.94f;
        switch(event.gesture()){
            case LOOP -> {a.filter=(float)(.6*env*t);a.low=-.45f*env;a.echo=.18f*env;if(t>.48){a.fxMode=2;a.fxAmount=.55f*env;a.fxBeats=t>.75?.125f:.25f;}}
            case FILTER -> {a.filter=(event.change()>=0?.88f:-.86f)*env;a.low=-.65f*env;a.echo=.28f*env;}
            case ROLL -> {a.fxMode=2;a.fxBeats=t>.65?.125f:t>.3?.25f:.5f;a.fxAmount=.84f*env;a.echo=.35f*env;a.echoBeats=.25f;}
            case JUMP -> {a.echo=.34f*env;a.echoBeats=.5f;a.fxMode=2;a.fxBeats=.5f;a.fxAmount=.55f*env;}
            case GATE -> {a.fxMode=1;a.fxBeats=t>.5?.25f:.5f;a.fxAmount=.86f*env;a.high=.18f*env;a.reverb=.19f*env;}
            case PHASER -> {a.fxMode=4;a.fxBeats=.5f;a.fxAmount=.75f*env;a.flanger=.46f*env;a.filter=-.22f*env;}
            case CUE_REPLAY -> {a.echo=.52f*env;a.echoBeats=.5f;a.mid=-.28f*env;a.reverb=.32f*env;}
            case EQ_BREAK -> {a.low=-.98f*env;a.high=.2f*env;a.mid=-.35f*env;a.filter=.42f*env;a.reverb=.24f*env;}
            case ECHO -> {a.echo=.72f*env;a.echoBeats=t>.5?.5f:1f;a.echoFeedback=.56f;a.filter=.48f*env;a.low=-.55f*env;}
            case FLANGER -> {a.flanger=.80f*env;a.high=-.28f*env;a.fxMode=4;a.fxAmount=.31f*env;}
            case SPACE -> {a.reverb=.65f*env;a.echo=.45f*env;a.echoBeats=.75f;a.mid=-.35f*env;a.filter=-.40f*env;}
            case TEASE -> {if(teasing){mix.crossfader=(activeDeck==0?-1:1)*(1-.68f*env);b.gain=.82f;b.low=-.92f;b.filter=.58f-.38f*env;b.echo=.30f*env;a.low=-.30f*env;}else{a.echo=.55f*env;a.reverb=.37f*env;}}
        }
    }
    void finish(MixState mix,DeckState a,DeckState b,int activeDeck){
        if(looping){a.loop=false;a.positionMs=Math.min(a.durationMs-1,loopEnd);a.seekSerial++;}
        if(teasing){b.playing=false;b.positionMs=standbyCue;b.seekSerial++;b.low=b.filter=b.echo=b.reverb=b.flanger=b.mid=b.high=b.fxAmount=0;b.fxMode=0;mix.crossfader=activeDeck==0?-1:1;}
        a.low=a.mid=a.high=a.filter=a.echo=a.reverb=a.flanger=a.fxAmount=0;a.fxMode=0;a.fxBeats=.25f;a.echoBeats=.75f;a.echoFeedback=.45f;a.gain=.94f;
        event=null;elapsed=duration=0;looping=teasing=false;
    }
    void cancel(MixState mix,DeckState a,DeckState b,int activeDeck){
        if(event!=null){looping=false;a.loop=false;finish(mix,a,b,activeDeck);}
    }
    void clear(){events=List.of();index=0;event=null;elapsed=duration=0;looping=teasing=false;made=0;}
}