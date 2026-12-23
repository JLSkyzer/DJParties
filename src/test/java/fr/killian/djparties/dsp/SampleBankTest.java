package fr.killian.djparties.dsp;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SampleBankTest {
    @Test void newSerialTriggersExactlyOneOriginalSample(){
        SampleBank b=new SampleBank(44100);
        float[] l=new float[44100],r=new float[44100];
        b.render(0,0,1,l,r,l.length);assertEquals(0,l[100],1e-8);
        b.render(1,0,1,l,r,l.length);double power=0;for(float x:l)power+=x*x;assertTrue(power>1);
        java.util.Arrays.fill(l,0);b.render(1,0,1,l,r,l.length);power=0;for(float x:l)power+=x*x;assertEquals(0,power,1e-8);
    }
}
