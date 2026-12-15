import com.yourname.radaraddon.testflight.craft.RotorLaw;

public class RotorLawCheck {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("check "+checks);checks++;}
    public static void main(String[] args){
        check(RotorLaw.climb(0,8,3)==12);
        check(RotorLaw.climb(0,-8,3)==-8);
        for(int hz:new int[]{20,60,120}){
            double x=0,y=0,z=0;
            for(int i=0;i<28*hz;i++){
                double t=(double)i/hz;
                double[] a=RotorLaw.thrust(750000,30000,0,t<8?1:0,0,x,y,z,t<4?4:t<8?-2:0,true,0,.75);
                x+=a[0]/hz;y+=(a[1]-10)/hz;z+=a[2]/hz;
                if(i==hz*3)check(Math.abs(y-4)<.01 && z>10);
                if(i==hz*7)check(Math.abs(y+2)<.01 && z>30);
            }
            check(Math.abs(y)<1e-6 && Math.abs(z)<1e-6);
        }
        for(int i=0;i<360;i++){
            double yaw=Math.toRadians(i);
            for(double power:new double[]{0,5,10,12,20,100}){
                for(boolean auto:new boolean[]{true,false}){
                    double[] a=RotorLaw.thrust(power*1000,1000,yaw,0,1,0,0,0,0,auto,.3,.75);
                    double norm=Math.sqrt(a[0]*a[0]+a[1]*a[1]+a[2]*a[2]);
                    check(norm<=power+1e-8);
                    if(!auto)check(Math.abs(norm-.3*power)<1e-8);
                    // Minecraft right is the view direction at yaw + 90 degrees.
                    double right=yaw+Math.PI/2;
                    if(power>0){
                        check(-Math.sin(right)*a[0]+Math.cos(right)*a[2]>0);
                        check(Math.abs(-Math.sin(yaw)*a[0]+Math.cos(yaw)*a[2])<1e-8);
                    }
                }
            }
        }
        check(RotorLaw.thrust(300000,50000,0,0,0,0,0,0,10,true,1,1)[1]==6);
        System.out.println("rotor checks "+checks+" PASS");
    }
}
