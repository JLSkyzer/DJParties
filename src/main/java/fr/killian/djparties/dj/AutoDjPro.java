package fr.killian.djparties.dj;

import fr.killian.djparties.storage.TrackInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;

/** Server-authoritative DJ performer. Acts on the same DeckState controls as a human; no client-side random effects. */
public final class AutoDjPro {
    private final ArrayList<TrackInfo> pending=new ArrayList<>();
    private Function<TrackInfo,byte[]> analysis=t->new byte[0];
    private AutoDjPlanner.Profile current,next;
    private AutoDjPlanner.Plan plan;
    private int active,preferredMs;
    private long progress,length,accentRemaining,lastPhrase=-1;
    private boolean fading,loopStarted,loopReleased;
    private int played;

    public void start(MixState mix,List<TrackInfo> queue,int preferred,Function<TrackInfo,byte[]> bands){
        stop(mix);
        this.analysis=bands==null?t->new byte[0]:bands;
        preferredMs=Math.max(1000,Math.min(30000,preferred));
        LinkedHashMap<String,TrackInfo> unique=new LinkedHashMap<>();
        for(TrackInfo t:queue)if(t!=null&&!t.id().isBlank()&&t.durationMs()>=500)unique.putIfAbsent(t.id(),t);
        pending.addAll(unique.values());if(pending.isEmpty())return;
        active=mix.crossfader<=0?0:1;DeckState d=mix.deck(active);
        TrackInfo first=pending.stream().filter(t->d.playing&&t.id().equals(d.trackId)).findFirst().orElse(pending.get(0));
        boolean keep=d.playing&&d.trackId.equals(first.id());pending.remove(first);current=profile(first);
        if(!keep){load(d,current,AutoDjPlanner.firstCue(current));d.playing=true;}
        else{d.loop=false;d.scratch=false;d.scratchRate=0;neutral(d);d.keyLock=true;d.trim=AutoDjPlanner.trim(first);}
        mix.crossfader=active==0?-1:1;mix.autoPlay=true;mix.autoPro=true;played=1;lastPhrase=-1;
        preload(mix);
    }
    private AutoDjPlanner.Profile profile(TrackInfo t){byte[] b;try{b=analysis.apply(t);}catch(RuntimeException e){b=new byte[0];}return new AutoDjPlanner.Profile(t,b);}
    private void preload(MixState mix){
        DeckState out=mix.deck(active),standby=mix.deck(1-active);
        standby.playing=false;standby.scratch=false;standby.scratchRate=0;standby.loop=false;neutral(standby);
        int pick=AutoDjPlanner.chooseNext(current.track(),out.tempo,pending);
        if(pick<0){next=null;plan=null;standby.trackId="";standby.durationMs=0;standby.positionMs=0;standby.seekSerial++;mix.nextTitle="";mix.queuedTracks=0;mix.autoStatus="FINAL";return;}
        next=profile(pending.remove(pick));plan=AutoDjPlanner.plan(current,next,out.positionMs,out.tempo,preferredMs);
        load(standby,next,plan.cueMs());standby.tempo=plan.incomingTempo();standby.gain=.8f;
        mix.nextTitle=next.track().title();mix.queuedTracks=pending.size()+1;mix.autoStatus="PREP "+plan.style().name();
    }
    private static void load(DeckState d,AutoDjPlanner.Profile p,long cue){
        TrackInfo t=p.track();d.trackId=t.id();d.durationMs=t.durationMs();d.bpm=t.bpm();d.beatOffsetMs=t.beatOffsetMs();
        d.positionMs=Math.min(Math.max(0,cue),d.durationMs);d.seekSerial++;d.playing=false;d.scratch=false;d.scratchRate=0;d.loop=false;
        d.quantize=true;d.keyLock=true;d.tempo=1f;d.gain=.8f;d.trim=AutoDjPlanner.trim(t);neutral(d);
    }
    private static void neutral(DeckState d){d.low=d.mid=d.high=d.filter=d.echo=d.reverb=d.flanger=d.fxAmount=0;d.fxMode=0;d.fxBeats=.25f;d.echoBeats=.75f;d.echoFeedback=.45f;}
    public void stop(MixState mix){
        if(mix.autoPro){for(int i=0;i<2;i++){DeckState d=mix.deck(i);d.loop=false;d.scratch=false;d.scratchRate=0;neutral(d);}mix.autoPlay=false;mix.autoPro=false;mix.autoStatus="";mix.nextTitle="";mix.queuedTracks=0;}
        pending.clear();current=null;next=null;plan=null;fading=false;progress=0;length=0;accentRemaining=0;lastPhrase=-1;played=0;loopStarted=false;loopReleased=false;
    }
    /** dt is the already-bounded server transport interval, independent of the client frame rate. */
    public void tick(MixState mix,long dt){
        if(!mix.autoPlay||!mix.autoPro||current==null)return;
        dt=Math.max(1,Math.min(1000,dt));DeckState out=mix.deck(active),in=mix.deck(1-active);
        if(!fading){
            if(next==null){if(!out.playing){stop(mix);return;}accent(mix,out,dt);return;}
            if(out.playing&&out.positionMs<plan.startMs()){accent(mix,out,dt);return;}
            begin(mix,out,in);
        }
        progress+=dt;
        double t=Math.min(1,progress/(double)length);
        perform(mix,out,in,t);
        if(progress>=length||!out.playing||!in.playing){
            out.playing=false;out.loop=false;out.scratch=false;neutral(out);in.loop=false;neutral(in);in.gain=.8f;
            active=1-active;mix.crossfader=active==0?-1:1;current=next;next=null;plan=null;fading=false;played++;lastPhrase=-1;accentRemaining=0;
            if(!in.playing&&in.positionMs>=in.durationMs){ // pathological very short file or tick catch-up: move on rather than stall
                if(pending.isEmpty()){stop(mix);return;}
                TrackInfo tNext=pending.remove(0);current=profile(tNext);load(in,current,AutoDjPlanner.firstCue(current));in.playing=true;
            }
            preload(mix);
        }
    }
    private void begin(MixState mix,DeckState out,DeckState in){
        accentRemaining=0;neutral(out);neutral(in);out.loop=false;out.scratch=false;
        if(plan.beatMatched()){
            in.tempo=plan.incomingTempo();long aligned=BeatGrid.matchPhase(plan.cueMs(),in.bpm,in.beatOffsetMs,out.positionMs,out.bpm,out.beatOffsetMs);
            in.positionMs=Math.min(Math.max(0,in.durationMs-250),aligned);in.seekSerial++;
        }
        in.playing=true;in.loop=false;in.keyLock=true;out.keyLock=true;in.gain=.76f;in.low=-.8f;in.filter=.25f;
        long remain=(long)Math.max(250,(out.durationMs-out.positionMs)/Math.max(.01,out.tempo));
        length=Math.max(250,Math.min(plan.fadeMs(),remain));
        fading=true;progress=0;loopStarted=false;loopReleased=false;
        mix.autoStatus=plan.style().name()+" START";
    }
    /** Smooth deterministic gestures. Bass handoff prevents both kick drums at full gain. */
    private void perform(MixState mix,DeckState out,DeckState in,double t){
        double k=smooth(t);mix.crossfader=(float)(active==0?-1+2*k:1-2*k);
        out.gain=(float)(.8-.15*smooth(range(t,.62,1)));in.gain=(float)(.76+.04*k);
        in.low=(float)(-.88*(1-smooth(range(t,.38,.78))));out.low=(float)(-.9*smooth(range(t,.22,.62)));
        in.mid=(float)(-.18*(1-k));out.mid=(float)(-.2*smooth(range(t,.6,1)));
        in.high=(float)(-.1*(1-k));out.high=(float)(-.22*smooth(range(t,.62,1)));
        in.filter=(float)(.32*(1-smooth(range(t,.12,.8))));out.filter=(float)(-.55*smooth(range(t,.52,1)));
        out.echo=(float)(.32*bump(t,.65,.95));out.reverb=(float)(.13*bump(t,.55,1));out.echoFeedback=.38f;out.echoBeats=.75f;
        in.reverb=(float)(.1*bump(t,0,.4));in.echo=0;out.flanger=0;in.flanger=0;out.fxMode=0;out.fxAmount=0;in.fxMode=0;in.fxAmount=0;
        // Hold the rhythmic intro during the first part of a roll/filter transition; always release before bass handoff.
        if(plan.useLoop()&&!loopStarted&&!loopReleased&&t<.35){
            long start=BeatGrid.nearest(in.positionMs,in.bpm,in.beatOffsetMs),end=start+Math.round(plan.loopBeats()*BeatGrid.period(in.bpm));
            if(start>=0&&end<in.durationMs&&end-start>=100&&length>=3500){in.positionMs=start;in.seekSerial++;in.loopStartMs=start;in.loopEndMs=end;in.loop=true;loopStarted=true;}
            else loopReleased=true;
        }
        if(t>=.45&&!loopReleased){in.loop=false;loopReleased=true;}
        switch(plan.style()){
            case BLEND -> {if(t>.7){out.fxMode=4;out.fxAmount=(float)(.18*bump(t,.7,.98));}mix.autoStatus="BLEND EQ";}
            case FILTER -> {out.filter=(float)(-.86*smooth(range(t,.2,.9)));in.filter=(float)(.68*(1-smooth(range(t,.35,.85))));out.fxMode=4;out.fxAmount=(float)(.2*bump(t,.25,.7));mix.autoStatus=in.loop?"FILTER LOOP":"FILTER SWAP";}
            case ECHO -> {out.echo=(float)(.52*bump(t,.15,.98));out.echoFeedback=.55f;out.fxMode=2;out.fxAmount=(float)(.28*bump(t,.43,.84));in.filter=(float)(.48*(1-smooth(range(t,.42,.95))));mix.autoStatus="ECHO OUT";}
            case ROLL -> {
                out.fxMode=2;out.fxBeats=.25f;out.fxAmount=(float)(.38*bump(t,.36,.78));
                in.fxMode=3;in.fxAmount=(float)(.16*bump(t,.42,.82));out.echo=(float)(.4*bump(t,.6,.98));
                mix.autoStatus=in.loop?"ROLL LOOP":"ROLL RELEASE";
            }
        }
        if(t>=.92){in.low=in.mid=in.high=in.filter=0;in.fxMode=0;in.fxAmount=0;in.reverb=0;in.loop=false;}
    }
    /** Brief restrained accent at an observed energy change on an eight-beat boundary. */
    private void accent(MixState mix,DeckState d,long dt){
        if(accentRemaining>0){accentRemaining=Math.max(0,accentRemaining-dt);if(accentRemaining==0){neutral(d);mix.autoStatus=plan==null?"FINAL":"PREP "+plan.style().name();}return;}
        if(!current.analyzed()||!d.playing||BeatGrid.period(d.bpm)==0||d.positionMs<6000||d.durationMs-d.positionMs<8000)return;
        long phrase=Math.floorDiv(BeatGrid.index(d.positionMs,d.bpm,d.beatOffsetMs),8);
        if(phrase<=lastPhrase)return;lastPhrase=phrase;if(phrase<1||phrase%2!=0)return;
        long beat=Math.max(1,Math.round(BeatGrid.period(d.bpm))),at=Math.max(0,Math.round(d.beatOffsetMs+phrase*8*BeatGrid.period(d.bpm)));
        if(Math.abs(d.positionMs-at)>beat)return;
        double before=current.energy(at-4*beat,at),after=current.energy(at,at+4*beat);
        if(before<0||after<0||Math.abs(after-before)<.09)return;
        d.fxMode=after>before?2:1;d.fxBeats=.5f;d.fxAmount=.19f;d.echo=.12f;d.reverb=.08f;accentRemaining=Math.max(250,Math.round(2*beat/Math.max(.01,d.tempo)));mix.autoStatus=after>before?"BEAT ACCENT":"GATE ACCENT";
    }
    public int played(){return played;}
    public AutoDjPlanner.Plan currentPlan(){return plan;}
    private static double range(double t,double a,double b){return Math.max(0,Math.min(1,(t-a)/(b-a)));}
    private static double smooth(double t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
    private static double bump(double t,double a,double b){if(t<=a||t>=b)return 0;double x=(t-a)/(b-a);return Math.sin(Math.PI*x);}
}
