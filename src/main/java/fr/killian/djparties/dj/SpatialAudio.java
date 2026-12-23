package fr.killian.djparties.dj;
import java.util.List;

/** Une seule horloge audio par platine ; les contributions des enceintes sont normalisees. */
public final class SpatialAudio {
    public record Hearing(float gain, float pan, float bass) {}
    public static boolean within(List<SpeakerSpec> speakers,double x,double y,double z,int margin) {
        return speakers.stream().anyMatch(s -> s.distanceSquared(x,y,z) <= (s.radius()+margin)*(double)(s.radius()+margin));
    }
    public static Hearing hear(List<SpeakerSpec> speakers,double x,double y,double z,float yaw) {
        double rightX=-Math.cos(Math.toRadians(yaw)), rightZ=-Math.sin(Math.toRadians(yaw));
        double power=0, sum=0, pan=0, bass=0;
        for (SpeakerSpec s:speakers) {
            double dist=Math.sqrt(s.distanceSquared(x,y,z));
            if (dist>=s.radius() || s.gain()<=0) continue;
            double near=Math.max(0,Math.min(1,1-(dist-3)/Math.max(1,s.radius()-3)));
            double dx=x-s.x()-0.5, dz=z-s.z()-0.5;
            double horizontal=Math.hypot(dx,dz);
            double forward=s.facing()==0?dz:s.facing()==1?-dx:s.facing()==2?-dz:dx;
            double directivity=s.kind()==1 || horizontal<0.01 ? 1 : 0.35+0.65*Math.max(0,forward/horizontal);
            double g=near*near*s.gain()*directivity;
            power+=g*g; sum+=g;
            if(horizontal>0.01)pan+=g*(-dx*rightX-dz*rightZ)/horizontal;
            if(s.kind()==1)bass+=g;
        }
        return sum<=0 ? new Hearing(0,0,0): new Hearing((float)Math.min(1,Math.sqrt(power)),(float)Math.max(-1,Math.min(1,pan/sum)),(float)(bass/sum));
    }
    private SpatialAudio() {}
}
