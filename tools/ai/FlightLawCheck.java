package com.yourname.radaraddon.testflight.craft;

import static com.yourname.radaraddon.testflight.craft.FlightLaw.*;

/** Headless rate-loop test. The fixture has quadratic surface gain and linear angular damping. */
public final class FlightLawCheck {
    private static int checks;
    private static void check(boolean b){if(!b)throw new AssertionError("case "+checks);checks++;}
    private static void near(double a,double b){check(Math.abs(a-b)<1e-7);}
    private static final CraftAxes FULL=new CraftAxes(1.35,2.10,.50);
    private static double steady(double speed,int axis){
        var servo=new CraftRateServo();
        double pressure=speed*speed/6400;
        double auth=lowSpeedAuthority(speed)*highSpeedAuthority(speed,axis==0);
        var command=CraftAttitude.commanded(FULL,8|32|256,1,auth,auth,1);
        double target=axis==0?command.pitch():axis==1?command.roll():command.yaw();
        double rate=0,output=0;
        for(int i=0;i<200;i++){
            double control=servo.maneuver(target,rate,axis==0?.20:.22,CraftRateServo.feedbackScale(speed),
                    axis==2?.42:.9,speed,0,axis==2?15:12,false);
            double step=axis==2?.14:.18;
            output=approach(output,control,step,step);
            rate+=.05*(16*pressure*output-rate);
            check(Double.isFinite(rate) && Math.abs(rate)<target*1.5);
        }
        return rate;
    }
    public static void main(String[] args){
        for(boolean pitch:new boolean[]{true,false}){
            near(highSpeedAuthority(150,pitch),1);
            near(highSpeedAuthority(175,pitch),1);
            check(highSpeedAuthority(220,pitch)<.88);
            near(highSpeedAuthority(300,pitch),pitch?.60:.68);
            near(highSpeedAuthority(300,pitch,true),pitch?.22:.28);
            for(int i=1;i<=5000;i++){
                double v=i*.1;
                double d=highSpeedAuthority(v-.1,pitch)-highSpeedAuthority(v,pitch);
                check(d>=-1e-10 && d<.002);
            }
        }
        near(normalLoad(1,1,150,Double.NaN),1);
        near(inducedDrag(90,Double.NaN,1),0);
        near(strain(0,Double.NaN),0);
        near(airDensity(64),1);near(airDensity(-60),1);near(airDensity(5000),.22);
        for(int i=65;i<2000;i++)check(airDensity(i)<=airDensity(i-1) && airDensity(i)>=.22);
        near(lowSpeedAuthority(12),.25);near(lowSpeedAuthority(27),.625);near(lowSpeedAuthority(42),1);
        var mouse=CraftAttitude.commanded(FULL,0,1,1,1,1);
        var keys=CraftAttitude.commanded(FULL,8|32|256,1,1,1,1);
        for(double r:new double[]{keys.pitch()/mouse.pitch(),keys.roll()/mouse.roll()})
            check(r>=1.10 && r<=1.15);
        near(keys.yaw(),mouse.yaw());
        var opposite=CraftAttitude.commanded(FULL,4|16|512,1,1,1,1);
        near(opposite.pitch(),-1.5);near(opposite.roll(),-2.35);near(opposite.yaw(),-.50);
        near(CraftAttitude.commanded(FULL,0,2,1,1,1).roll(),2.20);
        near(CraftAttitude.rates(0,-1,0,0,1,0).pitch(),1.35);
        near(CraftAttitude.rates(0,0,1,1,0,0).roll(),-2.10);
        var servo=new CraftRateServo();
        servo.maneuver(.09,0,.20,1,.9,80,3,12);
        double trim=servo.trim();check(trim>0);
        for(int i=0;i<100;i++){
            servo.maneuver(.09,0,.20,1,.9,80,3,12,false);
            near(servo.trim(),trim);
        }
        for(int axis=0;axis<3;axis++){
            double a=steady(80,axis),b=steady(160,axis);
            check(a>0 && Math.abs(b/a-1)<.1);
            System.out.printf(java.util.Locale.ROOT,"axis=%d 80/160 m/s steady %.4f / %.4f rad/s%n",axis,a,b);
        }
        near(normalLoad(1,1,150,0),1);
        double g=1,fatigue=0;
        for(int tick=1;tick<=55;tick++){
            g=normalLoad(g,1,150,-7.5*9.81/150);
            fatigue=strain(fatigue,g);
        }
        check(fatigue>=.85 && fatigue<=1 && pilotAuthority(fatigue)<.7);
        near(pilotAuthority(1),.45);
        for(int t=0;t<35;t++)fatigue=strain(fatigue,1);
        near(fatigue,0);
        for(int t=0;t<50;t++)fatigue=strain(fatigue,-6);
        near(fatigue,-1);
        near(inducedDrag(20,9,1),0);near(inducedDrag(110,-1.5,1),0);
        near(inducedDrag(40,18,1),18);
        check(inducedDrag(110,7,1)>inducedDrag(110,7,.5));
        check(inducedDrag(80,7,1)>inducedDrag(160,7,1));
        near(stallRecovery(20,.5,0,6),0);near(stallRecovery(28,.5,0,20),0);
        near(stallRecovery(22,.2,0,20),0);check(stallRecovery(20,.5,0,20)>0);
        System.out.println("PASS "+checks+" flight law checks");
    }
}
