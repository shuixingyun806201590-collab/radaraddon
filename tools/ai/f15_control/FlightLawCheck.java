import com.yourname.radaraddon.testflight.craft.*;
public class FlightLawCheck {
    static int checks;
    static void check(boolean ok,String what) {checks++; if(!ok)throw new AssertionError(what);}
    public static void main(String[] args) {
        for(int keys=0;keys<2048;keys++){
            int k=keys&831;
            check(FlightLaw.axis(k,8,4)==((keys>>3&1)-(keys>>2&1)),"pitch");
            check(FlightLaw.axis(k,32,16)==((keys>>5&1)-(keys>>4&1)),"roll");
            check(FlightLaw.axis(k,512,256)==((keys>>9&1)-(keys>>8&1)),"yaw");
        }
        for(int dir:new int[]{1,-1}){
            var initial=CraftAttitude.rates(dir,0,0,0,1,0);
            check(initial.roll()*dir<-.8 && Math.abs(initial.yaw())<.15,"bank first");
            var banked=CraftAttitude.rates(dir*.309,.951,0,-dir*.951,.309,0);
            check(banked.pitch()<-.6,"pull");
            var recover=CraftAttitude.rates(0,0,1,-dir*.7,.714,0);
            check(recover.roll()*dir>0 && recover.pitch()==0,"level wings only");
        }
        for(double power:new double[]{6,18,55,110}){
            double speed=0,t=0,accel=0;
            for(double target:new double[]{80,140,55,0}){
                double error=0;
                for(int i=0;i<1800;i++){
                    double throttle=FlightLaw.throttle(t,speed,target,accel);
                    check(throttle>=0 && throttle<=1 && throttle-t<.036 && t-throttle<=.121,"slew");
                    double a=power*throttle-.0002*speed*speed-FlightLaw.brake(target,speed,throttle,.75);
                    speed=Math.max(0,speed+a*.05);
                    accel=.8*accel+.2*FlightLaw.clamp(a,-60,60);t=throttle;
                    if(i>1700)error=Math.max(error,Math.abs(speed-target));
                }
                check(error<1.2,"hold power="+power+" goal="+target+" error="+error);
            }
        }
        System.out.println("PASS "+checks+" flight input/attitude/speed checks");
    }
}
