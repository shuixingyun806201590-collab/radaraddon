package com.verr1.taov.experimental_ai.targeting.model;

import com.verr1.taov.foundation.ai.context.INonNullAITarget;

public record AirTargetAssessment(String key, String sourceId, INonNullAITarget target, AirTargetProfile profile, double score) {
   private static final AirTargetAssessment EMPTY = new AirTargetAssessment("", "", null, AirTargetProfile.empty(), Double.NEGATIVE_INFINITY);

   public AirTargetAssessment(String key, String sourceId, INonNullAITarget target, AirTargetProfile profile, double score) {
      key = key == null ? "" : key;
      sourceId = sourceId == null ? "" : sourceId;
      profile = profile == null ? AirTargetProfile.empty() : profile;
      this.key = key;
      this.sourceId = sourceId;
      this.target = target;
      this.profile = profile;
      this.score = score;
   }

   public static AirTargetAssessment empty() {
      return EMPTY;
   }

   public static AirTargetAssessment of(AirTargetCandidate candidate, double score) {
      return candidate == null ? EMPTY : new AirTargetAssessment(candidate.key(), candidate.sourceId(), candidate.target(), candidate.profile(), score);
   }

   public boolean hasTarget() {
      return this.target != null && !this.key.isBlank();
   }
}
