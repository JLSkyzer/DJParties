package fr.killian.djparties.dsp;

/** Eight original synthesized one-shots. Identical on all clients; no external samples. */
final class SampleBank {
    private final float[][] samples=new float[8][];
    private int serial, cursor, active=-1;
    private boolean initialized;
    SampleBank(double rate){
        for(int p=0;p<8;p++){
            int length=(int)(rate*(p>=6?0.65:p==3?0.08:0.24));
            float[] data=new float[length];long rng=12345+p;double phase=0;
            for(int i=0;i<length;i++){
                double t=i/rate, e=Math.exp(-t*(p==3?60:p>=6?3:12));
                rng=rng*1664525L+1013904223L;double noise=((rng>>>16)&65535)/32768.0-1;
                double f=switch(p){case 0->48+120*Math.exp(-t*28);case 1->180;case 2->260;case 3->6500;case 4->520;case 5->740;case 6->160+1500*t;default->900-850*t;};
                phase+=2*Math.PI*f/rate;
                double v=switch(p){case 0->Math.sin(phase);case 1->0.7*noise+0.3*Math.sin(phase);case 2,3->noise;case 4,5->Math.sin(phase)+0.25*Math.sin(2*phase);default->Math.sin(phase)*0.45+noise*0.3;};
                data[i]=(float)(v*e*Math.min(1,i/64.0)*0.55);
            }samples[p]=data;
        }
    }
    void render(int trigger,int pad,float volume,float[] l,float[] r,int n){
        if(!initialized){initialized=true;serial=trigger;}
        if(trigger!=serial){serial=trigger;active=Math.max(0,Math.min(7,pad));cursor=0;}
        if(active<0)return;
        float[] data=samples[active];
        for(int i=0;i<n&&cursor<data.length;i++,cursor++){float v=data[cursor]*volume;l[i]+=v;r[i]+=v;}
        if(cursor>=data.length)active=-1;
    }
}
