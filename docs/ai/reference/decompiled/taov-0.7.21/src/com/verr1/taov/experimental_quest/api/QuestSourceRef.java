package com.verr1.taov.experimental_quest.api;

public record QuestSourceRef(String sourceType, String sourceId) {
   public QuestSourceRef(String sourceType, String sourceId) {
      if (sourceType == null || sourceType.isBlank()) {
         throw new IllegalArgumentException("sourceType must not be blank");
      } else if (sourceId != null && !sourceId.isBlank()) {
         this.sourceType = sourceType;
         this.sourceId = sourceId;
      } else {
         throw new IllegalArgumentException("sourceId must not be blank");
      }
   }

   public static QuestSourceRef of(String sourceType, String sourceId) {
      return new QuestSourceRef(sourceType, sourceId);
   }
}
