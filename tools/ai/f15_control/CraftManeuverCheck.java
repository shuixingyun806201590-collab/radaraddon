import com.yourname.radaraddon.testflight.craft.*;
/** Damped rotational plant with bias and an explicit 20 Hz control hold; not native-flight proof. */
public class CraftManeuverCheck {
 public static void main(String[] args){int checks=0;
  for(double speed:new double[]{80,200,400,600,900})for(double arm:new double[]{3,8,16}){
   CraftRateServo servo=new CraftRateServo();double angle=0,rate=0;
   double scale=CraftRateServo.feedbackScale(speed),response=Math.min(16,1+speed/120);
   double gain=Math.max(120,speed)*Math.toRadians(12)/arm;
   for(int n=0;n<1800;n++){
    double target=n<400?0:n<900?1.2:0;
    double demand=CraftMix.clamp((target-angle)*2,-.9,.9);
    double u=servo.maneuver(demand,rate,.12,Math.min(1,scale*response),.9,speed,arm,12);
    // Exact first-order damping, finite actuator lag. Bias is in surface units.
    for(int sub=0;sub<3;sub++){rate+=(gain*(u+.002)-rate)*(1-Math.exp(-1./6));angle+=rate/60;}
    if(!Double.isFinite(angle)||Math.abs(angle)>1.5)throw new AssertionError("unstable "+speed+" "+arm);
    checks++;
   }
   if(Math.abs(angle)>.035||Math.abs(rate)>.02)throw new AssertionError("settle "+speed+" "+arm+" "+angle);
  }
  var s=new CraftRateServo();for(int n=0;n<400;n++)s.maneuver(.9,0,.12,.1,.9,400,8,12);
  if(s.trim()!=0)throw new AssertionError("turn learned as trim");
  if(s.maneuver(0,.8,.12,.1,.9,400,8,12)>=0)throw new AssertionError("missing immediate brake");
  try{s.maneuver(0,0,.12,.1,.9,400,Double.NaN,12);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("PASS "+checks+" damped rate/step samples plus turn anti-windup and input guards; native flight still required");
 }
}
