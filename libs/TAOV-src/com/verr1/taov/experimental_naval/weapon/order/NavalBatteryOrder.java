package com.verr1.taov.experimental_naval.weapon.order;

import org.jetbrains.annotations.NotNull;

public record NavalBatteryOrder(
   String orderKey,
   long issuedGameTick,
   NavalTargetTrack target,
   NavalEngagementMode engagementMode,
   NavalFireDiscipline fireDiscipline,
   NavalAimPolicy aimPolicy,
   boolean autoFire,
   int ttlTicks,
   String sourceTag
) {
   public NavalBatteryOrder(
      String orderKey,
      long issuedGameTick,
      NavalTargetTrack target,
      NavalEngagementMode engagementMode,
      NavalFireDiscipline fireDiscipline,
      NavalAimPolicy aimPolicy,
      boolean autoFire,
      int ttlTicks,
      String sourceTag
   ) {
      orderKey = orderKey != null && !orderKey.isBlank() ? orderKey : "unnamed_order";
      issuedGameTick = Math.max(0L, issuedGameTick);
      target = target == null ? NavalTargetTrack.empty() : target;
      engagementMode = engagementMode == null ? NavalEngagementMode.TRACK_ONLY : engagementMode;
      fireDiscipline = fireDiscipline == null ? NavalFireDiscipline.HOLD_FIRE : fireDiscipline;
      aimPolicy = aimPolicy == null ? NavalAimPolicy.CENTER_MASS : aimPolicy;
      autoFire = autoFire && fireDiscipline.allowsAutonomousRelease();
      ttlTicks = Math.max(0, ttlTicks);
      sourceTag = sourceTag != null && !sourceTag.isBlank() ? sourceTag : "unspecified";
      this.orderKey = orderKey;
      this.issuedGameTick = issuedGameTick;
      this.target = target;
      this.engagementMode = engagementMode;
      this.fireDiscipline = fireDiscipline;
      this.aimPolicy = aimPolicy;
      this.autoFire = autoFire;
      this.ttlTicks = ttlTicks;
      this.sourceTag = sourceTag;
   }

   @NotNull
   public static NavalBatteryOrder idle() {
      return new NavalBatteryOrder(
         "idle", 0L, NavalTargetTrack.empty(), NavalEngagementMode.TRACK_ONLY, NavalFireDiscipline.HOLD_FIRE, NavalAimPolicy.CENTER_MASS, false, 0, "idle"
      );
   }

   public boolean isIdle() {
      return this.issuedGameTick <= 0L || this.target.isEmpty() || "idle".equals(this.orderKey);
   }

   public boolean isExpired(long currentGameTick) {
      return this.ttlTicks > 0 && currentGameTick - this.issuedGameTick >= (long)this.ttlTicks;
   }
}
