package com.verr1.taov.experimental.decide.nodes;

import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.config.AIParam;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Vector3d;

public class ClimbAction extends Action {
   private final AirDecisionRuntime runtime;
   @AIParam(
      key = "climbSpeed",
      description = "Desired speed while climbing.",
      min = 0.0
   )
   private double climbSpeed = 35.0;
   @AIParam(
      key = "upBlend",
      description = "Blend factor between front(0) and up(1) for climb direction.",
      min = 0.0,
      max = 1.0
   )
   private double upBlend = 0.8;
   @AIParam(
      key = "manual",
      description = "Whether to drive flight controller in manual mode."
   )
   private boolean manual = false;

   public ClimbAction(AirDecisionRuntime runtime) {
      this.runtime = runtime;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      double blend = Math.max(0.0, Math.min(1.0, this.upBlend));
      Vector3d front = new Vector3d(this.runtime.sense().front());
      Vector3d up = new Vector3d(0.0, 1.0, 0.0);
      Vector3d climbDirection = front.mul(1.0 - blend).add(up.mul(blend));
      if (climbDirection.lengthSquared() < 1.0E-6) {
         climbDirection.set(0.0, 1.0, 0.0);
      } else {
         climbDirection.normalize();
      }

      this.runtime.commands().setManual(this.manual).setTargetDirection(climbDirection).setSpeed(this.climbSpeed);
      return Status.RUNNING;
   }
}
