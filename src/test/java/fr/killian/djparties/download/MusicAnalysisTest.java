package fr.killian.djparties.download;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class MusicAnalysisTest {
    @Test void analyzesBandsAndRms(){
        int rate=AudioAnalysis.SAMPLE_RATE;short[] pcm=new short[rate*4];
        for(int i=0;i<pcm.length;i++)pcm[i]=(short)(0.5*32767*Math.sin(2*Math.PI*110*i/rate));
        var result=MusicAnalysis.analyze(pcm);
        assertEquals(120,result.bands().length);
        assertEquals(-9.03,result.rmsDb(),0.15);
        assertFalse(result.key().isBlank());
    }
}
