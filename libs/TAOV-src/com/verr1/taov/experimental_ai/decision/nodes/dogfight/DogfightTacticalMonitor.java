package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import java.util.ArrayDeque;
import java.util.ArrayList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class DogfightTacticalMonitor {
   private final DogfightTacticalMonitor.ContactSession attackSession = new DogfightTacticalMonitor.ContactSession();
   private final DogfightTacticalMonitor.ContactSession threatSession = new DogfightTacticalMonitor.ContactSession();

   @NotNull
   public DogfightTacticalSnapshot observe(@Nullable DogfightContactInstant attackNow, @Nullable DogfightContactInstant threatNow, int windowTicks) {
      int effectiveWindow = Math.max(4, windowTicks);
      synchronized (this) {
         this.observeSession(this.attackSession, attackNow, effectiveWindow, "attack_missing");
         this.observeSession(this.threatSession, threatNow, effectiveWindow, "threat_missing");
         return new DogfightTacticalSnapshot(
            this.attackSession.samples.peekLast(),
            new ArrayList<>(this.attackSession.samples),
            this.attackSession.reason,
            this.threatSession.samples.peekLast(),
            new ArrayList<>(this.threatSession.samples),
            this.threatSession.reason,
            attackNow != null && threatNow != null && attackNow.targetKey().equals(threatNow.targetKey())
         );
      }
   }

   public void clearAll() {
      synchronized (this) {
         this.clearSession(this.attackSession, "cleared");
         this.clearSession(this.threatSession, "cleared");
      }
   }

   private void observeSession(
      @NotNull DogfightTacticalMonitor.ContactSession session, @Nullable DogfightContactInstant sample, int windowTicks, @NotNull String missingReason
   ) {
      if (sample == null) {
         this.clearSession(session, missingReason);
      } else {
         String resetReason = null;
         if (!sample.targetKey().equals(session.targetKey)) {
            this.resetSession(session, sample.targetKey());
            resetReason = "target_changed";
         } else if (sample.gameTick() < session.lastObservedTick) {
            this.resetSession(session, sample.targetKey());
            resetReason = "tick_rewind";
         }

         if (!session.samples.isEmpty() && session.samples.peekLast().gameTick() == sample.gameTick()) {
            session.samples.removeLast();
         }

         session.samples.addLast(sample);
         this.trimSession(session, sample.gameTick(), windowTicks);
         session.targetKey = sample.targetKey();
         session.lastObservedTick = sample.gameTick();
         session.reason = resetReason == null ? (session.samples.size() > 1 ? "window_updated" : "window_started") : "window_reset:" + resetReason;
      }
   }

   private void trimSession(@NotNull DogfightTacticalMonitor.ContactSession session, long gameTick, int windowTicks) {
      long minTick = gameTick - (long)Math.max(1, windowTicks) + 1L;

      while (!session.samples.isEmpty() && session.samples.peekFirst().gameTick() < minTick) {
         session.samples.removeFirst();
      }
   }

   private void clearSession(@NotNull DogfightTacticalMonitor.ContactSession session, @NotNull String reason) {
      session.samples.clear();
      session.targetKey = "";
      session.lastObservedTick = Long.MIN_VALUE;
      session.reason = reason;
   }

   private void resetSession(@NotNull DogfightTacticalMonitor.ContactSession session, @NotNull String targetKey) {
      session.samples.clear();
      session.targetKey = targetKey;
      session.lastObservedTick = Long.MIN_VALUE;
   }

   private static final class ContactSession {
      private String targetKey = "";
      private final ArrayDeque<DogfightContactInstant> samples = new ArrayDeque<>();
      private long lastObservedTick = Long.MIN_VALUE;
      private String reason = "idle";
   }
}
