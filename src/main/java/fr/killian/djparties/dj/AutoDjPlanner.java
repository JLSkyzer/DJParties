package fr.killian.djparties.dj;

import fr.killian.djparties.storage.TrackInfo;
import java.util.List;
import java.util.Locale;

/** Pure, deterministic musical planning. Band bins are the actual 100 ms analysis saved with the track. */
public final class AutoDjPlanner {
    public enum Style { BLEND, FILTER, ROLL, ECHO }
    public record Profile(TrackInfo track, byte[] bands) {
        public Profile { if(track==null)throw new IllegalArgumentException("track"); bands=bands==null?new byte[0]:java.util.Arrays.copyOf(bands,Math.min(bands.length,18000)); }
        @Override public byte[] bands(){return bands.clone();}
        public boolean analyzed(){return bands.length>=30 && bands.length/3*100L>=Math.max(1000,track.durationMs()/2);}
        /** Mean normalized band energy, not LUFS and not a claimed exact section classifier. */
        public double energy(long from,long to){
            if(!analyzed())return -1;
            int a=(int)Math.max(0,Math.min(bands.length/3,from/100));
            int b=(int)Math.max(a,Math.min(bands.length/3,(to+99)/100));
            if(b<=a)return -1;
            double sum=0;
            for(int i=a*3;i<b*3;i++)sum+=Byte.toUnsignedInt(bands[i])/255.0;
            return sum/((b-a)*3);
        }
        public double bass(long from,long to){
            if(!analyzed())return -1;
            int a=(int)Math.max(0,Math.min(bands.length/3,from/100));
            int b=(int)Math.max(a,Math.min(bands.length/3,(to+99)/100));
            if(b<=a)return -1;
            double sum=0;for(int i=a;i<b;i++)sum+=Byte.toUnsignedInt(bands[i*3])/255.0;
            return sum/(b-a);
        }
    }
    public record Plan(Style style,long startMs,long cueMs,long fadeMs,float incomingTempo,boolean beatMatched,boolean useLoop,int loopBeats) {}
    private static final String[] NOTES={"C","C#","D","D#","E","F","F#","G","G#","A","A#","B"};
    private record Key(int note,boolean minor) {}
    private static Key key(String raw){
        if(raw==null||raw.isBlank())return null;
        String s=raw.trim().replace('♯','#').replace('♭','b');boolean minor=s.endsWith("m");if(minor)s=s.substring(0,s.length()-1);
        if(s.length()==2&&s.charAt(1)=='b'){
            String base=s.substring(0,1).toUpperCase(Locale.ROOT);for(int i=0;i<NOTES.length;i++) if(NOTES[i].equals(base))return new Key(Math.floorMod(i-1,12),minor);
        }
        for(int i=0;i<NOTES.length;i++)if(NOTES[i].equalsIgnoreCase(s))return new Key(i,minor);return null;
    }
    /** 0 = identical/relative, .25 = adjacent fifth, .7 = unknown, 1 = distant. */
    public static double harmonicDistance(String a,String b){
        Key x=key(a),y=key(b);if(x==null||y==null)return .7;
        int d=Math.floorMod(y.note-x.note,12);
        if(x.minor==y.minor&&(d==0))return 0;
        if(x.minor!=y.minor && (x.minor?d==3:d==9))return 0;
        if(x.minor==y.minor&&(d==5||d==7))return .25;
        return 1;
    }
    private static boolean valid(TrackInfo t){return BeatGrid.period(t.bpm())>0;}
    public static float rate(TrackInfo out,TrackInfo in,float outTempo){
        if(!valid(out)||!valid(in))return 1;
        double r=out.bpm()*outTempo/in.bpm();return r>=DeckState.TEMPO_MIN&&r<=DeckState.TEMPO_MAX?(float)r:1;
    }
    public static boolean canMatch(TrackInfo out,TrackInfo in,float outTempo){
        if(!valid(out)||!valid(in))return false;double r=out.bpm()*outTempo/in.bpm();return r>=DeckState.TEMPO_MIN&&r<=DeckState.TEMPO_MAX;
    }
    /** Choose within the next six entries, preserving a nearby playlist order on ties. */
    public static int chooseNext(TrackInfo out,float outTempo,List<TrackInfo> pending){
        int best=-1;double score=Double.POSITIVE_INFINITY;
        for(int i=0;i<Math.min(pending.size(),6);i++){
            TrackInfo in=pending.get(i);if(in.durationMs()<500)continue;
            boolean match=canMatch(out,in,outTempo);
            double tempo=valid(out)&&valid(in)?Math.abs(Math.log(out.bpm()*outTempo/in.bpm()))*3:0.65;
            double level=out.rmsDb()<0&&in.rmsDb()<0?Math.min(1,Math.abs(out.rmsDb()-in.rmsDb())/18.0):.2;
            double s=(match?0:1.6)+tempo+harmonicDistance(out.musicalKey(),in.musicalKey())*.85+level*.2+i*.075;
            if(s<score){score=s;best=i;}
        }
        return best;
    }
    /** Beat-aligned non-silent introduction whenever actual analysis exists. */
    public static long firstCue(Profile p){
        TrackInfo t=p.track();double beat=BeatGrid.period(t.bpm());long dur=Math.max(0,t.durationMs());
        if(beat==0||dur<1500)return 0;
        long base=Math.min(Math.max(0,t.beatOffsetMs()),Math.min(2000,dur/4));
        if(!p.analyzed())return base;
        long limit=Math.min(16000,dur/5),step=Math.max(1,Math.round(beat*4));
        for(long at=base;at<=limit;at+=step){long end=Math.min(dur,at+step);if(p.energy(at,end)>=.14)return at;}
        return base;
    }
    public static Plan plan(Profile outgoing,Profile incoming,long position,float outTempo,int preferredMs){
        TrackInfo a=outgoing.track(),b=incoming.track();long dur=Math.max(0,a.durationMs());double beat=BeatGrid.period(a.bpm());
        boolean sync=canMatch(a,b,outTempo);float incomingTempo=rate(a,b,outTempo);double key=harmonicDistance(a.musicalKey(),b.musicalKey());
        long cue=firstCue(incoming);double inEnergy=incoming.energy(cue,cue+Math.max(1000,Math.round(BeatGrid.period(b.bpm())*8)));
        double outEnergy=outgoing.energy(Math.max(0,dur-12000),Math.max(0,dur-2000));
        boolean energyRise=inEnergy>=0&&outEnergy>=0&&inEnergy-outEnergy>.08;
        Style style=!sync?Style.ECHO:key>=.95?Style.FILTER:energyRise?Style.ROLL:Style.BLEND;
        long desired=Math.max(1000,Math.min(30000,preferredMs));
        if(style==Style.ECHO)desired=Math.min(desired,4000);
        if(beat>0&&sync){double bar=beat*4/Math.max(.01,outTempo);int bars=(int)Math.max(1,Math.min(8,Math.round(desired/bar)));desired=Math.round(bar*bars);}
        long inAvailable=(long)Math.max(250,(b.durationMs()-cue)/Math.max(.01,incomingTempo));
        desired=Math.max(250,Math.min(desired,inAvailable));
        long target=Math.max(0,dur-Math.round(desired*outTempo)-250);
        long start=target;
        if(beat>0){
            double phrase=beat*8;long origin=Math.max(0,a.beatOffsetMs());
            start=Math.max(0,Math.round(origin+Math.floor((target-origin)/phrase)*phrase));
            // Look at nearby phrase starts only; prefer a less busy boundary, not a random seek.
            if(outgoing.analyzed()&&start>Math.round(phrase)){
                long earlier=Math.max(0,start-Math.round(phrase));double cur=outgoing.energy(start,start+Math.round(beat*4));double prev=outgoing.energy(earlier,earlier+Math.round(beat*4));
                if(earlier>dur*.58&&prev>=0&&cur>=0&&prev+.12<cur)start=earlier;
            }
        }
        // Never start a transition before the current position, nor spend a whole short track in a fade.
        start=Math.max(Math.max(0,position),Math.min(start,Math.max(0,dur-250)));
        if(start>dur)start=dur;
        long remaining=(long)Math.max(250,(dur-start)/Math.max(.01,outTempo));
        long fade=Math.max(250,Math.min(desired,remaining));
        // A brief beat hold on a compatible rhythmic intro gives a harmonic filter-swap time to breathe.
        // Only use analysis with real energy and only when at least one full repeat fits before release.
        int loopBeats=0;
        if(sync&&fade>=3500&&incoming.analyzed()&&inEnergy>=.12&&(style==Style.ROLL||style==Style.FILTER)){
            loopBeats=style==Style.ROLL?4:2;double beatMs=BeatGrid.period(b.bpm())/incomingTempo;
            while(loopBeats>0&&loopBeats*beatMs*1.1>fade*.45)loopBeats/=2;
        }
        return new Plan(style,start,cue,fade,incomingTempo,sync,loopBeats>0,loopBeats);
    }
    /** Gentle RMS-based trim; unknown metadata leaves the control neutral. */
    public static float trim(TrackInfo t){double db=t.rmsDb();if(!Double.isFinite(db)||db>=0||db<=-65)return 1f;return (float)Math.max(.72,Math.min(1.22,Math.pow(10,(-18-db)/20)));}
    private AutoDjPlanner(){}
}
