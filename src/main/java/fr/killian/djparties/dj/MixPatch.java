package fr.killian.djparties.dj;

/** Field-level DJ gesture: avoids overwriting untouched controls and the server's moving clock. */
public record MixPatch(int global,int aMask,int bMask,MixState values) {
    public static final int CROSS=1,MASTER=2,RADIUS=4,GLOBAL_ALL=7;
    public static final int LOAD=1,PLAY=2,SEEK=4,TEMPO=8,GAIN=16,LOW=32,MID=64,HIGH=128,FILTER=256,
            LOOP=512,ECHO=1024,REVERB=2048,FLANGER=4096,SCRATCH=8192,QUANT=16384,KEY=32768,
            BRAKE=65536,TRIM=131072,SAMPLE=262144,SAMPLE_LEVEL=524288,FX_MODE=1048576,FX_AMOUNT=2097152,
            FX_BEATS=4194304,ECHO_BEATS=8388608,ECHO_FEEDBACK=16777216,DECK_ALL=(1<<25)-1;
    public MixPatch {
        global &= GLOBAL_ALL; aMask &= DECK_ALL; bMask &= DECK_ALL;
        values=values.copy();
    }
    public boolean empty(){return (global|aMask|bMask)==0;}
    public static MixPatch between(MixState from,MixState to){
        int g=0;
        if(from.crossfader!=to.crossfader)g|=CROSS;
        if(from.master!=to.master)g|=MASTER;
        if(from.radius!=to.radius)g|=RADIUS;
        return new MixPatch(g,deckDiff(from.a,to.a),deckDiff(from.b,to.b),to);
    }
    private static int deckDiff(DeckState x,DeckState y){
        int m=0;
        if(!x.trackId.equals(y.trackId))m|=LOAD;
        if(x.playing!=y.playing)m|=PLAY;
        if(x.seekSerial!=y.seekSerial)m|=SEEK;
        if(x.tempo!=y.tempo)m|=TEMPO;if(x.gain!=y.gain)m|=GAIN;
        if(x.low!=y.low)m|=LOW;if(x.mid!=y.mid)m|=MID;if(x.high!=y.high)m|=HIGH;if(x.filter!=y.filter)m|=FILTER;
        if(x.loop!=y.loop||x.loopStartMs!=y.loopStartMs||x.loopEndMs!=y.loopEndMs)m|=LOOP;
        if(x.echo!=y.echo)m|=ECHO;if(x.reverb!=y.reverb)m|=REVERB;if(x.flanger!=y.flanger)m|=FLANGER;
        if(x.scratch!=y.scratch||x.scratchRate!=y.scratchRate)m|=SCRATCH;
        if(x.quantize!=y.quantize)m|=QUANT;if(x.keyLock!=y.keyLock)m|=KEY;if(x.brakeMs!=y.brakeMs)m|=BRAKE;if(x.trim!=y.trim)m|=TRIM;
        if(x.sampleSerial!=y.sampleSerial)m|=SAMPLE;if(x.sampleLevel!=y.sampleLevel)m|=SAMPLE_LEVEL;
        if(x.fxMode!=y.fxMode)m|=FX_MODE;if(x.fxAmount!=y.fxAmount)m|=FX_AMOUNT;
        if(x.fxBeats!=y.fxBeats)m|=FX_BEATS;if(x.echoBeats!=y.echoBeats)m|=ECHO_BEATS;if(x.echoFeedback!=y.echoFeedback)m|=ECHO_FEEDBACK;
        return m;
    }
    public void applyTo(MixState target){
        if((global&CROSS)!=0)target.crossfader=values.crossfader;
        if((global&MASTER)!=0)target.master=values.master;
        if((global&RADIUS)!=0)target.radius=values.radius;
        applyDeck(target.a,values.a,aMask);applyDeck(target.b,values.b,bMask);
    }
    private static void applyDeck(DeckState d,DeckState v,int m){
        boolean load=(m&LOAD)!=0;
        if(load){d.trackId=v.trackId;d.durationMs=v.durationMs;d.bpm=v.bpm;d.beatOffsetMs=v.beatOffsetMs;
            d.playing=v.playing;d.positionMs=v.positionMs;d.loop=v.loop;d.loopStartMs=v.loopStartMs;d.loopEndMs=v.loopEndMs;
            d.scratch=false;d.scratchRate=0;}
        // A gesture targeted at a track which another operator has since replaced cannot seek/loop the new track.
        if(d.trackId.equals(v.trackId)){
            if((m&PLAY)!=0){d.playing=v.playing;if(v.playing&&d.positionMs>=d.durationMs-50)d.positionMs=0;}
            if((m&SEEK)!=0){d.positionMs=v.positionMs;}
            if(load||(m&SEEK)!=0)d.seekSerial++;
            if((m&LOOP)!=0){d.loop=v.loop;d.loopStartMs=v.loopStartMs;d.loopEndMs=v.loopEndMs;}
            if((m&SCRATCH)!=0){d.scratch=v.scratch;d.scratchRate=v.scratchRate;d.positionMs=v.positionMs;}
        }
        if((m&TEMPO)!=0)d.tempo=v.tempo;if((m&GAIN)!=0)d.gain=v.gain;
        if((m&LOW)!=0)d.low=v.low;if((m&MID)!=0)d.mid=v.mid;if((m&HIGH)!=0)d.high=v.high;if((m&FILTER)!=0)d.filter=v.filter;
        if((m&ECHO)!=0)d.echo=v.echo;if((m&REVERB)!=0)d.reverb=v.reverb;if((m&FLANGER)!=0)d.flanger=v.flanger;
        if((m&QUANT)!=0)d.quantize=v.quantize;if((m&KEY)!=0)d.keyLock=v.keyLock;if((m&BRAKE)!=0)d.brakeMs=v.brakeMs;if((m&TRIM)!=0)d.trim=v.trim;
        if((m&SAMPLE)!=0){d.samplePad=v.samplePad;d.sampleSerial++;}if((m&SAMPLE_LEVEL)!=0)d.sampleLevel=v.sampleLevel;
        if((m&FX_MODE)!=0)d.fxMode=v.fxMode;if((m&FX_AMOUNT)!=0)d.fxAmount=v.fxAmount;
        if((m&FX_BEATS)!=0)d.fxBeats=v.fxBeats;if((m&ECHO_BEATS)!=0)d.echoBeats=v.echoBeats;if((m&ECHO_FEEDBACK)!=0)d.echoFeedback=v.echoFeedback;
    }
}
