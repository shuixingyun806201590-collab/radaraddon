package com.verr1.taov.foundation.ai.context.naval;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.context.IPhysicsAwareness;
import com.verr1.taov.foundation.ai.context.IWorldContext;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface INavalAwareness extends IPhysicsAwareness, IWorldContext {
   INavalTargeter targeter();

   default Vector3dc currentFrontXZ() {
      return xzDir(this.currentFront());
   }

   default Vector3dc currentVelocityXZ() {
      return xzDir(this.currentVelocity());
   }

   static Vector3dc xzDir(Vector3dc v) {
      Vector3dc xz = new Vector3d(v).setComponent(1, 0.0);
      return MathUtils.safeNormalize(xz, new Vector3d(0.0, 0.0, 1.0));
   }

   Vector3dc collisionAvoidanceControl(Vector3dc var1);

   default Vector3dc collisionAvoidanceControl() {
      return this.collisionAvoidanceControl(new Vector3d());
   }

   boolean inNarrowArea();
}
