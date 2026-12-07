package com.yourname.radaraddon.vs2;
import java.util.concurrent.ConcurrentHashMap;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.foundation.data.logical.LogicalFlap;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.joml.*;
/** Physics-thread backward linearization of CC flap forces, only on an expiring craft-control lease. */
public final class CraftAeroImplicit {
 private static final ConcurrentHashMap<Long,CraftAeroTuning> ACTIVE=new ConcurrentHashMap<>();
 private static final ThreadLocal<CraftAeroStep> STEP=ThreadLocal.withInitial(CraftAeroStep::new);
 public static void lease(long id,boolean live){if(live)ACTIVE.computeIfAbsent(id,k->new CraftAeroTuning()).deadline=System.nanoTime()+1500000000L;else ACTIVE.remove(id);}
 public static double response(long id,int axis){var t=ACTIVE.get(id);return t==null?1:axis==0?t.pitch:axis==1?t.yaw:t.roll;}
 public static double arm(long id,int axis){var t=ACTIVE.get(id);return t==null?0:axis==0?t.pitchArm:axis==1?t.yawArm:t.rollArm;}
 public static boolean bridge(Object subject,Object value,int phase){
  CraftAeroStep s=STEP.get();
  if(phase==0){s.active=false;var w=PhysShipWrapper.of((PhysShip)subject);CraftAeroTuning tuning=ACTIVE.get(w.getId());
   if(tuning==null||System.nanoTime()-tuning.deadline>=0)return false;s.begin(w,VsWheelInducer.physicsDt(System.nanoTime()),tuning);return true;}
  if(!s.active)return false;
  if(phase==1)s.flap((LogicalFlap)value);
  else if(phase==2)s.add((Vector3dc)value,0);
  else if(phase==3)s.add((Vector3dc)value,3);
  else if(phase==4)s.finish();
  return true;
 }
}
