package com.verr1.taov.experimental_ai.targeting.model;

import com.verr1.taov.foundation.ai.context.INonNullAITarget;

public record AirTargetFrame(
   AirTargetAssessment attack, AirTargetAssessment threat, boolean needsRefresh, int candidateCount, long lastRefreshTick, String status
) {
   private static final AirTargetFrame EMPTY = new AirTargetFrame(AirTargetAssessment.empty(), AirTargetAssessment.empty(), true, 0, Long.MIN_VALUE, "idle");

   public AirTargetFrame(AirTargetAssessment attack, AirTargetAssessment threat, boolean needsRefresh, int candidateCount, long lastRefreshTick, String status) {
      attack = attack == null ? AirTargetAssessment.empty() : attack;
      threat = threat == null ? AirTargetAssessment.empty() : threat;
      status = status == null ? "idle" : status;
      this.attack = attack;
      this.threat = threat;
      this.needsRefresh = needsRefresh;
      this.candidateCount = candidateCount;
      this.lastRefreshTick = lastRefreshTick;
      this.status = status;
   }

   public static AirTargetFrame empty() {
      return EMPTY;
   }

   public String selectedKey() {
      return this.attack.key();
   }

   public String selectedSourceId() {
      return this.attack.sourceId();
   }

   public INonNullAITarget selectedTarget() {
      return this.attack.target();
   }

   public AirTargetProfile selectedProfile() {
      return this.attack.profile();
   }

   public double selectedScore() {
      return this.attack.score();
   }

   public boolean hasTarget() {
      return this.attack.hasTarget();
   }

   public String threatKey() {
      return this.threat.key();
   }

   public String threatSourceId() {
      return this.threat.sourceId();
   }

   public INonNullAITarget threatTarget() {
      return this.threat.target();
   }

   public AirTargetProfile threatProfile() {
      return this.threat.profile();
   }

   public double threatScore() {
      return this.threat.score();
   }

   public boolean hasThreat() {
      return this.threat.hasTarget();
   }
}
