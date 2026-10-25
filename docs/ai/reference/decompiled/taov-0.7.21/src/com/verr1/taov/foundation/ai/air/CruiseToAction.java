package com.verr1.taov.foundation.ai.air;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CruiseToAction extends Action {
   private final IAirAwareness awareness;
   private final IAirControlContext control;

   public CruiseToAction(IAirAwareness awareness, IAirControlContext control) {
      this.awareness = awareness;
      this.control = control;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      INonNullAITarget anchor = this.awareness.targeter().attackTarget();
      IAirParamsContext params = this.awareness.params().orElse(null);
      if (params == null) {
         return Status.FAILURE;
      } else if (anchor.status() != TargetStatus.FIXED_WAYPOINT) {
         return Status.SUCCESS;
      } else {
         TaovDebugUtils.LOGGER.info("Cruising To");
         Vector3dc pa_wc = anchor.position();
         Vector3dc head_wc = this.awareness.currentFront();
         Vector3dc rel_xyz = this.awareness.relativeTo(pa_wc);
         double y_flat = pa_wc.y();
         Vector3dc head_xz = MathUtils.safeNormalize(new Vector3d(head_wc).setComponent(1, 0.0), new Vector3d(0.0, 0.0, 1.0));
         AdaptivePivotPlanner.lerpPivot(
            y_flat, 0.7, 30.0, true, new Vector2d(rel_xyz.x(), rel_xyz.z()), new Vector2d(head_xz.x(), head_xz.z()), this.awareness, params, this.control
         );
         return Status.RUNNING;
      }
   }
}
