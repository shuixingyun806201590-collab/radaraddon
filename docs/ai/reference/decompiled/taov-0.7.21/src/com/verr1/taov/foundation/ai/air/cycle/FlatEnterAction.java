package com.verr1.taov.foundation.ai.air.cycle;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.IAirAIFlatConfig;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.TaovMathUtils;
import org.joml.Quaterniondc;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class FlatEnterAction extends Action {
   private final IAirControlContext control;
   private final IAirAwareness awareness;
   private final IAirAIFlatConfig config;

   public FlatEnterAction(IAirControlContext control, IAirAwareness awareness, IAirAIFlatConfig config) {
      this.control = control;
      this.awareness = awareness;
      this.config = config;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      IAirParamsContext params = this.awareness.params().orElse(null);
      if (params == null) {
         return Status.FAILURE;
      } else {
         TaovDebugUtils.LOGGER.info("Flat Entering");
         Vector3dc p_wc = this.awareness.currentPosition();
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc head_wc = this.awareness.currentFront();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc p_tar = aimAt.position();
         Vector3dc rel_xz = MathUtils.safeNormalize(p_tar.sub(p_wc, new Vector3d()).setComponent(1, 0.0), new Vector3d(0.0, 0.0, 1.0));
         double awayDistance = this.config.leaveDistance();
         double h = this.awareness.currentHeight();
         double offset = MathUtils.relu(p_tar.y() - h);
         double side_lerp_dist = awayDistance * this.config.closeRate();
         double side_lerp_ratio = MathUtils.clamp(MathUtils.reverseLerp(side_lerp_dist, awayDistance, rel_xz.length()), 0.0, 0.7);
         Vector3dc lerp_rel_xz = TaovMathUtils.slerp(rel_xz, MathUtils.safeNormalize(v_tar, new Vector3d(0.0, 0.0, 1.0)), side_lerp_ratio);
         Vector3dc head_xz = MathUtils.safeNormalize(new Vector3d(head_wc).setComponent(1, 0.0), new Vector3d(0.0, 0.0, 1.0));
         Vector3dc lerp_xz = TaovMathUtils.slerp(head_xz, lerp_rel_xz, 0.3);
         AdaptivePivotPlanner.flatPivot(this.config.closeHeight() + offset, 0.7, new Vector2d(lerp_xz.x(), lerp_xz.z()), this.awareness, params, this.control);
         return p_tar.sub(p_wc, new Vector3d()).setComponent(1, 0.0).length() > awayDistance * this.config.closeRate() ? Status.RUNNING : Status.SUCCESS;
      }
   }
}
