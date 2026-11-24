package com.verr1.taov.foundation.ai.air;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.ICruiseAnchorConfig;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import java.util.concurrent.atomic.AtomicBoolean;
import org.joml.Quaterniondc;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CruiseAnchorAction extends Action {
   private final IAirAwareness awareness;
   private final IAirControlContext control;
   private final ICruiseAnchorConfig config;
   private final AtomicBoolean latch = new AtomicBoolean(true);
   private boolean clockWise = false;

   public CruiseAnchorAction(IAirAwareness awareness, IAirControlContext control, ICruiseAnchorConfig config) {
      this.awareness = awareness;
      this.control = control;
      this.config = config;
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
         TaovDebugUtils.LOGGER.info("Anchoring");
         Vector3dc ps_wc = this.awareness.currentPosition();
         Vector3dc pa_wc = anchor.position();
         Vector3dc rel_xyz = this.awareness.relativeTo(pa_wc);
         Vector3dc rel_xz = new Vector3d(rel_xyz.x(), 0.0, rel_xyz.z());
         Vector3dc head_wc = this.awareness.currentFront();
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         double dist_xz = Ballistics.lengthXZ(rel_xyz);
         double y_flat = pa_wc.y();
         double heuristic_dist = this.config.heuristicDist();
         double closing_soften_power = this.config.closingSoftenPower();
         double max_rw = this.config.maxRw();
         double min_rw = this.config.minRw();
         double dist_ratio = MathUtils.clamp(Math.pow(MathUtils.clamp(dist_xz / heuristic_dist, 1.0), closing_soften_power), min_rw / max_rw, 1.0);
         this.latchWith(dist_xz, 100.0, 50.0);
         Vector3dc head_xz = MathUtils.safeNormalize(new Vector3d(head_wc).setComponent(1, 0.0), new Vector3d(0.0, 0.0, 1.0));
         AdaptivePivotPlanner.lerpPivot(
            y_flat,
            max_rw * dist_ratio,
            this.config.pvtDegree(),
            this.clockWise,
            new Vector2d(rel_xz.x(), rel_xz.z()),
            new Vector2d(head_xz.x(), head_xz.z()),
            this.awareness,
            params,
            this.control
         );
         return Status.RUNNING;
      }
   }

   private void latchWith(double vr, double hi, double lo) {
      if (vr > hi && !this.latch.get()) {
         this.latch.set(true);
      }

      if (vr < lo && this.latch.get()) {
         this.latch.set(false);
         if (Math.random() < 0.75) {
            this.clockWise = !this.clockWise;
         }
      }
   }
}
