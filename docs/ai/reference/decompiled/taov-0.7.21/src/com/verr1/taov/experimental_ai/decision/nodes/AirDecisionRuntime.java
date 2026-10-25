package com.verr1.taov.experimental_ai.decision.nodes;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderViews;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightContactInstant;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightDecisionKeys;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightTacticalMonitor;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightTacticalObservation;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightTacticalScale;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightTacticalSnapshot;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightTacticalThresholds;
import com.verr1.taov.experimental_ai.decision.nodes.dogfight.DogfightTransitionConfig;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentAdvice;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentExtraContext;
import com.verr1.taov.experimental_ai.navigation.intent.defaults.BasicAirIntentExtraContext;
import com.verr1.taov.experimental_ai.navigation.runtime.AirNavigationFrame;
import com.verr1.taov.experimental_ai.navigation.runtime.AirNavigationRuntime;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetScoreModifier;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetThreatScoreModifier;
import com.verr1.taov.experimental_ai.targeting.runtime.AirTargetingRuntime;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import org.jetbrains.annotations.Nullable;

public final class AirDecisionRuntime {
   private AiAirBlockEntity entity;
   private AirSenseFrame sense;
   private AirPerception perception = AirPerception.empty();
   private AirTargetingRuntime targeting;
   private AirNavigationRuntime navigation;
   private final AirIntentExtraContext navigationExtraContext = new BasicAirIntentExtraContext();
   private String lockedAttackTargetKey = "";
   private String lockedThreatTargetKey = "";
   private AirTargetScoreModifier targetScoreModifier = AirTargetScoreModifier.IDENTITY;
   private AirTargetThreatScoreModifier threatScoreModifier = AirTargetThreatScoreModifier.IDENTITY;

   public void beginTick(AiAirBlockEntity entity, AirSenseFrame sense, AirPerception perception, AirTargetingRuntime targeting, AirNavigationRuntime navigation) {
      this.entity = entity;
      this.sense = sense;
      this.perception = perception == null ? AirPerception.empty() : perception;
      this.targeting = targeting;
      this.navigation = navigation;
      if (this.targeting != null) {
         this.targeting.setScoreModifier(this.targetScoreModifier);
         this.targeting.setThreatScoreModifier(this.threatScoreModifier);
      }

      this.navigationExtraContext.clear();
      if (!this.targetingFrame().hasTarget()) {
         this.lockedAttackTargetKey = "";
      }

      if (!this.targetingFrame().hasThreat()) {
         this.lockedThreatTargetKey = "";
      }
   }

   public AirSenseFrame sense() {
      return this.sense;
   }

   public AiAirBlockEntity entity() {
      return this.entity;
   }

   public AirPerception perception() {
      return this.perception;
   }

   public AirTargetingRuntime targeting() {
      return this.targeting;
   }

   public AirNavigationRuntime navigation() {
      return this.navigation;
   }

   public AirIntentExtraContext navigationExtraContext() {
      return this.navigationExtraContext;
   }

   public AirTargetFrame targetingFrame() {
      return this.targeting == null ? AirTargetFrame.empty() : this.targeting.frame();
   }

   public DogfightTacticalObservation dogfightObservation(Blackboard blackboard, DogfightTransitionConfig config) {
      DogfightTransitionConfig effectiveConfig = config == null ? new DogfightTransitionConfig() : config;
      AirTargetFrame frame = this.targetingFrame();
      DogfightContactInstant attackNow = frame.hasTarget() ? DogfightContactInstant.capture(this.sense, frame.selectedKey(), frame.selectedTarget()) : null;
      DogfightContactInstant threatNow = frame.hasThreat() ? DogfightContactInstant.capture(this.sense, frame.threatKey(), frame.threatTarget()) : null;
      DogfightTacticalMonitor monitor = blackboard == null
         ? new DogfightTacticalMonitor()
         : blackboard.computeIfAbsent(DogfightDecisionKeys.TACTICAL_MONITOR, DogfightTacticalMonitor::new);
      DogfightTacticalSnapshot snapshot = monitor.observe(attackNow, threatNow, effectiveConfig.windowTicks());
      IAirParamsContext params = this.entity == null ? null : this.entity.controlParams().orElse(null);
      DogfightTacticalScale scale = DogfightTacticalScale.capture(this.sense, params, effectiveConfig);
      DogfightTacticalThresholds thresholds = DogfightTacticalThresholds.from(scale, effectiveConfig);
      return DogfightTacticalObservation.capture(scale, thresholds, snapshot, effectiveConfig);
   }

   public AirNavigationFrame navigationFrame() {
      return this.navigation == null ? AirNavigationFrame.empty() : this.navigation.frame();
   }

   public String lockedAttackTargetKey() {
      return this.lockedAttackTargetKey;
   }

