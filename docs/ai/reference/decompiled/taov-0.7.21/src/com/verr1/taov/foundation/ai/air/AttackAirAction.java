package com.verr1.taov.foundation.ai.air;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.air.pivots.AdaptivePivotPlanner;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.AirController;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.IAirSpaceConfig;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.Optimizers;
import com.verr1.taov.foundation.ai.numeric.results.FsolveResult;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dcAndDoubleResult;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.LazyTimedRandom;
import com.verr1.taov.util.RecordReflectionUtils;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class AttackAirAction extends Action {
   private final IAirControlContext control;
   private final IAirAwareness awareness;
   private final IAirSpaceConfig config;
   private final LazyTimedRandom randomPv = new LazyTimedRandom(2000L);
   private final LazyTimedRandom randomAn = new LazyTimedRandom(4000L);
   private final LazyTimedRandom randomSi = new LazyTimedRandom(12000L);
   private double evadeAngle = 0.0;
   private final AtomicBoolean latch = new AtomicBoolean(true);
   private final AtomicBoolean solState = new AtomicBoolean(false);
   private final Vector3d smoothedAim = new Vector3d();

   public AttackAirAction(@NotNull IAirControlContext controlContext, @NotNull IAirAwareness awarenessContext, @NotNull IAirSpaceConfig configContext) {
      this.control = controlContext;
      this.awareness = awarenessContext;
      this.config = configContext;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      IAIWeapon aa = this.awareness.getWeapon(WeaponGroup.AUTOCANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN);
      aa = (IAIWeapon)(aa == null ? this.awareness.getWeapon(WeaponGroup.CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) : aa);
      aa = (IAIWeapon)(aa == null
         ? this.awareness.getWeapon(WeaponGroup.DUAL_CANNON, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN)
         : aa);
      IAirParamsContext params = this.awareness.params().orElse(null);
      if (params != null && aa != null) {
         INonNullAITarget target = this.awareness.targeter().attackTarget();
         Vector3dc v_wc = this.awareness.currentVelocity();
         Vector3dc w_wc = this.awareness.currentAngularVelocity();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         double stablePivot = AIAirForceInducer.wm(v_wc, w_wc, s2w, params) * 0.5;
         double safeDistance = v_wc.length() / (stablePivot + 0.01);
         boolean shouldEvade = this.awareness.isInLossCone(target, safeDistance);
         return shouldEvade ? this.performAway(blackboard, params) : this.performTo(blackboard, params, aa);
      } else {
         return Status.FAILURE;
      }
   }

   public void adjustVelocity(INonNullAITarget target, IAirControlContext control) {
   }

   public Status performAway(Blackboard blackboard, IAirParamsContext params) {
      Vector3dc p_wc = this.awareness.currentPosition();
      Vector3dc v_wc = this.awareness.currentVelocity();
      Vector3dc w_wc = this.awareness.currentAngularVelocity();
      Quaterniondc s2w = this.awareness.currentQuaternion();
      TaovDebugUtils.LOGGER.info("evading");
      double stablePivot = AIAirForceInducer.wm(v_wc, w_wc, s2w, params) * 0.5;
      INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
      Vector3dc v_tar = aimAt.velocity();
      Vector3dc p_tar = aimAt.position();
      double safeDistance = Math.max(v_tar.length(), v_wc.length()) * 1.5 / (stablePivot + 0.01);
      double randAn = this.randomAn.next();
      double randSi = this.randomSi.next();
      double evadeOmega = MathUtils.lerp(randAn, this.config.evadeOmegaMin(), this.config.evadeOmegaMax())
         * (double)(randSi > this.config.evadeChangeChance() ? 1 : -1);
      this.evadeAngle = MathUtils.radianReset(this.evadeAngle + evadeOmega * 0.05);
      Vector3dc back = MathUtils.safeNormalize(v_tar.negate(new Vector3d()), new Vector3d(0.0, 1.0, 0.0));
      Vector3dc tang = MathUtils.safeNormalize(back.cross(new Vector3d(0.0, 1.0, 0.0), new Vector3d()), new Vector3d(1.0, 0.0, 0.0));
      Vector3dc et_0 = p_tar.fma(safeDistance * 3.0, back, new Vector3d());
      Vector3dc et_1 = tang.mul(4.0 * safeDistance, new Vector3d()).rotateAxis(this.evadeAngle, back.x(), back.y(), back.z(), new Vector3d());
      Vector3dc aim = et_1.add(et_0, new Vector3d());
      Vector3dc rel_wc = aim.sub(p_wc, new Vector3d());
      Vector3dc head_wc = this.awareness.currentFront();
      double h = p_wc.y() - this.awareness.currentHeight();
      double incident0 = head_wc.angle(new Vector3d(head_wc).setComponent(1, 0.0));
      double incident1 = head_wc.y() > 0.0 ? 0.0 : incident0;
      double incident = MathUtils.clamp(incident1, Math.PI / 2);
      double sh0 = this.config.escapeSafeHeight();
      double sh1 = sh0 * (1.0 - Math.cos(incident));
      double hr0 = MathUtils.clamp(MathUtils.safeDiv(sh0 - h, sh0 - sh1), 0.001, 1.0);
      double hr = h > sh0 ? 0.0 : Math.pow(hr0, 1.0);
      double vr = MathUtils.clamp(v_wc.length() / params.idealSpeed(), 1.0);
      this.latchWith(vr, this.config.escapeAggressiveStart(), this.config.escapePassiveStart());
      double rw = this.latch.get()
         ? MathUtils.lerp(this.randomPv.next(), this.config.escapeMinAggressivePivot(), this.config.escapeMaxAggressivePivot())
         : this.config.escapePassivePivot();
      rw = hr > 0.5 ? 1.0 : rw;
      AdaptivePivotPlanner.dynamicPivot(rel_wc, rw, hr, this.awareness, params, this.control);
      return Status.SUCCESS;
   }

   public static BallisticPropertiesComponent fetchAA(IAIWeapon aa) {
      return RecordReflectionUtils.findBallistics(aa.property()).orElse(null);
   }

   public Status performTo(Blackboard blackboard, IAirParamsContext params, IAIWeapon aa) {
      BallisticPropertiesComponent property = fetchAA(aa);
      if (property == null) {
         TaovMod.LOGGER.warn("Cannot Get Weapon Property: expected: {}, got: {}", BallisticPropertiesComponent.class, aa.property().getClass());
         return Status.FAILURE;
      } else {
         TaovDebugUtils.LOGGER.info("aiming");
         INonNullAITarget aimAt = this.awareness.targeter().attackTarget();
         Vector3dc pt_wc = aimAt.position();
         Vector3dc vt_wc = aimAt.velocity();
         Vector3dc head_wc = this.awareness.currentFront();
         Vector3dc ps_wc = this.awareness.currentPosition();
         Vector3dc vs_wc = this.awareness.currentVelocity();
         Vector3dc ws_wc = this.awareness.currentAngularVelocity();
         Quaterniondc s2w = this.awareness.currentQuaternion();
         Quaterniondc w2s = s2w.conjugate(new Quaterniond());
         double h = ps_wc.y() - this.awareness.currentHeight();
         double incident0 = head_wc.angle(new Vector3d(head_wc).setComponent(1, 0.0));
         double incident1 = head_wc.y() > 0.0 ? 0.0 : incident0;
         double incident = MathUtils.clamp(incident1, Math.PI / 2);
         double sh0 = this.config.attackSafeHeight();
         double sh1 = sh0 * (1.0 - Math.cos(incident));
         double hr0 = MathUtils.clamp(MathUtils.safeDiv(sh0 - h, sh0 - sh1), 0.001, 1.0);
         double hr = h > sh0 ? 0.0 : Math.pow(hr0, 1.0);
         double vr = MathUtils.clamp(vs_wc.length() / params.idealSpeed(), 1.0);
         this.latchWith(vr, this.config.attackAggressiveStart(), this.config.attackPassiveStart());
         double t_extrapolate = this.config.aimExtrapolate();
         Vector3dc rel_wc = pt_wc.sub(ps_wc, new Vector3d());
         Vector3dc pt_extrapolate = new Vector3d(pt_wc).fma(t_extrapolate, vt_wc);
         Vector3dc aim_wc = standardAimPredictLM(
            aa.muzzleVelocity(), pt_extrapolate, ps_wc, vt_wc, vs_wc, ws_wc, rel_wc, s2w, aa.offsetInShip(), property.drag(), property.gravity()
         );
         Vector3dcAndDoubleResult aimLoss = standardAimLossLM(
            aa.muzzleVelocity(), pt_wc, ps_wc, vt_wc, vs_wc, ws_wc, head_wc, s2w, aa.offsetInShip(), property.drag(), property.gravity()
         );
         if (aimLoss.status().equals("valid") && Ballistics.lengthXZ(aimLoss.vector()) < 35.0 && Math.abs(aimLoss.vector().y()) < 10.0) {
            aa.fire();
         }

         double rw = this.latch.get() ? this.config.attackAggressivePivot() : this.config.attackPassivePivot();
         AdaptivePivotPlanner.dynamicPivot(aim_wc, rw, hr, this.awareness, params, this.control);
         return Status.SUCCESS;
      }
   }

   private void latchWith(double vr, double hi, double lo) {
      if (vr > hi && !this.latch.get()) {
         this.latch.set(true);
      }

      if (vr < lo && this.latch.get()) {
         this.latch.set(false);
      }
   }

   public static Vector3d computeView(Vector3dc head_wc, Vector3dc rel_wc, double delta) {
      Vector3dc axis = rel_wc.cross(head_wc, new Vector3d());
      Vector3dc axisNorm = MathUtils.safeNormalize(axis, new Vector3d(0.0, 1.0, 0.0));
      double angle = rel_wc.angle(head_wc);
      double deltaAngle = Math.min(delta, angle);
      Vector3dc view0 = head_wc.rotateAxis(-deltaAngle, axisNorm.x(), axisNorm.y(), axisNorm.z(), new Vector3d());
      return MathUtils.safeNormalize(view0, new Vector3d(0.0, 0.0, 1.0));
   }

   public static double dynamicPivotRate(
      Vector3dc rel_wc, Vector3dc head_wc, Vector3dc v_wc, Vector3dc w_wc, Quaterniondc s2w, IAirParamsContext params, double rw
   ) {
      Quaterniondc w2s = s2w.conjugate(new Quaterniond());
      double angle = rel_wc.angle(head_wc);
      double wm = AIAirForceInducer.wm(v_wc, w_wc, s2w, params);
      Function<Double, Double> angleToW = a -> {
         Vector3dc nextView_sc = w2s.transform(computeView(head_wc, rel_wc, a));
         Vector3dc ryp = AirController.computeRYP(nextView_sc, s2w, params).setComponent(0, 0.0);
         return ryp.length() - wm * rw;
      };
      if (angleToW.apply(angle) < 0.0) {
         return angle;
      } else {
         FsolveResult res = Optimizers.fsolve(angleToW, 0.01, 0.01, 0.001, 20);
         return res.loss() < 0.01 && res.value() > 0.0 ? res.value() : 0.0;
      }
   }

   public static Vector3dcAndDoubleResult standardAimLoss(
      double vb,
      Vector3dc pt_wc,
      Vector3dc ps_wc,
      Vector3dc vt_wc,
      Vector3dc vs_wc,
      Vector3dc ws_wc,
      Vector3dc shoot_wc,
      Quaterniondc s2w,
      Vector3dc off_sc,
      double c,
      double g
   ) {
      Vector3dc off_wc = s2w.transform(off_sc, new Vector3d());
      Vector3dc p_b = ps_wc.add(off_wc, new Vector3d());
      Vector3dc v_extra = vs_wc.add(ws_wc.cross(off_wc, new Vector3d()), new Vector3d());
      Vector3dc v_b = new Vector3d(v_extra).fma(vb, shoot_wc);
      double alpha = 2.0E-5;
      double dist = pt_wc.distance(p_b);
      return Ballistics.ballisticLoss(t -> Ballistics.standardBallisticArray(t, c, g, v_b), p_b, pt_wc, vt_wc, 120, dist / vb, 0.1, alpha, 0.95, 1.0E-6);
   }

   public static Vector3dc standardAimPredict(
      double vb,
      Vector3dc pt_wc,
      Vector3dc ps_wc,
      Vector3dc vt_wc,
      Vector3dc vs_wc,
      Vector3dc ws_wc,
      Vector3dc initial_guess,
      Quaterniondc s2w,
      Vector3dc off_sc,
      double c,
      double g
   ) {
      Vector3dc off_wc = s2w.transform(off_sc, new Vector3d());
      Vector3dc p_b = ps_wc.add(off_wc, new Vector3d());
      Vector3dc v_extra = vs_wc.add(ws_wc.cross(off_wc, new Vector3d()), new Vector3d());
      double alpha = 0.002;
      double adaptive_alpha_yaw = alpha / Ballistics.lengthXZ(pt_wc);
      double adaptive_alpha_pitch = alpha / pt_wc.length();
      Vector3dcAndDoubleResult offset_n_t = Ballistics.standardAimPredict(
         v_extra, initial_guess, p_b, pt_wc, vt_wc, vb, c, g, 20, 0.1, 60, 0.01, adaptive_alpha_yaw, adaptive_alpha_pitch, 0.95, 1.0E-6
      );
      return (Vector3dc)(!offset_n_t.status().equals("valid") ? pt_wc.sub(ps_wc, new Vector3d()) : offset_n_t.vector());
   }

   public static Vector3dcAndDoubleResult standardAimLossLM(
      double vb,
      Vector3dc pt_wc,
      Vector3dc ps_wc,
      Vector3dc vt_wc,
      Vector3dc vs_wc,
      Vector3dc ws_wc,
      Vector3dc shoot_wc,
      Quaterniondc s2w,
      Vector3dc off_sc,
      double c,
      double g
   ) {
      Vector3dc off_wc = s2w.transform(off_sc, new Vector3d());
      Vector3dc p_b = ps_wc.add(off_wc, new Vector3d());
      Vector3dc v_extra = vs_wc.add(ws_wc.cross(off_wc, new Vector3d()), new Vector3d());
      Vector3dc v_b = new Vector3d(v_extra).fma(vb, shoot_wc);
      double dist = pt_wc.distance(p_b);
      return Ballistics.ballisticLossLM(t -> Ballistics.standardBallisticArray(t, c, g, v_b), p_b, pt_wc, vt_wc, 20, dist / vb, 0.1, 0.01, 1.0E-6);
   }

   public static Vector3dc standardAimPredictLM(
      double vb,
      Vector3dc pt_wc,
      Vector3dc ps_wc,
      Vector3dc vt_wc,
      Vector3dc vs_wc,
      Vector3dc ws_wc,
      Vector3dc initial_guess,
      Quaterniondc s2w,
      Vector3dc off_sc,
      double c,
      double g
   ) {
      Vector3dc off_wc = s2w.transform(off_sc, new Vector3d());
      Vector3dc p_b = ps_wc.add(off_wc, new Vector3d());
      Vector3dc v_extra = vs_wc.add(ws_wc.cross(off_wc, new Vector3d()), new Vector3d());
      Vector3dcAndDoubleResult offset_n_t = Ballistics.standardAimPredictLM(v_extra, initial_guess, p_b, pt_wc, vt_wc, vb, c, g, 20, 0.1, 0.1, 1.0E-6);
      return (Vector3dc)(!offset_n_t.status().equals("valid") ? pt_wc.sub(ps_wc, new Vector3d()) : offset_n_t.vector());
   }
}
