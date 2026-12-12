import com.yourname.radaraddon.vs2.VsWheelInducer;
import com.yourname.radaraddon.vehicle.wheel.*;
import com.yourname.radaraddon.dhground.DhGroundRadiusPacket;
class GearCheck {
 public static void main(String[] args) {
  var w=new VsWheelInducer();
  assert !w.allGearClosed();
  w.putWheel(new WheelSpec(1,null,null,WheelKind.NOSE_GEAR,null,null,1));
  w.putWheel(new WheelSpec(2,null,null,WheelKind.MAIN_GEAR,null,null,1));
  w.putWheel(new WheelSpec(3,null,null,WheelKind.TAIL_WHEEL,null,null,1));
  var n=GearSequencer.deployed(true);var m=GearSequencer.deployed(true);
  for(int i=1;i<90;i++){
   n.step(.05,false,2.4);m.step(.05,false,3.0);
   w.gearClosed(1,!n.moving(false));w.gearClosed(2,!m.moving(false));
   assert w.allGearClosed()==(m.gear()==0 && n.gear()==0 && m.door()==0 && n.door()==0);
  }
  assert w.allGearClosed();
  w.gearClosed(1,false);assert !w.allGearClosed();
  w.removeWheel(1);assert w.allGearClosed();
  w.removeWheel(2);assert !w.allGearClosed();
  for(int i=-1;i<=14;i++)for(boolean f:new boolean[]{true,false}){
   boolean legal=(i==0&&f)||(i>=2&&i<=13);
   try{new DhGroundRadiusPacket(null,i,13,f);assert legal;}catch(IllegalArgumentException bad){assert !legal;}
  }
  System.out.println("PASS real gear controller, moving doors, fixed tail wheel, unbind, 32 packet boundaries");
 }
}