   public void clearLockedAttackTarget() {
      this.lockedAttackTargetKey = "";
   }

   public String lockedThreatTargetKey() {
      return this.lockedThreatTargetKey;
   }

   public void clearLockedThreatTarget() {
      this.lockedThreatTargetKey = "";
   }

   public AirTargetScoreModifier targetScoreModifier() {
      return this.targetScoreModifier;
   }

   public void setTargetScoreModifier(@Nullable AirTargetScoreModifier modifier) {
      AirTargetScoreModifier next = modifier == null ? AirTargetScoreModifier.IDENTITY : modifier;
      if (this.targetScoreModifier != next) {
         this.targetScoreModifier = next;
         if (this.targeting != null) {
            this.targeting.setScoreModifier(next);
         }
      }
   }

   public void clearTargetScoreModifier() {
      this.setTargetScoreModifier(AirTargetScoreModifier.IDENTITY);
   }

   public AirTargetThreatScoreModifier threatScoreModifier() {
      return this.threatScoreModifier;
   }

   public void setThreatScoreModifier(@Nullable AirTargetThreatScoreModifier modifier) {
      AirTargetThreatScoreModifier next = modifier == null ? AirTargetThreatScoreModifier.IDENTITY : modifier;
      if (this.threatScoreModifier != next) {
         this.threatScoreModifier = next;
         if (this.targeting != null) {
            this.targeting.setThreatScoreModifier(next);
         }
      }
   }

   public void clearThreatScoreModifier() {
      this.setThreatScoreModifier(AirTargetThreatScoreModifier.IDENTITY);
   }

   public void clearTargetingScoreModifiers() {
      this.clearTargetScoreModifier();
      this.clearThreatScoreModifier();
   }

   public String resolveAttackTargetKey() {
      AirTargetFrame targetFrame = this.targetingFrame();
      if (!targetFrame.hasTarget() || targetFrame.selectedKey().isBlank()) {
         this.lockedAttackTargetKey = "";
         this.observeLockedTarget("target_missing");
         return "";
      } else if (this.lockedAttackTargetKey.isBlank()) {
         this.lockedAttackTargetKey = targetFrame.selectedKey();
         this.observeLockedTarget("lock_new_target");
         return this.lockedAttackTargetKey;
      } else {
         if (this.navigationFrame().feedback().advice() == AirIntentAdvice.TARGET_LOST) {
            this.lockedAttackTargetKey = targetFrame.selectedKey();
            this.observeLockedTarget("relock_target_lost");
         }

         this.observeLockedTarget("keep_lock");
         return this.lockedAttackTargetKey;
      }
   }

   public String resolveThreatTargetKey() {
      AirTargetFrame targetFrame = this.targetingFrame();
      if (!targetFrame.hasThreat() || targetFrame.threatKey().isBlank()) {
         this.lockedThreatTargetKey = "";
         this.observeLockedThreat("threat_missing");
         return "";
      } else if (this.lockedThreatTargetKey.isBlank()) {
         this.lockedThreatTargetKey = targetFrame.threatKey();
         this.observeLockedThreat("lock_new_threat");
         return this.lockedThreatTargetKey;
      } else {
         if (this.navigationFrame().feedback().advice() == AirIntentAdvice.TARGET_LOST) {
            this.lockedThreatTargetKey = targetFrame.threatKey();
            this.observeLockedThreat("relock_target_lost");
         }

         this.observeLockedThreat("keep_lock");
         return this.lockedThreatTargetKey;
      }
   }

   private void observeLockedTarget(String reason) {
      if (this.entity != null) {
         AIDebugRenderViews.targetLock(
            this.entity.debugRender(), "lockedAttackTarget", this.sense == null ? null : this.sense.position(), this.targetingFrame().selectedTarget()
         );
         this.entity
            .debugTrace()
            .scope("decision")
            .observe(
               2,
               "lockedAttackTarget",
               this.lockedAttackTargetKey,
               "selected=" + this.targetingFrame().selectedKey(),
               "navAdvice=" + this.navigationFrame().feedback().advice(),
               "reason=" + reason
            );
      }
   }

   private void observeLockedThreat(String reason) {
      if (this.entity != null) {
         AIDebugRenderViews.targetLock(
            this.entity.debugRender(), "lockedThreatTarget", this.sense == null ? null : this.sense.position(), this.targetingFrame().threatTarget()
         );
         this.entity
            .debugTrace()
            .scope("decision")
            .observe(
               2,
               "lockedThreatTarget",
               this.lockedThreatTargetKey,
               "selected=" + this.targetingFrame().threatKey(),
               "navAdvice=" + this.navigationFrame().feedback().advice(),
               "reason=" + reason
            );
      }
   }
}
