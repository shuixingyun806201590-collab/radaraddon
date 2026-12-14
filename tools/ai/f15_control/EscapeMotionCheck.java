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
        System.out.printf("PASS %d checks, peak tick %d, release at +%.2f, max horizontal displacement %.2f%n",count,peak,y,x);
    }
}
