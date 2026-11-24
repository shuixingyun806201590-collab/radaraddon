package com.verr1.taov.foundation.ai.naval.low_level;

import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalPivotAction extends Action {
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalPivotAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
      this.control = control;
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      Vector3dc drive = (Vector3dc)blackboard.computeIfAbsent(NavalAddresses.DRIVE, Vector3d::new);
      boolean idle = drive.length() < 0.1;
      if (idle) {
         return this.idle(blackboard);
      } else {
         double speed = blackboard.computeIfAbsent(NavalAddresses.SPEED, this.params::cruiseMaxVelocity);
         boolean reverse = blackboard.computeIfAbsent(NavalAddresses.REVERSE, () -> false);
         double r_sign = reverse ? -1.0 : 1.0;
         Quaterniondc w2s = this.awareness.currentQuaternion().conjugate(new Quaterniond());
         Vector3dc drive_sc = w2s.transform(drive, new Vector3d());
         Vector3dc drive_xz_sc = INavalAwareness.xzDir(drive_sc);
         Vector3dc head_xz_sc = INavalAwareness.xzDir(w2s.transform(this.awareness.currentFront(), new Vector3d()));
         double sign = -Math.signum(drive_xz_sc.cross(head_xz_sc, new Vector3d()).y());
         double angle = drive_xz_sc.angle(head_xz_sc);
         Double bias = blackboard.get(NavalAddresses.RUDDER_BIAS);
         double rudder = bias != null
            ? bias * this.params.cruiseMaxAngularVelocity()
            : Math.min(angle / Math.toRadians(60.0), 1.0) * sign * this.params.cruiseMaxAngularVelocity();
         this.control.setRudder(rudder);
         this.control.setThrust(r_sign * speed);
         return Status.FAILURE;
      }
   }

   protected Status idle(Blackboard blackboard) {
      this.control.setThrust(0.0);
      this.control.setRudder(0.0);
      return Status.SUCCESS;
   }
}
