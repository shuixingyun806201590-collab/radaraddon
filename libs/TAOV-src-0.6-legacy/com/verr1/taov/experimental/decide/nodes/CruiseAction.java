package com.verr1.taov.experimental.decide.nodes;

import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.config.AIParam;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Vector3d;

public class CruiseAction extends Action {
   private final AirDecisionRuntime runtime;
   @AIParam(
      key = "cruiseSpeed",
      description = "Desired speed while cruising.",
      min = 0.0
   )
   private double cruiseSpeed = 28.0;
   @AIParam(
      key = "manual",
      description = "Whether to drive flight controller in manual mode."
   )
   private boolean manual = false;

   public CruiseAction(AirDecisionRuntime runtime) {
      this.runtime = runtime;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      Vector3d front = new Vector3d(this.runtime.sense().front());
      if (front.lengthSquared() < 1.0E-6) {
         front.set(0.0, 0.0, 1.0);
      } else {
         front.normalize();
      }

      this.runtime.commands().setManual(this.manual).setTargetDirection(front).setSpeed(this.cruiseSpeed);
      return Status.RUNNING;
   }
}
