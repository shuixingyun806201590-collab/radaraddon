package com.verr1.taov.foundation.ai.air.pivots;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.air.AttackAirAction;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.util.TaovMathUtils;
import java.awt.Color;
import java.util.function.BiFunction;
import org.joml.Quaterniondc;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AdaptivePivotPlanner {
   public static void pivotTo(double delta, Vector3dc rel_wc, Vector3dc head_wc, IAirControlContext control, IAirAwareness awareness) {
      Vector3dc target_wc = AttackAirAction.computeView(head_wc, rel_wc, delta);
      control.overrideTargetDirection(target_wc);
      TaovDebugUtils.safeRenderBox(awareness.currentPosition().fma(12.0, target_wc, new Vector3d()), control, Color.RED, 1);
   }

   public static void lerpPivot(
      double h,
      double rw,
      double deg,
      boolean clockwise,
      Vector2dc dir_xz,
      Vector2dc head_xz,
      IAirAwareness awareness,
      IAirParamsContext params,
      IAirControlContext control
   ) {
      int sign = clockwise ? 1 : -1;
      double angle = Math.abs(head_xz.angle(dir_xz));
      Vector3dc lerp_xz = new Vector3d(head_xz.x(), 0.0, head_xz.y()).rotateY((double)sign * MathUtils.clamp(angle, Math.toRadians(deg)), new Vector3d());
      flatPivot(h, rw, new Vector2d(lerp_xz.x(), lerp_xz.z()), awareness, params, control);
   }

   public static double futureHeight(IAirAwareness awareness, double t_predict, int samples, int side, int side_spacing) {
      Vector3dc v_wc = awareness.currentVelocity();
      Vector3dc p_wc = awareness.currentPosition();
      Vector3dc v_xz_wc = new Vector3d(v_wc.x(), 0.0, v_wc.z());
      Vector3dc v_xz_norm = MathUtils.safeNormalize(v_xz_wc, new Vector3d(0.0, 0.0, 1.0));
      Vector3dc v_xz_left = v_xz_norm.rotateY(Math.PI / 2, new Vector3d());
      double dist_foresee = t_predict * v_xz_wc.length();
      BiFunction<Double, Double, Double> reducer = Math::max;
      double result = 0.0;

      for (int s = 0; s < side; s++) {
         double side_offset = side == 1 ? 0.0 : MathUtils.lerp((double)s / (double)(side - 1), (double)(-side_spacing), (double)side_spacing);

         for (int i = 0; i < samples; i++) {
            double d_foresee = MathUtils.lerp((double)i / (double)samples, 0.0, dist_foresee);
            Vector3dc p_sample = p_wc.fma(d_foresee, v_xz_norm, new Vector3d()).fma(side_offset, v_xz_left);
            double sample = (double)awareness.heightAt(p_sample.x(), p_sample.z());
            result = reducer.apply(result, sample);
         }
      }

      return result;
   }

   public static void flatPivot(double h, double rw, Vector2dc direction, IAirAwareness awareness, IAirParamsContext params, IAirControlContext control) {
      double length_dir = direction.length();
      Vector2dc dirNorm = direction.div(length_dir + 0.001, new Vector2d());
      Vector3dc v_wc = awareness.currentVelocity();
      Vector3dc p_wc = awareness.currentPosition();
      double h0 = awareness.currentHeight();
      double h1 = futureHeight(awareness, 1.0, 5, 2, 3);
      double ch = p_wc.y() - Math.max(h0, h1);
      double foresee_dist = Math.max(v_wc.length() * 2.0, 10.0);
      Vector3dc foresee = new Vector3d(foresee_dist * dirNorm.x(), h - ch, foresee_dist * dirNorm.y());
      dynamicPivot(foresee, rw, 0.0, awareness, params, control);
   }

   public static void divePivot(
      double ah,
      double sh0,
      double sh1,
      double oh,
      double sd0,
      double sd1,
      double rw,
      Vector3dc rel_xyz,
      IAirAwareness awareness,
      IAirParamsContext params,
      IAirControlContext control
   ) {
      Vector3dc p_wc = awareness.currentPosition();
      double h0 = awareness.currentHeight();
      double h1 = futureHeight(awareness, 1.0, 5, 2, 6);
      double ch = p_wc.y() - (Math.max(h0, h1) + oh);
      double cd = Math.sqrt(rel_xyz.x() * rel_xyz.x() + rel_xyz.z() * rel_xyz.z());
      double rh = MathUtils.clamp((ch - sh1) / sh0, 0.0, 1.0);
      double rd = MathUtils.clamp((sd1 - cd) / sd0, 0.0, 1.0);
      double h = MathUtils.lerp((3.0 * rh + rd) / 4.0, ah, 0.0);
      dynamicPivot(new Vector3d(rel_xyz).add(0.0, h, 0.0), rw, 0.0, awareness, params, control);
   }

   public static void dynamicPivotV1(Vector3dc rel_wc, double rw, double hr, IAirAwareness awareness, IAirParamsContext params, IAirControlContext control) {
      Vector3dc v_wc = awareness.currentVelocity();
      Vector3dc w_wc = awareness.currentAngularVelocity();
      Quaterniondc s2w = awareness.currentQuaternion();
      Vector3dc head_wc = awareness.currentFront();
      Vector3dc rel_wc0 = rel_wc.normalize(new Vector3d());
      Vector3d rel_wc1 = TaovMathUtils.slerp(rel_wc0, new Vector3d(0.0, 1.0, 0.0), 0.0);
      Vector3dc rel_wc2 = TaovMathUtils.rotateAlign(head_wc, rel_wc1, Math.toRadians(40.0));
      Vector3dc cls_wc = awareness.collisionAvoidanceControl(rel_wc2);
      Vector3dc rel_wc3 = TaovMathUtils.rotateAlign(rel_wc2, cls_wc, Math.toRadians(40.0));
      double pivot = AttackAirAction.dynamicPivotRate(rel_wc3, head_wc, v_wc, w_wc, s2w, params, rw);
      control.setSpeed(params.idealSpeed());
      pivotTo(pivot, rel_wc3, head_wc, control, awareness);
   }

   public static void dynamicPivot(Vector3dc rel_wc, double rw, double hr, IAirAwareness awareness, IAirParamsContext params, IAirControlContext control) {
      Vector3dc v_wc = awareness.currentVelocity();
      Vector3dc w_wc = awareness.currentAngularVelocity();
      Quaterniondc s2w = awareness.currentQuaternion();
      Vector3dc head_wc = awareness.currentFront();
      Vector3dc rel_wc0 = rel_wc.normalize(new Vector3d());
      Vector3dc rel_wc1 = TaovMathUtils.slerp(rel_wc0, new Vector3d(0.0, 1.0, 0.0), 0.0);
      Vector3dc rel_wc2 = TaovMathUtils.rotateAlign(head_wc, rel_wc1, Math.toRadians(40.0));
      Vector3dc cls_wc = awareness.collisionAvoidanceControl(rel_wc2);
      double cas = MathUtils.clamp(cls_wc.length(), 1.0);
      Vector3dc rel_wc3 = TaovMathUtils.rotateAlign(rel_wc2, cls_wc, Math.toRadians(40.0) * cas);
      double pivot = AttackAirAction.dynamicPivotRate(rel_wc3, head_wc, v_wc, w_wc, s2w, params, rw);
      control.setSpeed(params.idealSpeed());
      pivotTo(pivot, rel_wc3, head_wc, control, awareness);
   }

   public static void stablePivot(
      Vector3dc dir,
      double rw,
      double speed,
      Vector3dc head_wc,
      Vector3dc v_wc,
      Vector3dc w_wc,
      Vector3dc p_wc,
      Quaterniondc s2w,
      IAirParamsContext params,
      IAirControlContext control
   ) {
      double pivot = AttackAirAction.dynamicPivotRate(dir, head_wc, v_wc, w_wc, s2w, params, rw);
      Vector3dc aim = AttackAirAction.computeView(head_wc, dir, pivot);
      control.setSpeed(speed);
      control.overrideTargetDirection(aim);
      TaovDebugUtils.safeRenderBox(p_wc.fma(12.0, aim, new Vector3d()), control, Color.RED, 1);
   }

   public static void avoidPivot(Vector3dc dir_intend, double speed, double rw, IAirAwareness awareness, IAirParamsContext params, IAirControlContext control) {
   }
}
