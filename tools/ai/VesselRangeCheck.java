import com.yourname.radaraddon.vessel.PoseWindow;
import com.yourname.radaraddon.vessel.VesselPose;
import org.joml.Quaternionf;
import static com.yourname.radaraddon.vessel.VesselRange.*;

/** Standalone with the vessel package and JOML. The renderer must have a usable root before proxy(). */
public final class VesselRangeCheck {
    private static int checks;
    private static void check(boolean value,String why){
        if(!value)throw new AssertionError(why);
        checks++;
    }

    public static void main(String[] args){
        check(MAX==2500 && RELEASE==2650 && FAST==5 && NEAR==600 && WARM==180,"horizons");
        check(priority(50*50,true)<priority(180*180,false),"moving before handoff");
        check(priority(600*600,false)<priority(601*601,false),"handoff before background");
        check(priority(2500*2500,true)<priority(601*601,false),"motion before distant static");
        check(priority(2500*2500,false)<priority(179*179,false),"near idle work");
        for(int start=128;start<=1024;start+=32){
            check(!proxy(false,start-1,true,start,MAX),"warm only");
            check(proxy(false,start-1,false,start,MAX),"yard lost");
            check(proxy(false,399,false,start,MAX),"unavailable columns");
            check(proxy(false,400,true,start,MAX)==(start<=400),"configured handoff");
            boolean active=false;
            for(int frame=0;frame<=735;frame++){
                double distance=50+frame*200./60;
                active=proxy(active,distance,true,start,MAX);
                check(active==(distance>=start),"outbound");
            }
            for(int i=0;i<40;i++){
                active=proxy(active,start+(i%2==0?1:-1),true,start,MAX);
                check(active,"jitter");
            }
            if(start>20)check(!proxy(true,start-17,true,start,MAX),"return to real");
            check(!proxy(true,2500.01,false,start,4096),"held outside draw limit");
        }
        var window=new PoseWindow();
        var rotation=new Quaternionf();
        long tick=50000000L;
        for(int i=0;i<=245;i++){
            double distance=50+10*i;
            window.accept(VesselPose.of(distance,0,0,rotation.rotationY(i*.02f)),i*tick);
            window.sample(i*tick+tick/2);
            check(Math.abs(window.position.x-(i==0?50:distance-5))<.01,"interpolation");
            check(window.rotation.isFinite() && Math.abs(1-window.rotation.lengthSquared())<.001,"rotation");
        }
        window.sample(260*tick);
        double end=window.position.x;
        window.sample(999*tick);
        check(end>=2500 && end<=2504 && end==window.position.x,"bounded extrapolation");
        check(!renewed(17,new long[0]),"lease revoked");
        System.out.println("PASS range, handoff, pose: "+checks);
    }
}
