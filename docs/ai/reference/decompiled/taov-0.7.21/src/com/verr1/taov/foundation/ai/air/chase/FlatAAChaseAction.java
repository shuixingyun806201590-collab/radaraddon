package com.verr1.taov.foundation.ai.air.chase;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.air.AttackAirAction;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.IAirAIDiveConfig;
import com.verr1.taov.foundation.ai.context.air.config.IAirChaseConfig;
import com.verr1.taov.foundation.ai.context.air.config.IAirSpaceConfig;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.results.ImpactResult;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dcAndDoubleResult;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.valkyrienskies.controls.AIControlUtils;
import com.verr1.taov.util.RecordReflectionUtils;
import com.verr1.taov.util.TaovMathUtils;
import java.awt.Color;
import org.joml.Quaterniondc;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class FlatAAChaseAction extends Action {
   private final IAirControlContext control;
   private final IAirAwareness awareness;
   private final IAirChaseConfig chaseConfig;
   private final IAirSpaceConfig spaceConfig;
   private final IAirAIDiveConfig diveConfig;

   public FlatAAChaseAction(
      IAirControlContext control, IAirAwareness awareness, IAirChaseConfig chaseConfig, IAirSpaceConfig spaceConfig, IAirAIDiveConfig diveConfig
   ) {
      this.control = control;
      this.awareness = awareness;
      this.chaseConfig = chaseConfig;
      this.diveConfig = diveConfig;
      this.spaceConfig = spaceConfig;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      IMultiTossableWeapon aa = this.awareness.getWeapon(WeaponGroup.CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN);
      aa = aa == null ? this.awareness.getWeapon(WeaponGroup.DUAL_CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) : aa;
      aa = aa == null ? this.awareness.getWeapon(WeaponGroup.CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) : aa;
      IAirParamsContext params = this.awareness.params().orElse(null);
      if (params != null && aa != null) {
         return this.performChase(blackboard, params, aa);
      } else {
         TaovMod.LOGGER.error("I don't have aa, quit");
         return Status.FAILURE;
      }
   }

   protected Status performChase(Blackboard blackboard, IAirParamsContext params, IMultiTossableWeapon aa) {
      BallisticPropertiesComponent property = RecordReflectionUtils.findBallistics(aa.property()).orElse(null);
      if (property == null) {
         TaovMod.LOGGER.warn(".Cannot Get Weapon Property At AA: expected: {}, got: {}", BallisticPropertiesComponent.class, aa.property().getClass());
         return Status.FAILURE;
      } else {
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc p_wc = this.awareness.currentPosition();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         Vector3dc h_wc = this.awareness.currentFront();
         Vector3dc h_xz_wc = new Vector3d(h_wc).setComponent(1, 0.0);
         double h = this.awareness.currentHeight();
         Vector3dc v_xz_wc = new Vector3d(v_wc).setComponent(1, 0.0);
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc pt_wc = aimAt.position();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc v_tar_xz = new Vector3d(v_tar).setComponent(1, 0.0);
         Vector3dc rel_wc_xyz = pt_wc.sub(p_wc, new Vector3d());
         Vector3dc rel_wc_xz = new Vector3d(rel_wc_xyz).setComponent(1, 0.0);
         double w = AIAirForceInducer.wm(v_wc, w_wc, s2w, params);
         double safeDistance = v_wc.length() / (w + 0.01);
         double offset = MathUtils.relu(pt_wc.y() - h);
         double c = property.drag();
         double g = property.gravity();
         Vector3dc v_toss = aa.tossVelocity();
         Vector3dc p_toss = aa.tossPosition();
         ImpactResult impact_res = Ballistics.bombImpact(v_toss, p_toss, pt_wc.y(), c, g);
         boolean loss = !impact_res.status().equals("valid");
         double t_hit = loss ? 0.0 : impact_res.t();
         if (loss) {
            TaovDebugUtils.LOGGER.info("Fail To Compute Drop Time: {}", impact_res);
         } else {
            TaovDebugUtils.safeRenderBox(impact_res.impact(), this.hashCode(), Color.GREEN, 1);
         }

         double t_hit_ratio = 1.5;
         double prep_tol = 20.0;
         double axis_tol = 20.0;
         Vector3dc p_rel_impact_xz = impact_res.impact().sub(p_wc, new Vector3d()).setComponent(1, 0.0);
         Vector3dc meet_xz = rel_wc_xz.fma(t_hit, v_tar_xz, new Vector3d());
         Vector3dc meet_aim_xz = rel_wc_xz.fma(t_hit * t_hit_ratio, v_tar_xz, new Vector3d());
         Vector3dc rel_impact_meet = p_rel_impact_xz.sub(meet_xz, new Vector3d());
         Vector3dc impact_rel_axis = AIControlUtils.projection(rel_impact_meet, MathUtils.safeNormalize(v_tar_xz, new Vector3d(0.0, 0.0, 1.0)));
         Vector3dc impact_per_axis = rel_impact_meet.sub(impact_rel_axis, new Vector3d());
         double loss_axis = impact_rel_axis.length();
         double loss_perp = impact_per_axis.length();
         double min_speed = params.idealSpeed() * 0.5;
         double dist_smooth = 120.0;
         double sign_err = -Math.signum(rel_impact_meet.dot(meet_xz));
         double dist_err = sign_err * AIControlUtils.projection(rel_impact_meet, meet_xz).length() / dist_smooth;
         double factor = 0.5 * (1.0 + MathUtils.clamp(dist_err, 1.0));
         double speed = MathUtils.lerp(factor, min_speed, params.idealSpeed());
         if (h_xz_wc.angle(meet_aim_xz) > Math.PI / 2
            || this.awareness.isInLossCone(aimAt, safeDistance)
            || rel_wc_xz.length() < this.chaseConfig.chaseSafeDistance()) {
            TaovDebugUtils.LOGGER.info("Chasing Lost");
            return Status.FAILURE;
         } else if (loss_axis < axis_tol && loss_perp < prep_tol) {
            return multiToss(aa);
         } else {
            Vector3dc aim_safe = TaovMathUtils.rotateAlign(h_xz_wc, meet_aim_xz, Math.toRadians(40.0));
            if (this.diveConfig.dive()) {
               AdaptivePivotPlanner.divePivot(
                  this.diveConfig.diveAimHeight(),
                  this.diveConfig.diveLowHeight(),
                  this.diveConfig.diveLoweringStart(),
                  offset,
                  this.diveConfig.diveCloseRange(),
                  this.diveConfig.diveClosingStart(),
                  1.0,
                  new Vector3d(meet_aim_xz).setComponent(1, rel_wc_xyz.y()),
                  this.awareness,
                  params,
                  this.control
               );
            } else {
               AdaptivePivotPlanner.flatPivot(
                  this.chaseConfig.evadeChaseHeight() + offset, 0.7, new Vector2d(aim_safe.x(), aim_safe.z()), this.awareness, params, this.control
               );
            }

            TaovDebugUtils.LOGGER.info("speed: {}, erd: {}", speed, rel_impact_meet.length() / dist_smooth);
            this.control.setSpeed(speed);
            return Status.SUCCESS;
         }
      }
   }

   public static Status multiToss(IMultiTossableWeapon weapon) {
      if (weapon.cooldown() <= 0 && weapon.remain() > 0) {
         weapon.fire();
      }

      return Status.SUCCESS;
   }

   protected Status performAAChase(Blackboard blackboard, IAirParamsContext params, IMultiTossableWeapon aa) {
      BallisticPropertiesComponent property = RecordReflectionUtils.findBallistics(aa.property()).orElse(null);
      if (property == null) {
         TaovMod.LOGGER.warn("Cannot Get Weapon Property At AA: expected: {}, got: {}", BallisticPropertiesComponent.class, aa.property().getClass());
         return Status.FAILURE;
      } else {
         TaovDebugUtils.LOGGER.info("Chasing AA");
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc p_wc = this.awareness.currentPosition();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         Vector3dc h_wc = this.awareness.currentFront();
         Vector3dc h_xz_wc = new Vector3d(h_wc).setComponent(1, 0.0);
         double h = this.awareness.currentHeight();
         Vector3dc v_xz_wc = new Vector3d(v_wc).setComponent(1, 0.0);
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc pt_wc = aimAt.position();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc v_tar_xz = new Vector3d(v_tar).setComponent(1, 0.0);
         Vector3dc rel_wc_xyz = pt_wc.sub(p_wc, new Vector3d());
         Vector3dc rel_wc_xz = new Vector3d(rel_wc_xyz).setComponent(1, 0.0);
         double w = AIAirForceInducer.wm(v_wc, w_wc, s2w, params);
         double safeDistance = v_wc.length() / (w + 0.01);
         double offset = MathUtils.relu(pt_wc.y() - h);
         double c = property.drag();
         double g = property.gravity();
         double t_extrapolate = this.spaceConfig.aimExtrapolate();
         Vector3dc rel_wc = pt_wc.sub(p_wc, new Vector3d());
         Vector3dc pt_extrapolate = new Vector3d(pt_wc).fma(t_extrapolate, v_tar);
         Vector3dc aim = AttackAirAction.standardAimPredict(aa.muzzleVelocity(), pt_extrapolate, p_wc, v_tar, v_wc, w_wc, rel_wc, s2w, aa.offsetInShip(), c, g);
         Vector3dcAndDoubleResult aimLoss = AttackAirAction.standardAimLoss(
            aa.muzzleVelocity(), pt_wc, p_wc, v_tar, v_wc, w_wc, h_wc, s2w, aa.offsetInShip(), c, g
         );
         TaovDebugUtils.safeRenderLine(p_wc, p_wc.fma(6.0, aim, new Vector3d()), 1.0, this.hashCode() ^ 13, Color.CYAN);
         TaovDebugUtils.safeRenderBox(pt_extrapolate.add(aimLoss.vector(), new Vector3d()), 0.5, this.hashCode() ^ 17, Color.MAGENTA, 1);
         if (aimLoss.status().equals("valid") && Ballistics.lengthXZ(aimLoss.vector()) < 35.0 && Math.abs(aimLoss.vector().y()) < 10.0) {
            TaovDebugUtils.LOGGER.debug("fire");
            aa.fire();
         }

         Vector3dc meet_xz = pt_extrapolate.sub(p_wc, new Vector3d());
         Vector3dc aimLossVector = (Vector3dc)(aimLoss.status().equals("valid") ? aimLoss.vector() : new Vector3d());
         double min_speed = params.idealSpeed() * 0.5;
         double dist_smooth = 120.0;
         double sign_err = -Math.signum(aimLossVector.dot(meet_xz));
         double dist_err = sign_err * AIControlUtils.projection(aimLossVector, meet_xz).length() / dist_smooth;
         double factor = 0.5 * (1.0 + MathUtils.clamp(dist_err, 1.0));
         double speed = MathUtils.lerp(factor, min_speed, params.idealSpeed());
         Vector3dc aim_safe = TaovMathUtils.rotateAlign(h_xz_wc, aim, Math.toRadians(40.0));
         boolean aimLost = h_xz_wc.angle(aim) > Math.PI / 2;
         boolean inLossCone = this.awareness.isInLossCone(aimAt, safeDistance);
         boolean tooClose = rel_wc_xz.length() < this.chaseConfig.chaseSafeDistance();
         if (!aimLost && !inLossCone && !tooClose) {
            TaovDebugUtils.LOGGER.info("speed: {}", speed);
            AdaptivePivotPlanner.dynamicPivot(aim_safe, 0.7, 0.0, this.awareness, params, this.control);
            this.control.setSpeed(speed);
            return Status.SUCCESS;
         } else {
            String reason = aimLost ? "aimLost" : (inLossCone ? "inLossCone" : "tooClose");
            TaovDebugUtils.LOGGER.info("Chasing Lost, {}", reason);
            return Status.FAILURE;
         }
      }
   }
}
