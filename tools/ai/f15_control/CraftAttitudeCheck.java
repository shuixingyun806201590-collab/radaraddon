import com.yourname.radaraddon.testflight.craft.*;
public class CraftAttitudeCheck {
 static int checks;
 static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  CraftAim aim=new CraftAim();aim.set(179,0);aim.move(5,-12);ok(aim.yaw()==-176&&aim.pitch()==-12);
  // Holding a target while the aircraft/seat rotates cannot alter the stored world aim.
  for(int tick=0;tick<1000;tick++)ok(aim.yaw()==-176&&aim.pitch()==-12);
  aim.move(0,-1000);ok(aim.pitch()==-89);aim.move(0,1);ok(aim.pitch()==-88);
  try{aim.set(Double.NaN,0);throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}
  var a=CraftAttitude.rates(0,0,1,0,1,0);ok(a.pitch()==0&&a.roll()==0&&a.yaw()==0);
  a=CraftAttitude.rates(.5,0,Math.sqrt(.75),0,1,0);ok(a.roll()<0&&a.yaw()>0);
  a=CraftAttitude.rates(0,.5,Math.sqrt(.75),0,1,0);ok(a.pitch()<0);
  // Pure roll plants: 20 Hz control, inertia/authority sweep, disturbance trim and settling.
  for(double plant:new double[]{.3,1,3,8,20}){
   CraftRateServo servo=new CraftRateServo();double roll=.6,rate=0;
   double scale=1/Math.max(1,plant);
   for(int n=0;n<2400;n++){
    var target=CraftAttitude.rates(0,0,1,Math.sin(roll),Math.cos(roll),0);
    double u=servo.step(target.roll(),rate,.14,scale,.9);
    rate+=(plant*u-.35*rate+.015)*.05;roll+=rate*.05;
    ok(Double.isFinite(roll)&&Math.abs(roll)<1);
   }
   ok(Math.abs(roll)<.04&&Math.abs(rate)<.015);
  }
  CraftRateServo servo=new CraftRateServo();
  for(int n=0;n<200;n++)servo.step(100,0,1,1,.9);
  ok(servo.step(0,1,1,1,.9)<0); // Immediate braking after saturation; no delayed slew/integral windup.
  servo.reset();for(int n=0;n<2000;n++)servo.step(-.3,0,.14,1,.9);
  ok(servo.step(.1,0,.14,1,.9)>0); // A held new target must not be cancelled by old trim at zero rate.
  System.out.println("PASS "+checks+" world aim/rate/closed-loop surrogate checks; NOT a real VS flight proof");
 }
}
