package com.yourname.radaraddon.fleet.client;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Rigid rotation around an explicit hinge: p' = R p + h - R h. */
public record FleetHingePose(float x,float y,float z,float xRot,float yRot,float zRot) {
 public static FleetHingePose around(Quaternionf rotation,Vector3f hinge){
  Vector3f e=rotation.getEulerAnglesZYX(new Vector3f());
  // ModelPart renders Euler angles: compute the anchor compensation from that exact baked rotation.
  Quaternionf baked=new Quaternionf().rotationZYX(e.z,e.y,e.x);
  Vector3f t=new Vector3f(hinge).sub(new Vector3f(hinge).rotate(baked));
  return new FleetHingePose(t.x,t.y,t.z,e.x,e.y,e.z);
 }
}
