package fr.killian.djparties.download;
/** Analyse musicale légère côté serveur : chroma, niveau RMS dBFS et formes d'onde par bandes. */
public final class MusicAnalysis {
    public record Result(String key,double rmsDb,byte[] bands) {}
    private static final String[] NOTES={"C","C#","D","D#","E","F","F#","G","G#","A","A#","B"};
    private static final double[] MAJOR={6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88},
            MINOR={6.33,2.68,3.52,5.38,2.60,3.53,2.54,4.75,3.98,2.69,3.34,3.17};
    public static Result analyze(short[] pcm){
        int sr=AudioAnalysis.SAMPLE_RATE;
        int n=(int)Math.ceil(pcm.length*10.0/sr);
        float[] energy=new float[n*3];double total=0,l=0,h=0;float max=1e-8f;
        for(int i=0;i<pcm.length;i++){
            double x=pcm[i]/32768.0;total+=x*x;
            l+=0.10*(x-l);h+=0.72*(x-h);
            int bin=(int)(i*10L/sr)*3;
            energy[bin]+=(float)(l*l);energy[bin+1]+=(float)((h-l)*(h-l));energy[bin+2]+=(float)((x-h)*(x-h));
        }
        for(int i=0;i<energy.length;i++){energy[i]=(float)Math.sqrt(energy[i]/(sr/10.0));max=Math.max(max,energy[i]);}
        byte[] rgb=new byte[energy.length];for(int i=0;i<rgb.length;i++)rgb[i]=(byte)Math.round(255*Math.sqrt(energy[i]/max));
        double rms=20*Math.log10(Math.max(1e-8,Math.sqrt(total/Math.max(1,pcm.length))));
        double[] chroma=new double[12];int window=2048;
        double[] hann=new double[window];for(int i=0;i<window;i++)hann[i]=0.5-0.5*Math.cos(2*Math.PI*i/(window-1));
        for(int start=sr;start+window<pcm.length;start+=sr*4){
            for(int midi=36;midi<84;midi++){
                double hz=440*Math.pow(2,(midi-69)/12.0), coefficient=2*Math.cos(2*Math.PI*hz/sr);
                double a=0,b=0;
                for(int i=0;i<window;i++){double x=pcm[start+i]/32768.0*hann[i];double c=x+coefficient*a-b;b=a;a=c;}
                chroma[midi%12]+=Math.sqrt(Math.max(0,a*a+b*b-coefficient*a*b));
            }
        }
        double sum=0;for(double v:chroma)sum+=v;
        String key="";double best=-Double.MAX_VALUE;
        if(sum>0.001)for(int note=0;note<12;note++)for(int mode=0;mode<2;mode++){
            double[] profile=mode==0?MAJOR:MINOR;double score=0;
            for(int j=0;j<12;j++)score+=chroma[(note+j)%12]*profile[j];
            if(score>best){best=score;key=NOTES[note]+(mode==0?"":"m");}
        }
        return new Result(key,rms,rgb);
    }
    private MusicAnalysis(){}
}
