package f15bench;
import java.nio.file.*;import java.util.*;import org.joml.*;
public final class AeroRecorder {
 static final StringBuilder rows=new StringBuilder("tick,ns,mass,ixx,iyy,izz,wx,wy,wz,tx,ty,tz,qx,qy,qz,qw,vx,vy,vz\n");static boolean flushed;
 static Object call(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
 public static synchronized void record(Object ship,Object inducer)throws Exception{
  int tick=CraftFlightProbe.flight;if(tick<900||flushed)return;
  if(tick>1100){Files.writeString(CraftFlightProbe.OUT.resolve("aero-physics.csv"),rows);flushed=true;return;}
  Class<?> cls=Class.forName("com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper");Object wrap=null;
  for(var m:cls.getMethods())if(m.getName().equals("of")){wrap=m.invoke(null,ship);break;}
  var w=(Vector3dc)call(wrap,"getOmega");var v=(Vector3dc)call(wrap,"getVelocity");var inertia=(Matrix3dc)call(wrap,"getMomentOfInertia");
  var transform=call(wrap,"getTransform");var q=(Quaterniondc)call(transform,"getShipToWorldRotation");
  var forces=(Object[])call(inducer,"lastTickControl");var torque=(Vector3dc)forces[1];
  rows.append(String.format(Locale.ROOT,"%d,%d,%.6f,%.6f,%.6f,%.6f,%.9f,%.9f,%.9f,%.6f,%.6f,%.6f,%.9f,%.9f,%.9f,%.9f,%.6f,%.6f,%.6f%n",tick,System.nanoTime(),((Number)call(wrap,"getMass")).doubleValue(),inertia.m00(),inertia.m11(),inertia.m22(),w.x(),w.y(),w.z(),torque.x(),torque.y(),torque.z(),q.x(),q.y(),q.z(),q.w(),v.x(),v.y(),v.z()));
 }
}
