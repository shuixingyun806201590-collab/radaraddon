import com.yourname.radaraddon.testflight.craft.RotorLaw;

public class RotorLawCheck {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("check "+checks);checks++;}
    private static void speedChecks(int hz){
        // Use the same world-velocity components as the VS physics callback.
        for(double power:new double[]{5,10,15,25,100,1000}){
            for(int angle:new int[]{0,15,30,45,65}){
                double pitch=Math.toRadians(angle);
                double x=0,y=0,z=0;
                for(int i=0;i<90*hz;i++){
                    var a=RotorLaw.manual(power*1000,1000,1,.6*Math.sin(pitch),Math.cos(pitch),-.8*Math.sin(pitch));
                    RotorLaw.limitManual(a,y);
                    double drag=RotorLaw.dragRate(x,z);
                    x+=(a[0]-x*drag)/hz;
                    z+=(a[2]-z*drag)/hz;
                    y+=(a[1]-RotorLaw.GRAVITY)/hz;
                }
                double speed=Math.hypot(x,z);
                check(speed<=86 && y<=18.001);
                check(Math.abs(.8*x+.6*z)<1e-8);
                if(angle==0)check(speed==0);
                if(power<=10)check(y<=0);
                if(power>=25 && angle>=45)check(speed>78);
                if(power>=25 && angle==0)check(y>17.99);
                if(hz==60 && angle==45 && power>=15)
                    System.out.printf("45 deg, lift/weight %.1f, %.1f km/h%n",power/10,speed*3.6);
            }
        }
        // Recover from overspeed even when holding full forward thrust, then coast.
        double speed=360;
        for(int i=0;i<hz*25;i++){
            var a=RotorLaw.manual(1e6,1000,1,0,.6,.8);
            RotorLaw.limitManual(a,0);
            double before=speed;
            speed+=(a[2]-speed*RotorLaw.dragRate(0,speed))/hz;
            check(speed<=before+1e-8 && speed>=before-28.01/hz);
        }
        check(speed>80 && speed<86);
        for(int i=0;i<hz*5;i++)speed-=speed*RotorLaw.dragRate(0,speed)/hz;
        check(speed>50 && speed<65);
    }
    public static void main(String[] args){
        for(int hz:new int[]{20,60,120})speedChecks(hz);
        check(RotorLaw.dragRate(0,0)==0);
        double[] trim={3,10,-4};
        RotorLaw.limitManual(trim,0);
        check(trim[0]==3 && trim[1]==10 && trim[2]==-4);
        double[] noPower={0,0,0};
        RotorLaw.limitManual(noPower,-40);
        check(noPower[0]==0 && noPower[1]==0 && noPower[2]==0);
        double[] damaged={0,7,0};
        RotorLaw.limitManual(damaged,0);
        check(damaged[1]==7);
        check(RotorLaw.climb(0,8,3)==12);
        check(RotorLaw.climb(0,-8,3)==-8);
        for(int hz:new int[]{20,60,120}){
            double x=0,y=0,z=0;
            for(int i=0;i<28*hz;i++){
                double t=(double)i/hz;
                double[] a=RotorLaw.hover(750000,30000,0,t<8?1:0,0,x,y,z,t<4?4:t<8?-2:0,.75);
                x+=a[0]/hz;y+=(a[1]-10)/hz;z+=a[2]/hz;
                if(i==hz*3)check(Math.abs(y-4)<.01 && z>5);
                if(i==hz*7)check(Math.abs(y+2)<.01 && z>5.9 && z<6.1);
            }
            check(Math.abs(y)<1e-6 && Math.abs(z)<1e-6);
        }
        for(int i=0;i<360;i++){
            double yaw=Math.toRadians(i);
            for(double power:new double[]{0,5,10,12,20,100}){
                for(boolean auto:new boolean[]{true,false}){
                    double[] a=auto?RotorLaw.hover(power*1000,1000,yaw,0,1,0,0,0,0,.75)
                            :RotorLaw.manual(power*1000,1000,.3,-Math.cos(yaw)*.6,.8,-Math.sin(yaw)*.6);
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
        check(RotorLaw.hover(300000,50000,0,0,0,0,0,0,10,1)[1]==6);
        // Independent main and tail drives, disconnected or slow shafts, and AI handback.
        check(RotorLaw.spin(0,true,false,false,1)==1);
        check(RotorLaw.spin(.2,true,true,false,1)==1);
        check(RotorLaw.spin(0,false,true,false,1)==1);
        check(RotorLaw.spin(0,false,false,false,1)==0);
        check(RotorLaw.spin(0,false,true,true,1)==0);
        check(RotorLaw.spin(.5,false,true,false,1)==.5);
        check(RotorLaw.spin(0,true,true,false,.04f)==0);
        check(RotorLaw.spin(1,true,false,false,0)==0);
        check(!RotorLaw.insufficient(750000,Double.NaN));
        check(!RotorLaw.insufficient(750000,0));
        check(!RotorLaw.insufficient(750000,74999*RotorLaw.GRAVITY));
        check(RotorLaw.insufficient(750000,75000*RotorLaw.GRAVITY));
        check(RotorLaw.insufficient(750000,75001*RotorLaw.GRAVITY));
        check(!RotorLaw.insufficient(1500000,120000*RotorLaw.GRAVITY));
        check(RotorLaw.insufficient(750000,120000*RotorLaw.GRAVITY));
        check(RotorLaw.collective(0,1,Double.NaN,750000,5)==.05);
        for(double kg:new double[]{30000,75000,100000,160000,250000}){
            for(int n=1;n<=4;n++){
                double lift=n*750000;
                double ay=RotorLaw.manual(lift,kg,1,0,1,0)[1];
                check(RotorLaw.insufficient(lift,kg*RotorLaw.GRAVITY)==(ay<=RotorLaw.GRAVITY));
            }
        }
        check(RotorLaw.pitch(0,1)>0 && RotorLaw.pitch(0,-1)<0 && RotorLaw.pitch(33,0)==33);
        check(RotorLaw.collective(.3,1,330,1000,5)==.33);
        check(RotorLaw.collective(.38,-1,340,1000,5)==.34);
        check(RotorLaw.collective(0,8,300,0,5)==0);
        for(int hz:new int[]{20,60,120}){
            // Hold a nonzero nose angle for ten seconds without keyboard input.
            double pitch=0,rate=0;
            for(int i=0;i<10*hz;i++){
                double half=(Math.toRadians(25)-pitch)*.5;
                var t=RotorLaw.attitude(Math.sin(half),0,0,Math.cos(half),rate,0,0,1,1);
                rate+=t[0]/hz;
                pitch+=rate/hz;
                if(i==hz)check(Math.toDegrees(pitch)>23);
            }
            check(Math.abs(Math.toDegrees(pitch)-25)<.001);
            var a=RotorLaw.manual(20000,1000,.5,0,Math.cos(pitch),Math.sin(pitch));
            check(a[2]>4 && a[1]<10);
        }
        for(int axis=0;axis<3;axis++){
            double[] q=new double[3];
            q[axis]=Math.sin(.3);
            var t=RotorLaw.attitude(q[0],q[1],q[2],Math.cos(.3),0,0,0,1,1);
            check(t[axis]>0 && t[(axis+1)%3]==0);
            var mirror=RotorLaw.attitude(-q[0],-q[1],-q[2],-Math.cos(.3),0,0,0,1,1);
            check(mirror[axis]==t[axis]);
        }
        System.out.println("rotor checks "+checks+" PASS");
    }
}
