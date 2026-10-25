package com.verr1.taov.foundation.ai.air.cycle;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedProjectileProperties;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedRocketProjectileProperties;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedTorpedoProjectileProperties;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.IAirAIDiveConfig;
import com.verr1.taov.foundation.ai.context.air.config.IAirAIFlatConfig;
import com.verr1.taov.foundation.ai.context.air.config.ITossConfig;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.Optimizers;
import com.verr1.taov.foundation.ai.numeric.results.ImpactResult;
import com.verr1.taov.foundation.ai.numeric.results.OneNumericResult;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.valkyrienskies.controls.AIControlUtils;
import java.awt.Color;
import java.util.Objects;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class FlatAdjustAction extends Action {
   private final IAirControlContext control;
   private final IAirAwareness awareness;
   private final IAirAIFlatConfig flatConfig;
   private final IAirAIDiveConfig diveConfig;
   private final ITossConfig tossConfig;

   public FlatAdjustAction(
      IAirControlContext control, IAirAwareness awareness, IAirAIFlatConfig flatConfig, IAirAIDiveConfig diveConfig, ITossConfig tossConfig
   ) {
      this.control = control;
      this.awareness = awareness;
      this.flatConfig = flatConfig;
      this.diveConfig = diveConfig;
      this.tossConfig = tossConfig;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      WeaponGroup selected = blackboard.get(FlatArsenalAction.CURRENT_SELECTED);
      TaovDebugUtils.LOGGER.info("Flat Adjusting with selected {}", selected);
      IMultiTossableWeapon weapon = this.getWeapon(selected);
      if (selected != null && weapon != null) {
         return switch (selected) {
            case TORPEDO -> this.performTorpedo(blackboard, weapon);
            case BOMB -> this.performBomb(blackboard, weapon);
            case ROCKET -> this.performRocket(blackboard, weapon);
            case BOUNCER -> this.performBouncer(blackboard, weapon);
            default -> Status.FAILURE;
         };
      } else {
         TaovDebugUtils.LOGGER.info("I don't have any weapons, why? selected: {}, got: {}", selected, weapon);
         return Status.FAILURE;
      }
   }

   @Nullable
   public IMultiTossableWeapon getWeapon(WeaponGroup group) {
      return this.awareness.getWeapon(group, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN);
   }

   protected Status performRocket(Blackboard blackboard, IMultiTossableWeapon rocket) {
      IAirParamsContext params = this.awareness.params().orElse(null);
      RackedRocketProjectileProperties property = rocket.property(RackedRocketProjectileProperties.class);
      if (property == null) {
         TaovMod.LOGGER.warn("Cannot Get Weapon Property At Rocket: expected: {}, got: {}", BallisticPropertiesComponent.class, rocket.property().getClass());
         return Status.FAILURE;
      } else if (params == null) {
         TaovDebugUtils.LOGGER.info("Cannot Get Air Params At Rocket");
         return Status.FAILURE;
      } else {
         TaovDebugUtils.LOGGER.info("Rocket");
         Vector3dc p_wc = this.awareness.currentPosition();
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc h_wc = this.awareness.currentFront();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         double w = AIAirForceInducer.wm(v_wc, w_wc, s2w, params);
         double safeDistance = v_wc.length() / (w + 0.01);
         Vector3dc p_xz_wc = new Vector3d(p_wc).setComponent(1, 0.0);
         Vector3dc v_xz_wc = new Vector3d(v_wc).setComponent(1, 0.0);
         double vp = v_xz_wc.length();
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc p_tar = aimAt.position();
         Vector3dc v_tar_xz = new Vector3d(v_tar).setComponent(1, 0.0);
         Vector3dc rel_xyz = p_tar.sub(p_wc, new Vector3d());
         Vector3dc rel_xz = new Vector3d(rel_xyz).setComponent(1, 0.0);
         double h = this.awareness.currentHeight();
         double offset = MathUtils.relu(p_tar.y() - h);
         double c = property.ballistics().drag();
         double g = property.ballistics().gravity();
         double vss = (double)property.steadyStateVel();
         int tht = property.thrustTime();
         double th = 0.12;
         Vector3dc v_toss = rocket.tossVelocity();
         Vector3dc p_toss = rocket.tossPosition();
         ImpactResult impact_res = Ballistics.rocketImpactNumeric(v_toss, p_toss, p_tar.y(), c, g, th, tht, vss);
         boolean loss = !impact_res.status().equals("valid");
         double t_hit = loss ? 0.0 : impact_res.t();
         if (loss) {
            TaovDebugUtils.LOGGER.info("Fail To Compute Drop Time: {}", impact_res);
         } else {
            TaovDebugUtils.safeRenderBox(impact_res.impact(), this, Color.GREEN, 1);
            TaovDebugUtils.LOGGER.info("Computed Drop Time: {}", t_hit);
         }

         double t_hit_ratio = 1.0;
         double prep_tol = this.tossConfig.perpTol();
         double axis_tol = this.tossConfig.axisTol();
         Vector3dc p_rel_impact_xz = impact_res.impact().sub(p_wc, new Vector3d()).setComponent(1, 0.0);
         Vector3dc meet_xz = rel_xz.fma(t_hit, v_tar_xz, new Vector3d());
         Vector3dc meet_aim_xz = rel_xz.fma(t_hit * t_hit_ratio, v_tar_xz, new Vector3d());
         Vector3dc rel_impact_meet = p_rel_impact_xz.sub(meet_xz, new Vector3d());
         Vector3dc impact_rel_axis = AIControlUtils.projection(rel_impact_meet, MathUtils.safeNormalize(v_tar_xz, new Vector3d(0.0, 0.0, 1.0)));
         Vector3dc impact_per_axis = rel_impact_meet.sub(impact_rel_axis, new Vector3d());
         double loss_axis = impact_rel_axis.length();
         double loss_perp = impact_per_axis.length();
         if (this.diveConfig.dive()) {
            AdaptivePivotPlanner.divePivot(
               this.diveConfig.diveAimHeight(),
               this.diveConfig.diveLowHeight(),
               this.diveConfig.diveLoweringStart(),
               offset,
               this.diveConfig.diveCloseRange(),
               this.diveConfig.diveClosingStart(),
               1.0,
               new Vector3d(meet_aim_xz).setComponent(1, rel_xyz.y()),
               this.awareness,
               params,
               this.control
            );
         } else {
            AdaptivePivotPlanner.flatPivot(
               this.flatConfig.finalHeight() + offset, 1.0, new Vector2d(meet_xz.x(), meet_xz.z()), this.awareness, params, this.control
            );
         }

         TaovDebugUtils.LOGGER.info("pivot angle: {}, d0: {}, d1: {}", meet_xz.angle(v_xz_wc), loss_axis, loss_perp);
         if (loss_axis < axis_tol && loss_perp < prep_tol) {
            return multiToss(rocket);
         } else if (!this.awareness.isInLossCone(meet_xz.add(p_wc, new Vector3d()), safeDistance) && !(v_xz_wc.angle(rel_xz) > Math.PI / 2)) {
            return Status.RUNNING;
         } else {
            TaovDebugUtils.LOGGER.info("..losing target");
            return Status.FAILURE;
         }
      }
   }

   protected Status performBomb(Blackboard blackboard, IMultiTossableWeapon weapon) {
      IAirParamsContext params = this.awareness.params().orElse(null);
      RackedProjectileProperties property = weapon.property(RackedProjectileProperties.class);
      if (property == null) {
         TaovMod.LOGGER.warn("Cannot Get Weapon Property At Bomb: expected: {}, got: {}", RackedProjectileProperties.class, weapon.property().getClass());
         return Status.FAILURE;
      } else if (params == null) {
         TaovDebugUtils.LOGGER.info("Cannot Get Air Params At Bomb");
         return Status.FAILURE;
      } else {
         TaovDebugUtils.LOGGER.info("Bomb");
         Vector3dc p_wc = this.awareness.currentPosition();
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc h_wc = this.awareness.currentFront();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         double w = AIAirForceInducer.wm(v_wc, w_wc, s2w, params);
         double safeDistance = v_wc.length() / (w + 0.01);
         Vector3dc p_xz_wc = new Vector3d(p_wc).setComponent(1, 0.0);
         Vector3dc v_xz_wc = new Vector3d(v_wc).setComponent(1, 0.0);
         double vp = v_xz_wc.length();
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc p_tar = aimAt.position();
         Vector3dc v_tar_xz = new Vector3d(v_tar).setComponent(1, 0.0);
         Vector3dc rel_xyz = p_tar.sub(p_wc, new Vector3d());
         Vector3dc rel_xz = new Vector3d(rel_xyz).setComponent(1, 0.0);
         double h = this.awareness.currentHeight();
         double offset = MathUtils.relu(p_tar.y() - h);
         double c = property.ballistics().drag();
         double g = property.ballistics().gravity();
         Vector3dc v_toss = weapon.tossVelocity();
         Vector3dc p_toss = weapon.tossPosition();
         ImpactResult impact_res = Ballistics.bombImpact(v_toss, p_toss, p_tar.y(), c, g);
         boolean loss = !impact_res.status().equals("valid");
         double t_hit = loss ? 0.0 : impact_res.t();
         if (loss) {
            TaovDebugUtils.LOGGER.info(".Fail To Compute Drop Time: {}", impact_res);
         } else {
            TaovDebugUtils.safeRenderBox(impact_res.impact(), this, Color.GREEN, 1);
            TaovDebugUtils.LOGGER.info(".Computed Drop Time: {}", t_hit);
         }

         double t_hit_ratio = 1.0;
         double prep_tol = this.tossConfig.perpTol();
         double axis_tol = this.tossConfig.axisTol();
         Vector3dc p_rel_impact_xz = impact_res.impact().sub(p_wc, new Vector3d()).setComponent(1, 0.0);
         Vector3dc meet_xz = rel_xz.fma(t_hit, v_tar_xz, new Vector3d());
         Vector3dc meet_aim_xz = rel_xz.fma(t_hit * t_hit_ratio, v_tar_xz, new Vector3d());
         Vector3dc rel_impact_meet = p_rel_impact_xz.sub(meet_xz, new Vector3d());
         Vector3dc impact_rel_axis = AIControlUtils.projection(rel_impact_meet, MathUtils.safeNormalize(v_tar_xz, new Vector3d(0.0, 0.0, 1.0)));
         Vector3dc impact_per_axis = rel_impact_meet.sub(impact_rel_axis, new Vector3d());
         double loss_axis = impact_rel_axis.length();
         double loss_perp = impact_per_axis.length();
         if (this.diveConfig.dive()) {
            AdaptivePivotPlanner.divePivot(
               this.diveConfig.diveAimHeight(),
               this.diveConfig.diveLowHeight(),
               this.diveConfig.diveLoweringStart(),
               offset,
               this.diveConfig.diveCloseRange(),
               this.diveConfig.diveClosingStart(),
               1.0,
               new Vector3d(meet_aim_xz).setComponent(1, rel_xyz.y()),
               this.awareness,
               params,
               this.control
            );
         } else {
            AdaptivePivotPlanner.flatPivot(
               this.flatConfig.finalHeight() + offset, 1.0, new Vector2d(meet_xz.x(), meet_xz.z()), this.awareness, params, this.control
            );
         }

         TaovDebugUtils.LOGGER.info(".pivot angle: {}, d0: {}, d1: {}", meet_xz.angle(v_xz_wc), loss_axis, loss_perp);
         if (loss_axis < axis_tol && loss_perp < prep_tol) {
            return multiToss(weapon);
         } else if (!this.awareness.isInLossCone(meet_xz.add(p_wc, new Vector3d()), safeDistance) && !(v_xz_wc.angle(rel_xz) > Math.PI / 2)) {
            return Status.RUNNING;
         } else {
            TaovDebugUtils.LOGGER.info("...losing target");
            return Status.FAILURE;
         }
      }
   }

   protected static BallisticPropertiesComponent fetchLinear(IAIWeapon weapon, WeaponGroup group) {
      if (group == WeaponGroup.BOUNCER) {
         RackedProjectileProperties racked = weapon.property(RackedProjectileProperties.class);
         if (racked != null) {
            return racked.ballistics();
         }
      }

      if (group == WeaponGroup.TORPEDO) {
         RackedTorpedoProjectileProperties racked = weapon.property(RackedTorpedoProjectileProperties.class);
         if (racked != null) {
            return racked.ballistics();
         }
      }

      return null;
   }

   protected Status performBouncer(Blackboard blackboard, IMultiTossableWeapon weapon) {
      IAirParamsContext params = this.awareness.params().orElse(null);
      RackedProjectileProperties property = weapon.property(RackedProjectileProperties.class);
      if (params != null && property != null) {
         TaovDebugUtils.LOGGER.info("bouncer");
         Vector3dc p_wc = this.awareness.currentPosition();
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc h_wc = this.awareness.currentFront();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         double h = this.awareness.currentHeight();
         double w = AIAirForceInducer.wm(v_wc, w_wc, s2w, params);
         double safeDistance = v_wc.length() / (w + 0.01);
         Vector3dc p_xz_wc = new Vector3d(p_wc).setComponent(1, 0.0);
         Vector3dc v_xz_wc = new Vector3d(v_wc).setComponent(1, 0.0);
         double vp = v_xz_wc.length();
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc p_tar = aimAt.position();
         Vector3dc v_tar_xz = new Vector3d(v_tar).setComponent(1, 0.0);
         Vector3dc p_toss = weapon.tossPosition();
         Vector3dc rel_xz = p_tar.sub(p_toss, new Vector3d()).setComponent(1, 0.0);
         Vector3dc v_wc_norm = MathUtils.safeNormalize(v_wc, h_wc);
         double t_hit = this.tossConfig.bouncerPredictHitTime();
         double t_hit_ratio = 1.0;
         double d_tol = this.tossConfig.axisTol();
         Vector3dc vb = weapon.tossVelocity();
         double vv = vb.y();
         double vh = Ballistics.lengthXZ(vb);
         double h_t = p_toss.y() - h;
         Vector3dc meet_xz = rel_xz.fma(t_hit, v_tar_xz, new Vector3d());
         Vector3dc meet_aim_xz = rel_xz.fma(t_hit * t_hit_ratio, v_tar_xz, new Vector3d());
         AdaptivePivotPlanner.flatPivot(
            this.flatConfig.finalHeight(), 1.0, new Vector2d(meet_aim_xz.x(), meet_aim_xz.z()), this.awareness, params, this.control
         );
         Function<Double, Double> distFunction = createBouncerFunction(vh, vv, -h_t, property.ballistics().drag(), property.ballistics().gravity());
         OneNumericResult t_intersect_result = Optimizers.bfsolve(distFunction.andThen(d -> d - meet_xz.length()), 0.0, t_hit, 0.001, 0.001, 0.1, 20, 20);
         String t_intersect_status = t_intersect_result.status();
         double t_intersect = t_intersect_result.value();
         Vector3dc meet_xz_real = rel_xz.fma(t_intersect, v_tar_xz, new Vector3d());
         double d_loss = meet_xz_real.distance(meet_xz);
         boolean valid = Objects.equals(t_intersect_status, "valid") && t_intersect > 0.0;
         if (!valid) {
            TaovDebugUtils.LOGGER.info(".invalid vb:{}, dh: {} ti: {} dist: {}, inf {}", vb, h_t, t_intersect, meet_xz.length(), distFunction.apply(100.0));
         } else {
            TaovDebugUtils.LOGGER.info(".valid ti: {}", t_intersect);
         }

         if (this.awareness.isInLossCone(meet_xz.add(p_wc, new Vector3d()), safeDistance)) {
            TaovDebugUtils.LOGGER.info("....losing target");
            return Status.FAILURE;
         } else {
            TaovDebugUtils.LOGGER.info(".heading, d_loss remain: {}", d_loss);
            return valid && Math.abs(d_loss) < d_tol ? multiToss(weapon) : Status.RUNNING;
         }
      } else {
         TaovDebugUtils.LOGGER
            .info("Cannot Get Weapon Property At Bouncer: expected: {}, got: {}, params: {}", RackedProjectileProperties.class, property, params);
         return Status.FAILURE;
      }
   }

   public static Status multiToss(IMultiTossableWeapon weapon) {
      if (weapon.cooldown() <= 0 && weapon.remain() > 0) {
         weapon.fire();
         return Status.RUNNING;
      } else if (weapon.remain() <= 0) {
         return Status.SUCCESS;
      } else {
         TaovDebugUtils.LOGGER.info("....should fire but can't fire");
         return Status.SUCCESS;
      }
   }

   protected Status performTorpedo(Blackboard blackboard, IMultiTossableWeapon weapon) {
      IAirParamsContext params = this.awareness.params().orElse(null);
      RackedTorpedoProjectileProperties property = weapon.property(RackedTorpedoProjectileProperties.class);
      if (params != null && property != null) {
         TaovDebugUtils.LOGGER.info("torpedo");
         Vector3dc p_wc = this.awareness.currentPosition();
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Vector3dc h_wc = this.awareness.currentFront();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         double h = this.awareness.currentHeight();
         double w = AIAirForceInducer.wm(v_wc, w_wc, s2w, params);
         double safeDistance = v_wc.length() / (w + 0.01);
         Vector3dc p_xz_wc = new Vector3d(p_wc).setComponent(1, 0.0);
         Vector3dc v_xz_wc = new Vector3d(v_wc).setComponent(1, 0.0);
         double vp = v_xz_wc.length();
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc v_tar = aimAt.velocity();
         Vector3dc p_tar = aimAt.position();
         Vector3dc v_tar_xz = new Vector3d(v_tar).setComponent(1, 0.0);
         Vector3dc p_toss = weapon.tossPosition();
         Vector3dc rel_xz = p_tar.sub(p_toss, new Vector3d()).setComponent(1, 0.0);
         Vector3dc v_wc_norm = MathUtils.safeNormalize(v_wc, h_wc);
         double t_hit = this.tossConfig.torpedoPredictHitTime();
         double t_hit_ratio = 1.0;
         double d_tol = this.tossConfig.axisTol();
         double vss = (double)(property.steadyStateVel() * 20.0F);
         double h_t = p_toss.y() - this.awareness.currentHeight();
         Vector3dc vb = weapon.tossVelocity();
         double vv = vb.y();
         double vh = Ballistics.lengthXZ(vb);
         Vector3dc meet_xz = rel_xz.fma(t_hit, v_tar_xz, new Vector3d());
         Vector3dc meet_aim_xz = rel_xz.fma(t_hit * t_hit_ratio, v_tar_xz, new Vector3d());
         AdaptivePivotPlanner.flatPivot(
            this.flatConfig.finalHeight(), 1.0, new Vector2d(meet_aim_xz.x(), meet_aim_xz.z()), this.awareness, params, this.control
         );
         Function<Double, Double> distFunction = createTorpedoFunction(vh, vv, vss, -h_t, property.ballistics().drag(), property.ballistics().gravity());
         OneNumericResult t_intersect_result = Optimizers.bfsolve(distFunction.andThen(d -> d - meet_xz.length()), 0.0, t_hit, 0.001, 0.001, 0.1, 20, 20);
         String t_intersect_status = t_intersect_result.status();
         double t_intersect = t_intersect_result.value();
         Vector3dc meet_xz_real = rel_xz.fma(t_intersect, v_tar_xz, new Vector3d());
         double d_loss = meet_xz_real.distance(meet_xz);
         boolean valid = Objects.equals(t_intersect_status, "valid") && t_intersect > 0.0;
         if (!valid) {
            TaovDebugUtils.LOGGER.info("invalid ti: {} dist: {}", t_intersect, meet_xz.length());
         } else {
            TaovDebugUtils.LOGGER.info("valid ti: {}", t_intersect);
         }

         if (this.awareness.isInLossCone(meet_xz.add(p_wc, new Vector3d()), safeDistance)) {
            TaovDebugUtils.LOGGER.info(".losing target");
            return Status.FAILURE;
         } else if (valid && Math.abs(d_loss) < d_tol) {
            return multiToss(weapon);
         } else {
            TaovDebugUtils.LOGGER.info("heading, d_loss remain: {}", d_loss);
            return Status.RUNNING;
         }
      } else {
         TaovDebugUtils.LOGGER
            .info("Cannot Get Weapon Property At Torpedo: expected: {}, got: {}, params: {}", RackedTorpedoProjectileProperties.class, property, params);
         return Status.FAILURE;
      }
   }

   public static Function<Double, Double> createTorpedoFunction(double vh, double vv, double vss, double dh, double c, double g) {
      return t -> Ballistics.torpedoDistFunction(t, vh, vv, vss, dh, c, g);
   }

   public static Function<Double, Double> createBouncerFunction(double vh, double vv, double dh, double c, double g) {
      return t -> Ballistics.bouncerDistFunction(t, vh, vv, dh, c, g);
   }
}
