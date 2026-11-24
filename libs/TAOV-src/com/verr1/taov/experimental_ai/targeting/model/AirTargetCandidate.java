package com.verr1.taov.experimental_ai.targeting.model;

import com.verr1.taov.foundation.ai.context.INonNullAITarget;

public record AirTargetCandidate(String key, String sourceId, INonNullAITarget target, AirTargetProfile profile, double priorityBias) {
   public AirTargetCandidate(String key, String sourceId, INonNullAITarget target, AirTargetProfile profile, double priorityBias) {
      if (key == null || key.isBlank()) {
         throw new IllegalArgumentException("key must not be blank");
      } else if (sourceId == null || sourceId.isBlank()) {
         throw new IllegalArgumentException("sourceId must not be blank");
      } else if (target == null) {
         throw new IllegalArgumentException("target must not be null");
      } else {
         profile = profile == null ? AirTargetProfile.empty() : profile;
         this.key = key;
         this.sourceId = sourceId;
         this.target = target;
         this.profile = profile;
         this.priorityBias = priorityBias;
      }
   }
}
