package com.verr1.taov.unstable.valkyrienskies.context;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.ai.api.IAirController;
import com.verr1.taov.unstable.ai.game.cruiser.CruiseActions;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CruiseController implements IAirController {
   double velocity = 30.0;
   double radius = 20.0;
   CruiseActions action = CruiseActions.VIEW;
   final Vector3d actualVelocity = new Vector3d();
   final Quaterniond actualQuaternion = new Quaterniond();
   final Vector3d targetDirection = new Vector3d();
   private static final double ts = 0.016667;
   double twistOmega = 20.0;
   double yawOmega = 0.5;
   double currentTurnRate = 0.0;
   double p_drive = 1.0;
   double i_drive = 0.5;
   double maxI = 50.0;
   double maxP = 10.0;
   double accumulatedDrive = 0.0;
   double turnResistance = 4.0;
   final Quaterniond pose = new Quaterniond();
   private final Quaterniond lerpQuaternion = new Quaterniond();
   double pCom = 1.0;
   double pYaw = 3.0;
   double pPitch = 8.0;
   double pAgRoll = 15.0;
   double pLvRoll = 3.0;
   double aTol = 20.0;

   public Vector3d rotAxis() {
      return this.pose.transform(new Vector3d(1.0, 0.0, 0.0));
   }

   public Vector3d yawAxis() {
      return this.pose.transform(new Vector3d(0.0, 1.0, 0.0));
   }

   public Vector3d twistAxis() {
      return this.pose.transform(new Vector3d(0.0, 0.0, 1.0));
   }

   public Vector3dc currentDirection() {
      return this.targetDirection;
   }

   public void next(double rotate, double twist) {
      Quaterniond next = new Quaterniond(this.pose);
      next.rotateZ(twist).rotateX(rotate);
      this.overrideNext(next);
   }

   public double pDrive() {
      return this.p_drive;
   }

   public double iDrive() {
      return this.i_drive;
   }

   public void setPDrive(double p_drive) {
      this.p_drive = p_drive;
   }

   public void setIDrive(double i_drive) {
      this.i_drive = i_drive;
   }

   public double turnResistance() {
      return this.turnResistance;
   }

   public void setTurnResistance(double turnResistance) {
      this.turnResistance = turnResistance;
   }

   public Vector3d targetDirection() {
      return this.targetDirection;
   }

   public double twistOmega() {
      return this.twistOmega;
   }

   public void setTwistOmega(double twistOmega) {
      this.twistOmega = twistOmega;
   }

   public double yawOmega() {
      return this.yawOmega;
   }

   public void setYawOmega(double yawOmega) {
      this.yawOmega = yawOmega;
   }

   public void next() {
      switch (this.action) {
         case AWAY:
            this.nextAway();
            break;
         case TOWARDS:
            this.nextTowards();
            break;
         case VIEW:
            this.nextView();
      }
   }

   public CruiseActions action() {
      return this.action;
   }

   public void setAction(CruiseActions action) {
      this.action = action;
   }

   public void nextTowards() {
      Quaterniondc q = this.calcPose();
      Vector3dc op = q.conjugate(new Quaterniond()).transform(this.targetDirection, new Vector3d());
      double phi = Math.atan2(op.x(), op.y());
      double theta = op.angle(new Vector3d(0.0, 0.0, 1.0));
      double radius = this.radius();
      double velocity = this.velocity();
      double twistAn = this.twistOmega() * 0.01667;
      double rotateAn = velocity / radius * 0.01667;
      boolean shouldRot = op.y() > 0.0;
      boolean shouldTwist = Math.abs(theta) > 0.1;
      double finalPhi = shouldTwist ? MathUtils.clamp(-phi, twistAn) : 0.0;
      double finalTheta = shouldRot ? MathUtils.clamp(-theta, rotateAn) : 0.0;
      this.next(finalTheta, finalPhi);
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

   public double pCom() {
      return this.pCom;
   }

   public void setPCom(double p) {
      this.pCom = p;
   }

   public void nextView() {
      Quaterniond q_tar = new Quaterniond().lookAlong(this.targetDirection, new Vector3d(0.0, 1.0, 0.0)).conjugate();
      this.lerpQuaternion.set(MathUtils.nonNan(this.lerpQuaternion.slerp(q_tar, 0.08).normalize()));
      Vector3dc nextView_wc = this.lerpQuaternion.transform(new Vector3d(0.0, 0.0, -1.0));
      Vector3dc nextView_sc = new Quaterniond(this.actualQuaternion).conjugate().transform(nextView_wc, new Vector3d()).normalize();
      double p = this.pCom;
      double yaw = this.pYaw * p * nextView_sc.x();
      double pitch = -this.pPitch * p * nextView_sc.y();
      double ag_roll = -this.pAgRoll * p * nextView_sc.x();
      double lv_roll = -this.pLvRoll * p * this.actualQuaternion.transform(new Vector3d(1.0, 0.0, 0.0)).y();
      double angle = nextView_sc.angle(new Vector3d(0.0, 0.0, 1.0));
      double rate = MathUtils.clamp(MathUtils.reverseLerp(0.0, Math.toRadians(this.aTol), angle), 0.0, 1.0);
      double roll = MathUtils.lerp(rate, lv_roll, ag_roll);
      double clampedTwist = MathUtils.clamp(roll, this.twistOmega * this.speedGain());
      double clampedYaw = MathUtils.clamp(yaw, this.yawOmega * this.speedGain());
      double clampedPitch = MathUtils.clamp(pitch, this.velocity / this.radius * this.speedGain());
      this.currentTurnRate = Math.sqrt(clampedPitch * clampedPitch + clampedYaw * clampedYaw + clampedTwist * clampedTwist + 1.0E-8);
      Quaterniond next = new Quaterniond(this.pose)
         .rotateZ(clampedTwist * 0.016667)
         .rotateX(clampedPitch * 0.016667)
         .rotateY(clampedYaw * 0.016667)
         .normalize();
      this.overrideNext(next);
   }

   public void nextDrive() {
      double err = this.velocity - this.actualVelocity.length();
      this.accumulatedDrive = MathUtils.clamp(this.accumulatedDrive + 0.016667 * err, -this.maxI, this.maxI);
   }

   public double currentZDrive() {
      double err = MathUtils.clamp(this.velocity - this.actualVelocity.length(), -this.maxP, this.maxP);
      return this.p_drive * err + this.i_drive * this.accumulatedDrive;
   }

   public double currentTurnRate() {
      return this.currentTurnRate;
   }

   public double speedGain() {
      double oneOrdinal = this.actualVelocity.length() / this.velocity;
      return oneOrdinal * oneOrdinal;
   }

   public double inducedResistance() {
      return this.turnResistance * this.currentTurnRate() * this.speedGain();
   }

   public void overridePhysics(Vector3dc actualVelocity, Quaterniondc actualQuaternion) {
      this.actualVelocity.set(actualVelocity);
      this.actualQuaternion.set(actualQuaternion);
   }

   public void nextAway() {
      Quaterniondc q = new Quaterniond(this.actualQuaternion);
      Vector3dc op = q.conjugate(new Quaterniond()).transform(this.targetDirection, new Vector3d());
      double phi = Math.atan2(op.x(), op.y());
      double theta = op.angle(new Vector3d(0.0, 0.0, 1.0));
      double radius = this.radius();
      double velocity = this.velocity();
      double twistAn = this.twistOmega() * 0.01667;
      double rotateAn = velocity / radius * 0.01667;
      boolean shouldRot = op.y() > 0.0;
      boolean shouldTwist = Math.abs(theta) > 0.1;
      double finalPhi = shouldTwist ? MathUtils.clamp(-phi, twistAn) : 0.0;
      double finalTheta = shouldRot ? MathUtils.clamp(-theta, rotateAn) : 0.0;
      this.next(finalTheta, finalPhi);
   }

   @Override
   public void overrideTarget(Vector3dc targetDirection) {
      this.targetDirection.set(targetDirection);
   }

   public void setRadius(double radius) {
      this.radius = radius;
   }

   public double radius() {
      return this.radius;
   }

   public void overrideNext(Quaterniondc nextPose) {
      this.pose.set(MathUtils.nonNan(nextPose));
   }

   @Override
   public void setVelocity(double velocity) {
      this.velocity = velocity;
   }

   public double velocity() {
      return this.velocity;
   }

   public Quaterniond calcPose() {
      return new Quaterniond(this.pose);
   }
}
