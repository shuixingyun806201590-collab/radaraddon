package com.verr1.taov.experimental_quest.api;

public record QuestOwnerRef(String ownerKey) {
   private static final QuestOwnerRef UNASSIGNED = new QuestOwnerRef("__unassigned__");

   public QuestOwnerRef(String ownerKey) {
      if (ownerKey != null && !ownerKey.isBlank()) {
         this.ownerKey = ownerKey;
      } else {
         throw new IllegalArgumentException("ownerKey must not be blank");
      }
   }

   public static QuestOwnerRef of(String ownerKey) {
      return new QuestOwnerRef(ownerKey);
   }

   public static QuestOwnerRef unassigned() {
      return UNASSIGNED;
   }

   public boolean isAssigned() {
      return !UNASSIGNED.ownerKey.equals(this.ownerKey);
   }
}
