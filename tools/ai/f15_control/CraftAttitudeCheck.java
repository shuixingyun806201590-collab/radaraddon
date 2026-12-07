import com.yourname.radaraddon.testflight.craft.*;
public class CraftAttitudeCheck {
 static int checks;
 static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  var a=CraftAttitude.solve(0,0,1,0,1,0,0,0);ok(a.pitch()==0&&a.roll()==0&&a.yaw()==0);
  a=CraftAttitude.solve(0,.5,Math.sqrt(.75),0,1,0,0,0);ok(a.pitch()<0);
  a=CraftAttitude.solve(.5,0,Math.sqrt(.75),0,1,0,0,0);ok(a.roll()<0&&a.yaw()<0);
  a=CraftAttitude.solve(0,0,1,.5,Math.sqrt(.75),0,0,0);ok(a.roll()<0);
  a=CraftAttitude.solve(0,0,1,0,1,.3,.3,.3);ok(a.pitch()<0&&a.roll()<0&&a.yaw()>0);
  var random=new java.util.Random(42);
  for(int i=0;i<10000;i++){
   double yaw=random.nextDouble()*Math.PI*2-Math.PI,pitch=random.nextDouble()*Math.PI-Math.PI/2;
   a=CraftAttitude.solve(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch),Math.sin(yaw),Math.cos(yaw),random.nextGaussian(),random.nextGaussian(),random.nextGaussian());
   ok(Double.isFinite(a.pitch())&&Math.abs(a.pitch())<=.9&&Double.isFinite(a.roll())&&Math.abs(a.roll())<=.9&&Double.isFinite(a.yaw())&&Math.abs(a.yaw())<=.5);
   var frame=new CraftFrame(System.nanoTime()+1000000000L,false,.5,a.pitch(),a.roll(),0,0,1,a.yaw());
   for(String name:new String[]{"left","right","left_b","right_b","mid_f","mid_b"})ok(Math.abs(CraftMix.output(frame,name,"angle",123))<=15);
  }
  try{CraftAttitude.solve(Double.NaN,0,1,0,1,0,0,0);throw new AssertionError("NaN accepted");}catch(IllegalArgumentException expected){checks++;}
  System.out.println("PASS "+checks+" instructor math/bounds checks; NOT a real flight or stability proof");
 }
}
