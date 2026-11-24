package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record DogfightTacticalSnapshot(
   @Nullable DogfightContactInstant attackNow,
   @NotNull List<DogfightContactInstant> attackSamples,
   @NotNull String attackReason,
   @Nullable DogfightContactInstant threatNow,
   @NotNull List<DogfightContactInstant> threatSamples,
   @NotNull String threatReason,
   boolean sameContact
) {
   public DogfightTacticalSnapshot(
      @Nullable DogfightContactInstant attackNow,
      @NotNull List<DogfightContactInstant> attackSamples,
      @NotNull String attackReason,
      @Nullable DogfightContactInstant threatNow,
      @NotNull List<DogfightContactInstant> threatSamples,
      @NotNull String threatReason,
      boolean sameContact
   ) {
      attackSamples = attackSamples == null ? List.of() : List.copyOf(attackSamples);
      attackReason = attackReason == null ? "idle" : attackReason;
      threatSamples = threatSamples == null ? List.of() : List.copyOf(threatSamples);
      threatReason = threatReason == null ? "idle" : threatReason;
      this.attackNow = attackNow;
      this.attackSamples = attackSamples;
      this.attackReason = attackReason;
      this.threatNow = threatNow;
      this.threatSamples = threatSamples;
      this.threatReason = threatReason;
      this.sameContact = sameContact;
   }

   public boolean hasAttackTarget() {
      return this.attackNow != null && !this.attackNow.targetKey().isBlank();
   }

   public boolean hasThreatTarget() {
      return this.threatNow != null && !this.threatNow.targetKey().isBlank();
   }
}
