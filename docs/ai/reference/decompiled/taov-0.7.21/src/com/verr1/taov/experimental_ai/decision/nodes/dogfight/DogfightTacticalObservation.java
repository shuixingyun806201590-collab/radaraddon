package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import org.jetbrains.annotations.NotNull;

public record DogfightTacticalObservation(
   DogfightTacticalScale scale,
   DogfightTacticalThresholds thresholds,
   DogfightTacticalSnapshot snapshot,
   DogfightAttackWindowStats attackEnterWindow,
   DogfightAttackWindowStats attackHoldWindow,
   DogfightThreatWindowStats threatEnterWindow,
   DogfightThreatWindowStats threatHoldWindow,
   boolean hardDefenseThreat,
   boolean attackEnterGeometry,
   boolean attackHoldGeometry,
   boolean defenseEnterThreat,
   boolean defenseHoldThreat
) {
   @NotNull
   public static DogfightTacticalObservation capture(
      DogfightTacticalScale scale, DogfightTacticalThresholds thresholds, DogfightTacticalSnapshot snapshot, DogfightTransitionConfig config
   ) {
      DogfightAttackWindowStats attackEnterWindow = DogfightAttackWindowStats.capture(
         snapshot.attackSamples(),
         thresholds.attackFrontDotEnter(),
         thresholds.attackRangeDistance(),
         thresholds.attackPassedRearDot(),
         thresholds.attackRearBlockDot()
      );
      DogfightAttackWindowStats attackHoldWindow = DogfightAttackWindowStats.capture(
         snapshot.attackSamples(),
         thresholds.attackFrontDotExit(),
         thresholds.attackRangeDistance(),
         thresholds.attackPassedRearDot(),
         thresholds.attackRearBlockDot()
      );
      DogfightThreatWindowStats threatEnterWindow = DogfightThreatWindowStats.capture(
         snapshot.threatSamples(),
         thresholds.defenseRearDotEnter(),
         thresholds.defenseCloseDistance(),
         thresholds.defenseClosingEnter(),
         thresholds.defenseLowLosEnter(),
         thresholds.defenseNoseDotEnter()
      );
      DogfightThreatWindowStats threatHoldWindow = DogfightThreatWindowStats.capture(
         snapshot.threatSamples(),
         thresholds.defenseRearDotExit(),
         thresholds.defenseCloseDistance(),
         thresholds.defenseClosingExit(),
         thresholds.defenseLowLosExit(),
         thresholds.defenseNoseDotExit()
      );
      DogfightContactInstant threatNow = snapshot.threatNow();
      DogfightContactInstant attackNow = snapshot.attackNow();
      boolean hardDefenseThreat = threatNow != null
         && threatNow.rearDot() >= thresholds.defenseHardRearDot()
         && threatNow.distance() <= thresholds.defenseHardDistance();
      boolean attackRearBlockedNow = attackNow != null && attackNow.rearDot() >= thresholds.attackRearBlockDot();
      boolean attackEnterGeometry = snapshot.hasAttackTarget()
         && attackEnterWindow.sampleCount() > 0
         && attackEnterWindow.frontFrac() >= config.attackFrontEnterFrac()
         && attackEnterWindow.inRangeFrac() >= config.attackRangeEnterFrac()
         && attackEnterWindow.passedFrac() <= config.attackPassedMaxEnterFrac()
         && !attackRearBlockedNow;
      boolean attackHoldGeometry = snapshot.hasAttackTarget()
         && attackHoldWindow.sampleCount() > 0
         && attackHoldWindow.frontFrac() >= config.attackFrontExitFrac()
         && attackHoldWindow.inRangeFrac() >= config.attackRangeExitFrac()
         && attackHoldWindow.passedFrac() <= config.attackPassedMaxExitFrac()
         && !attackRearBlockedNow;
      boolean defenseEnterThreat = snapshot.hasThreatTarget()
         && threatEnterWindow.sampleCount() > 0
         && threatEnterWindow.rearFrac() >= config.defenseRearEnterFrac()
         && threatEnterWindow.rearCloseFrac() >= config.defenseCloseEnterFrac()
         && threatEnterWindow.rearLowLosFrac() >= config.defenseLowLosEnterFrac();
      boolean defenseHoldThreat = snapshot.hasThreatTarget()
         && threatHoldWindow.sampleCount() > 0
         && threatHoldWindow.rearFrac() >= config.defenseRearExitFrac()
         && threatHoldWindow.rearCloseFrac() >= config.defenseCloseExitFrac()
         && threatHoldWindow.rearLowLosFrac() >= config.defenseLowLosExitFrac();
      return new DogfightTacticalObservation(
         scale,
         thresholds,
         snapshot,
         attackEnterWindow,
         attackHoldWindow,
         threatEnterWindow,
         threatHoldWindow,
         hardDefenseThreat,
         attackEnterGeometry,
         attackHoldGeometry,
         defenseEnterThreat,
         defenseHoldThreat
      );
   }

   public boolean shouldEnterDefense() {
      return this.defenseEnterThreat;
   }

   public boolean shouldStayDefense() {
      return this.defenseHoldThreat;
   }

   public boolean shouldEnterAttack() {
      return this.snapshot.hasAttackTarget() && !this.shouldEnterDefense() && this.attackEnterGeometry;
   }

   public boolean shouldStayAttack() {
      return this.snapshot.hasAttackTarget() && !this.shouldStayDefense() && this.attackHoldGeometry;
   }

   public boolean shouldEnterReposition() {
      return this.snapshot.hasAttackTarget() && !this.shouldEnterDefense() && !this.attackEnterGeometry;
   }

   public boolean shouldStayReposition() {
      return this.snapshot.hasAttackTarget() && !this.shouldStayDefense() && !this.attackHoldGeometry;
   }
}
