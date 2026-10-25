package com.verr1.taov.foundation.ai.context.naval.v1;

import com.verr1.controlcraft.utils.MathUtils;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface INavalControlContext {
   void setPivot(double var1);

   void setThrust(double var1);

   Vector3dc frontLocal();

   default void driveTo(Vector3dc directionLocal, double thrust, double smoothAngle, double maxRudder) {
      Vector3dc directionalLocalXZ = MathUtils.safeNormalize(new Vector3d(directionLocal).setComponent(1, 0.0));
      Vector3dc front = this.frontLocal();
      double sign = -Math.signum(directionalLocalXZ.cross(front, new Vector3d()).y());
      double angle = this.frontLocal().angle(directionalLocalXZ);
      double rudder = MathUtils.clamp(angle / smoothAngle * sign, -1.0, 1.0) * maxRudder;
      this.setPivot(rudder);
      this.setThrust(thrust);
   }
}
