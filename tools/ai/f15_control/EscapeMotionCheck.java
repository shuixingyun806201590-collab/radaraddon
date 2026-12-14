import com.yourname.radaraddon.testflight.craft.EscapeMotion;

public class EscapeMotionCheck {
    static int count;
    static void check(boolean ok){count++;if(!ok)throw new AssertionError("case "+count);}
    public static void main(String[] args){
        for(int bank=-180;bank<=180;bank+=15)for(int pitch=-90;pitch<=90;pitch+=15){
            check(EscapeMotion.pitch(0,pitch)==pitch);
            check(EscapeMotion.bank(0,bank)==bank);
            for(int i=0;i<=EscapeMotion.RELEASE*4;i++){
                double t=i/4d;
                check(Float.isFinite(EscapeMotion.pitch(t,pitch)));
                check(Math.abs(EscapeMotion.bank(t,bank))<=180.01);
                check(EscapeMotion.impulse(t)>=0 && EscapeMotion.impulse(t)<=1);
            }
            check(Math.abs(EscapeMotion.bank(EscapeMotion.RELEASE,bank))<.01);
            check(Math.abs(EscapeMotion.pitch(EscapeMotion.RELEASE,pitch))<=5);
        }
        for(int frame=0;frame<=128;frame++){
            double tick=frame/4d,weight=EscapeMotion.cameraClipWeight(tick);
            check(weight>=0 && weight<=1 && weight>=EscapeMotion.cameraClipWeight(tick-.25));
            if(tick<=4)check(weight==0);
            if(tick>=8)check(weight==1);
        }
        double y=0,v=0,x=0,drift=2.5;
        int peak=0;
        for(int tick=1;tick<=EscapeMotion.RELEASE;tick++){
            v=EscapeMotion.vertical(tick,v);
            if(v>0)peak=tick;
            if(tick<=EscapeMotion.BURN)check(v>0);
            y+=v;
            drift*=EscapeMotion.drag(tick);
            x+=drift;
            check(y>0 && Double.isFinite(y));
            check(drift>0 && drift<2.5);
        }
        check(peak>EscapeMotion.BURN && peak<EscapeMotion.RELEASE);
        check(y>18 && y<45 && x>10 && x<40 && drift<.3 && v>-.8);
        // Compare the absolute local trajectory with the former iterative server integrator.
        // Sample sparse render frames, delayed position streams and spectators joining in flight.
        for(double speed:new double[]{0,12,55.55,140,370,800}){
            double initial=Math.min(2.5,speed*.045);
            for(int late:new int[]{0,1,5,10,20,32}){
                for(int skip:new int[]{1,2,4,10}){
                    double along=0,h=0,dx=initial,dy=0;
                    for(int i=0;i<=EscapeMotion.RELEASE;i++){
                        if(i>0){
                            dx*=EscapeMotion.drag(i);
                            dy=EscapeMotion.vertical(i,dy);
                            along+=dx;
                            h+=dy;
                        }
                        if(i%skip!=0 && i!=EscapeMotion.RELEASE)continue;
                        check(Math.abs(EscapeMotion.drift(i)*initial-along)<1e-9);
                        check(Math.abs(EscapeMotion.rise(i)-h)<1e-9);
                        int received=Math.max(0,i-late);
                        if(i>0 && late>=i)check(EscapeMotion.rise(i)>EscapeMotion.rise(received));
                        // No displacement spike on an overrun while waiting for the canopy packet.
                        if(i==EscapeMotion.RELEASE){
                            check(EscapeMotion.rise(i+late)==EscapeMotion.rise(i));
                            check(EscapeMotion.drift(i+late)==EscapeMotion.drift(i));
                        }
                    }
                }
            }
        }
        System.out.printf("PASS %d checks, peak tick %d, release at +%.2f, max horizontal displacement %.2f%n",count,peak,y,x);
    }
}
