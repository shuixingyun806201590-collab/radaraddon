package com.verr1.taov.unstable.valkyrienskies.context;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.ai.api.IAirController;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CruiseMonitor implements IAirController {
   final Vector3d targetDirection = new Vector3d();
   final Quaterniond pose = new Quaterniond();
   double velocity = 50.0;
   double ts = 0.01667;
   double p = 1.0;
   double pYaw = 3.0;
   double pPitch = -8.0;
   double pAgRoll = -25.0;
   double pLvRoll = -25.0;
   double aTol = 10.0;
   double lerpRate = 5.0;
   double yawControl = 0.0;
   double pitchControl = 0.0;
   double rollControl = 0.0;
   private final Quaterniond lerpQuaternion = new Quaterniond();

   public double lerpRate() {
      return this.lerpRate;
   }

   public void setLerpRate(double lerpRate) {
      this.lerpRate = lerpRate;
   }

   public double aTol() {
      return this.aTol;
   }

   public void setATol(double aTol) {
      this.aTol = aTol;
   }

   public double pLvRoll() {
      return this.pLvRoll;
   }

   public Vector3dc targetDirection() {
      return this.targetDirection;
   }

   public void setPLvRoll(double pLvRoll) {
      this.pLvRoll = pLvRoll;
   }

   public double pAgRoll() {
      return this.pAgRoll;
   }

   public void setPAgRoll(double pAgRoll) {
      this.pAgRoll = pAgRoll;
   }

   public double pPitch() {
      return this.pPitch;
   }

   public void setPPitch(double pPitch) {
      this.pPitch = pPitch;
   }

   public double pYaw() {
      return this.pYaw;
   }

   public void setPYaw(double pYaw) {
      this.pYaw = pYaw;
   }

   public double p() {
      return this.p;
   }

   public void setP(double p) {
      this.p = p;
   }

   public double rollControl() {
      return this.rollControl;
   }

   public double pitchControl() {
      return this.pitchControl;
   }

   public double yawControl() {
      return this.yawControl;
   }

   @Override
   public void overrideTarget(Vector3dc target) {
      this.targetDirection.set(target);
   }

   @Override
   public void setVelocity(double v) {
      this.velocity = v;
   }

   public void overridePose(Quaterniondc q) {
      this.pose.set(q);
   }

   public void nextView() {
      Quaterniond q_tar = new Quaterniond().lookAlong(this.targetDirection, new Vector3d(0.0, 1.0, 0.0)).conjugate();
      this.lerpQuaternion.slerp(q_tar, 1.0 - Math.exp(-Math.abs(this.lerpRate) * this.ts)).normalize();
      Vector3dc nextView_wc = this.lerpQuaternion.transform(new Vector3d(0.0, 0.0, -1.0));
      Vector3dc nextView_sc = new Quaterniond(this.pose).conjugate().transform(nextView_wc, new Vector3d()).normalize();
      this.yawControl = this.pYaw * this.p * nextView_sc.x();
      this.pitchControl = this.pPitch * this.p * nextView_sc.y();
      double ag_roll = this.pAgRoll * this.p * nextView_sc.x();
      double lv_roll = this.pLvRoll * this.p * this.pose.transform(new Vector3d(1.0, 0.0, 0.0)).y();
      double angle = nextView_sc.angle(new Vector3d(0.0, 0.0, 1.0));
      double rate = MathUtils.clamp(MathUtils.reverseLerp(0.0, Math.toRadians(this.aTol), angle), 0.0, 1.0);
      this.rollControl = MathUtils.lerp(rate, lv_roll, ag_roll);
   }
}
