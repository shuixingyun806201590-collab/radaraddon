package com.verr1.taov.foundation.ai.air.chase;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.IAirChaseConfig;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class FlatEvadeUpAction extends Action {
   private final IAirControlContext control;
   private final IAirAwareness awareness;
   private final IAirChaseConfig config;

   public FlatEvadeUpAction(IAirControlContext control, IAirAwareness awareness, IAirChaseConfig config) {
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
         TaovDebugUtils.LOGGER.info("Chasing Evade");
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc p_wc = this.awareness.currentPosition();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         Vector3dc h_wc = this.awareness.currentFront();
         Vector3dc h_xz_wc = new Vector3d(h_wc).setComponent(1, 0.0);
         double height = this.awareness.currentHeight();
         double h = p_wc.y() - height;
         Vector3dc v_xz_wc = new Vector3d(v_wc).setComponent(1, 0.0);
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc pt_wc = aimAt.position();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc v_tar_xz = new Vector3d(v_tar).setComponent(1, 0.0);
         Vector3dc rel_wc_xyz = pt_wc.sub(p_wc, new Vector3d());
         Vector3dc rel_wc_xz = new Vector3d(rel_wc_xyz).setComponent(1, 0.0);
         double offset = MathUtils.relu(pt_wc.y() - height);
         double h_o = this.config.evadeUpHeight() + offset;
         AdaptivePivotPlanner.dynamicPivot(new Vector3d(0.0, 1.0, 0.0), 0.7, 0.0, this.awareness, params, this.control);
         return h < h_o + this.config.evadeUpHeight() ? Status.RUNNING : Status.SUCCESS;
      }
   }
}
