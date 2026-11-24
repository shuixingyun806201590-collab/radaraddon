package com.verr1.taov.foundation.ai.air;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.IAirAIFlatConfig;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import java.util.function.BiFunction;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class TestPivotAction extends Action {
   private final IAirControlContext control;
   private final IAirAwareness awareness;
   private final IAirAIFlatConfig config;
   public volatile Vector3d currentDirection = new Vector3d();

   public void overrideDirectionX(double v) {
      this.currentDirection.x = v;
   }

   public void overrideDirectionY(double v) {
      this.currentDirection.y = v;
   }

   public void overrideDirectionZ(double v) {
      this.currentDirection.z = v;
   }

   public TestPivotAction(IAirControlContext control, IAirAwareness awareness, IAirAIFlatConfig config) {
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
         new Vector3d(this.currentDirection);
         freePivotTest(0.7, this.currentDirection, this.awareness, params, this.control);
         return Status.RUNNING;
      }
   }

   public static double futureHeight(IAirAwareness awareness) {
      Vector3dc v_wc = awareness.currentVelocity();
      Vector3dc p_wc = awareness.currentPosition();
      double t_predict = 2.0;
      int samples = 5;
      int side = 2;
      int side_spacing = 6;
      Vector3dc v_xz_wc = new Vector3d(v_wc.x(), 0.0, v_wc.z());
      Vector3dc v_xz_norm = MathUtils.safeNormalize(v_xz_wc, new Vector3d(0.0, 0.0, 1.0));
      Vector3dc v_xz_left = v_xz_norm.rotateY(Math.PI / 2, new Vector3d());
      double dist_foresee = t_predict * v_xz_wc.length();
      BiFunction<Double, Double, Double> reducer = Math::max;
      double result = 0.0;

      for (int s = 0; s < side; s++) {
         double side_offset = MathUtils.lerp((double)s / (double)(side - 1), (double)(-side_spacing), (double)side_spacing);

         for (int i = 0; i < samples; i++) {
            double d_foresee = MathUtils.lerp((double)i / (double)samples, dist_foresee / 2.0, dist_foresee);
            Vector3dc p_sample = p_wc.fma(d_foresee, v_xz_norm, new Vector3d()).fma(side_offset, v_xz_left);
            double sample = (double)awareness.heightAt(p_sample.x(), p_sample.z());
            result = reducer.apply(result, sample);
         }
      }

      return result;
   }

   public static void flatPivotTest(double h, double rw, Vector2dc direction, IAirAwareness awareness, IAirParamsContext params, IAirControlContext control) {
      double length_dir = direction.length();
      Vector2dc dirNorm = direction.div(length_dir + 0.001, new Vector2d());
      Vector3dc v_wc = awareness.currentVelocity();
      Vector3dc p_wc = awareness.currentPosition();
      double ch = p_wc.y() - awareness.currentHeight();
      double foresee_dist = Math.max(v_wc.length() * 0.5, 10.0);
      Vector3dc foresee = new Vector3d(foresee_dist * dirNorm.x(), 0.0, foresee_dist * dirNorm.y());
      AdaptivePivotPlanner.dynamicPivot(foresee, rw, 0.0, awareness, params, control);
   }

   public static void freePivotTest(double rw, Vector3dc direction, IAirAwareness awareness, IAirParamsContext params, IAirControlContext control) {
      AdaptivePivotPlanner.dynamicPivot(direction, rw, 0.0, awareness, params, control);
   }
}
