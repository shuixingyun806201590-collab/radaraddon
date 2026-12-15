import com.yourname.radaraddon.cannon.lance.*;
import java.util.List;
public class LimbLanceCheck {
 public static void main(String[] args) {
  assert LanceLayout.of(List.of(LanceModuleKind.RECEIVER,LanceModuleKind.RADIATOR,LanceModuleKind.MUZZLE)).valid;
  assert !LanceLayout.of(List.of(LanceModuleKind.RECEIVER,LanceModuleKind.MUZZLE)).valid;
  LanceCore[] cores=new LanceCore[12];
  for(int i=0;i<12;i++) cores[i]=new LanceCore();
  int count=0;
  for(int t=1;t<=600;t++) for(int i=0;i<12;i++){
   LanceCore c=cores[i]; boolean powered=i!=0;
   boolean on=c.phase()!=LancePhase.FIRING || c.fireTicks()<100;
   c.tick(on,1,x->powered);
   assert c.phase()!=LancePhase.OVERLOAD;
   if(!powered || t<70) assert !c.phase().beam();
   if(powered && t==70) assert c.phase().beam();
   if(c.phase().beam()) count++;
  }
  assert count>2200;
  System.out.println("PASS layout / 12 independent cores / 600 ticks / power isolation / cooldown "+count);
 }
}
