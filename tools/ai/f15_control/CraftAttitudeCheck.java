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
  double oldOutput=servo.step(-.3,0,.14,1,.9);
  ok(servo.step(.1,0,.14,1,.9)>oldOutput); // New target immediately increases output; physical trim is retained.
  // Feedback must keep compensating v^2 above 400 m/s; the old floor amplifies
  // its closed-loop gain 2.25x at 600 and 6.25x at 1000 relative to 400.
  for(double speed:new double[]{80,200,399,400,401,600,1000}){
   double scale=CraftRateServo.feedbackScale(speed);
   ok(Math.abs(scale*speed*speed-6400)<1e-8);
  }
  // Synthetic aerodynamic plant, NOT the user's F15. Fixed geometry bias needs
  // a fixed surface trim despite v^2 scaling. Old +/- .06 reference trim fails
  // to cancel a .025 actuator bias at 400+ m/s even after unlimited settling.
  for(double speed:new double[]{200,400,600,1000}){
   servo=new CraftRateServo();double angle=0,rate=0;
   for(int n=0;n<3200;n++){
    // Take off and accelerate, as the native flight does. No preloaded trim.
    double actual=80+(speed-80)*CraftMix.clamp((n-800)/800.,0,1);
    double scale=CraftRateServo.feedbackScale(actual),plant=20/scale;
    double target=n<2400?0:.25;
    double demand=CraftMix.clamp((target-angle)*2,-.9,.9);
    double u=servo.step(demand,rate,.12,scale,.9);
    // Three physical substeps per controller tick.
    for(int sub=0;sub<3;sub++){rate+=(plant*(u+.025)-.35*rate)/60;angle+=rate/60;}
    if(!Double.isFinite(angle)||Math.abs(angle)>=2)throw new AssertionError("speed="+speed+" n="+n+" angle="+angle+" rate="+rate+" trim="+servo.trim());checks++;
   }
   ok(Math.abs(angle-.25)<.02&&Math.abs(rate)<.02);
   ok(Math.abs(servo.trim()+.025)<.002);
   double before=servo.trim();servo.step(0,0,.12,CraftRateServo.feedbackScale(800),.9);
   ok(Math.abs(servo.trim()-before)<1e-12); // Speed changes cannot erase learned actuator trim.
  }
  System.out.println("PASS "+checks+" world aim/rate/closed-loop surrogate checks; NOT a real VS flight proof");
 }
}
