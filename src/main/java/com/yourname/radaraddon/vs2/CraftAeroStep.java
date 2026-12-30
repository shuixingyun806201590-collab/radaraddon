package com.yourname.radaraddon.vs2;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.foundation.data.logical.LogicalFlap;
import com.yourname.radaraddon.testflight.craft.FlightLaw;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import java.util.Arrays;
/** Reused per physical thread: six coupled translational/rotational degrees, no per-flap heap allocation. */
final class CraftAeroStep {
 boolean active;PhysShipWrapper ship;double dt;CraftAeroTuning tuning;
 final double[] damping=new double[36],inverseMass=new double[36],raw=new double[6],matrix=new double[36],rhs=new double[6],g=new double[6];
 final double[] armSquared=new double[3],armAbsolute=new double[3];
 final Matrix3d rotation=new Matrix3d(),inverseI=new Matrix3d(),transpose=new Matrix3d();
 final Vector3d r=new Vector3d(),normal=new Vector3d(),velocity=new Vector3d(),arm=new Vector3d(),force=new Vector3d(),torque=new Vector3d();
 void begin(PhysShipWrapper w,double step,CraftAeroTuning tuning){
  this.tuning=tuning;
  ship=w;dt=step;Arrays.fill(damping,0);Arrays.fill(inverseMass,0);Arrays.fill(raw,0);
  Arrays.fill(armSquared,0);Arrays.fill(armAbsolute,0);
  double mass=w.getMass();if(!(mass>0)||!Double.isFinite(mass))return;
  rotation.set(w.getTransform().getShipToWorldRotation());
  inverseI.set(w.getMomentOfInertia()).invert();inverseI.mulLocal(rotation).mul(transpose.set(rotation).transpose());
  for(int i=0;i<3;i++)inverseMass[i*6+i]=1/mass;
  for(int i=0;i<3;i++)for(int j=0;j<3;j++){double v=inverseI.get(j,i);if(!Double.isFinite(v))return;inverseMass[(i+3)*6+j+3]=v;}
  active=true;
 }
 void flap(LogicalFlap flap){
  var p=flap.posInShip();var center=ship.getTransform().getPositionInShip();
  r.set(p.getX()+.5-center.x(),p.getY()+.5-center.y(),p.getZ()+.5-center.z());rotation.transform(r);
  normal.set(flap.normal());rotation.transform(normal).normalize();
  velocity.set(ship.getAngularVelocity()).cross(r).add(ship.getVelocity());
  double vn=velocity.dot(normal),vt2=Math.max(0,velocity.lengthSquared()-vn*vn),vt=Math.sqrt(vt2);
  if(vt<1e-6)return;
  double cos2=(vt2-vn*vn)/(vt2+vn*vn);
  double k=2*Math.max(0,flap.lift())*vt*Math.max(0,cos2);
  if(!(k>0)||!Double.isFinite(k))return;
  arm.set(r).cross(normal);g[0]=normal.x;g[1]=normal.y;g[2]=normal.z;g[3]=arm.x;g[4]=arm.y;g[5]=arm.z;
  for(int i=0;i<6;i++)for(int j=0;j<6;j++)damping[i*6+j]+=k*g[i]*g[j];
  // Body-axis effective moment arm: damping / coherent surface-angle authority.
  // This only calibrates the instructor; the original CC force remains authoritative.
  rotation.transformTranspose(arm);
  for(int axis=0;axis<3;axis++){double a=arm.get(axis);armSquared[axis]+=k*a*a;armAbsolute[axis]+=k*Math.abs(a);}
 }
 void add(Vector3dc v,int offset){raw[offset]+=v.x();raw[offset+1]+=v.y();raw[offset+2]+=v.z();}
 void finish(){
  active=false;
  // Solve (1 + dt D M^-1) impulse = explicit force. The whole wing set is coupled:
  // independent per-wing limits can still overcorrect when several wings act on the same axis.
  for(int i=0;i<6;i++)for(int j=0;j<6;j++){double sum=0;for(int k=0;k<6;k++)sum+=damping[i*6+k]*inverseMass[k*6+j];matrix[i*6+j]=(i==j?1:0)+dt*sum;}
  // Report the actual body-axis attenuation so the outer controller does not
  // keep using its old explicit-force calibration after implicit stabilization.
  for(int axis=0;axis<3;axis++){
   double response=0;for(int i=0;i<3;i++)for(int j=0;j<3;j++)response+=rotation.get(axis,i)*matrix[(i+3)*6+j+3]*rotation.get(axis,j);
   response=Double.isFinite(response)?Math.max(1,Math.min(16,response)):1;
   if(axis==0)tuning.pitch=response;else if(axis==1)tuning.yaw=response;else tuning.roll=response;
   double effective=armAbsolute[axis]>1e-6?armSquared[axis]/armAbsolute[axis]:0;
   effective=Double.isFinite(effective)?Math.min(32,effective):0;
   if(axis==0)tuning.pitchArm=effective;else if(axis==1)tuning.yawArm=effective;else tuning.rollArm=effective;
  }
  System.arraycopy(raw,0,rhs,0,6);
  if(!CraftAeroSolve.solve(matrix,rhs))System.arraycopy(raw,0,rhs,0,6);
  force.set(rhs[0],rhs[1],rhs[2]);torque.set(rhs[3],rhs[4],rhs[5]);
  if(!force.isFinite() || !torque.isFinite())return;
  double density=FlightLaw.airDensity(ship.getTransform().getPositionInWorld().y());
  if(density<1)reduceDrag(ship.getVelocity(),ship.getAngularVelocity(),density);
  ship.applyInvariantForce(force);ship.applyInvariantTorque(torque);
 }

 // Only relax the opposing component of the solved flap force. Lift, moment and
 // the implicit damping seen by the rate controller stay unchanged.
 void reduceDrag(Vector3dc v,Vector3dc omega,double density){
  double speed2=v.lengthSquared(),dragPower=-force.dot(v);
  if(!(speed2>1e-8 && dragPower>0) || !Double.isFinite(speed2) || !Double.isFinite(dragPower))return;
  // Bound the reduction by the energy actually lost in this step, including
  // angular work and both quadratic impulse terms. Shrinking |F| only adds margin.
  double impulse=force.lengthSquared()*inverseMass[0]+torque.dot(inverseI.transform(torque,arm));
  double loss=dragPower-torque.dot(omega)-.5*dt*impulse;
  if(!(loss>0) || !Double.isFinite(loss))return;
  double scale=density*(.86+.14*density);
  double refund=Math.min(dragPower*(1-scale),loss)/speed2;
  if(!(refund>0) || !Double.isFinite(refund))return;
  arm.set(force).fma(refund,v);
  if(arm.isFinite() && arm.dot(v)<=0)force.set(arm);
 }
}

