package com.verr1.taov.experimental_ai.navigation.service.tracking;

import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;

public final class AirTargetTrackHistoryService implements AutoCloseable {
   private final Map<AirServiceSlot, AirTargetTrackHistoryService.HistorySession> sessions = new ConcurrentHashMap<>();
   private final int maxSamples;

   public AirTargetTrackHistoryService() {
      this(12);
   }

   public AirTargetTrackHistoryService(int maxSamples) {
      this.maxSamples = Math.max(4, maxSamples);
   }

   @NotNull
   public AirTargetTrackHistorySnapshot observe(@NotNull AirServiceSlot slot, @NotNull String targetKey, @NotNull INonNullAITarget target, long gameTick) {
      return this.observe(slot, targetKey, target.position(), target.velocity(), gameTick);
   }

   @NotNull
   public AirTargetTrackHistorySnapshot observe(
      @NotNull AirServiceSlot slot, @NotNull String targetKey, @NotNull Vector3dc position, @NotNull Vector3dc velocity, long gameTick
   ) {
      if (targetKey.isBlank()) {
         this.clear(slot, "blank_target_key");
         return AirTargetTrackHistorySnapshot.idle("blank_target_key");
      } else {
         AirTargetTrackHistoryService.HistorySession session = this.sessions
            .computeIfAbsent(slot, ignored -> new AirTargetTrackHistoryService.HistorySession());
         synchronized (session) {
            String resetReason = null;
            if (!targetKey.equals(session.targetKey)) {
               this.reset(session, targetKey);
               resetReason = "target_changed";
            } else if (gameTick < session.lastObservedTick) {
               this.reset(session, targetKey);
               resetReason = "tick_rewind";
            }

            AirTargetMotionSample sample = AirTargetMotionSample.of(gameTick, position, velocity);
            if (!session.samples.isEmpty() && session.samples.getLast().gameTick() == gameTick) {
               session.samples.removeLast();
            }

            session.samples.addLast(sample);

            while (session.samples.size() > this.maxSamples) {
               session.samples.removeFirst();
            }

            session.targetKey = targetKey;
            session.lastObservedTick = gameTick;
            session.reason = resetReason == null ? (session.samples.size() > 1 ? "history_updated" : "history_started") : "history_reset:" + resetReason;
            return this.snapshotOf(session, true);
         }
      }
   }

   @NotNull
   public AirTargetTrackHistorySnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirTargetTrackHistoryService.HistorySession session = this.sessions.get(slot);
      if (session == null) {
         return AirTargetTrackHistorySnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            return this.snapshotOf(session, false);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirTargetTrackHistoryService.HistorySession session = this.sessions.remove(slot);
      if (session != null) {
         synchronized (session) {
            session.samples.clear();
            session.targetKey = "";
            session.lastObservedTick = Long.MIN_VALUE;
            session.reason = reason == null ? "cleared" : reason;
         }
      }
   }

   public void clearAll() {
      this.sessions.clear();
   }

   @Override
   public void close() {
      this.clearAll();
   }

   @NotNull
   private AirTargetTrackHistorySnapshot snapshotOf(@NotNull AirTargetTrackHistoryService.HistorySession session, boolean observedThisTick) {
      return new AirTargetTrackHistorySnapshot(session.targetKey, new ArrayList<>(session.samples), observedThisTick, session.lastObservedTick, session.reason);
   }

   private void reset(@NotNull AirTargetTrackHistoryService.HistorySession session, @NotNull String targetKey) {
      session.samples.clear();
      session.targetKey = targetKey;
      session.lastObservedTick = Long.MIN_VALUE;
   }

   private static final class HistorySession {
      private String targetKey = "";
      private final ArrayDeque<AirTargetMotionSample> samples = new ArrayDeque<>();
      private long lastObservedTick = Long.MIN_VALUE;
      private String reason = "idle";
   }
}
