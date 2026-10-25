package com.verr1.taov.experimental_ai.navigation.service.planner;

import com.verr1.taov.experimental_ai.navigation.planner.hybrid.FixedWingHybridAStar;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerRequest;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerResult;
import com.verr1.taov.experimental_ai.navigation.planner.terrain.AirTerrainWindow;
import com.verr1.taov.experimental_ai.navigation.planner.terrain.AirTerrainWindowBuilder;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;

public final class AirAsyncPlannerService implements AutoCloseable {
   private static final AtomicReference<ExecutorService> SHARED_EXECUTOR = new AtomicReference<>();
   private static final AtomicInteger THREAD_COUNTER = new AtomicInteger(0);
   private static final Map<ServerLevel, AirAsyncPlannerService> WORLD_PLANNERS = new ConcurrentHashMap<>();
   private final FixedWingHybridAStar planner = new FixedWingHybridAStar();
   private final Map<AirServiceSlot, AirAsyncPlannerService.PlannerSession> sessions = new ConcurrentHashMap<>();
   private final Map<AirServiceSlot, AirAsyncPlannerService.PlannerJob> queuedJobs = new ConcurrentHashMap<>();
   private final AtomicBoolean workerScheduled = new AtomicBoolean(false);
   private final AtomicBoolean closed = new AtomicBoolean(false);
   private final AtomicLong requestCounter = new AtomicLong(0L);
   private final ServerLevel level;

   private AirAsyncPlannerService(@NotNull ServerLevel level) {
      this.level = level;
   }

   @NotNull
   public static AirAsyncPlannerService getManagerForLevel(@NotNull ServerLevel level) {
      return WORLD_PLANNERS.compute(
         level, (ignored, existing) -> (AirAsyncPlannerService)(existing != null && !existing.closed.get() ? existing : new AirAsyncPlannerService(level))
      );
   }

   public static void releaseManagerForLevel(@NotNull ServerLevel level) {
      AirAsyncPlannerService existing = WORLD_PLANNERS.remove(level);
      if (existing != null) {
         existing.close();
      }
   }

   @NotNull
   public AirPlannerSnapshot ensurePlan(@NotNull AirServiceSlot slot, @NotNull AirPlannerRequestSpec request) {
      if (!this.level.m_46472_().equals(request.dimension())) {
         throw new IllegalArgumentException("request dimension does not match planner level");
      } else if (this.closed.get()) {
         return this.failedSnapshot(request.requestKey(), "service_closed");
      } else {
         AirAsyncPlannerService.PlannerSession session = this.sessions.computeIfAbsent(slot, ignored -> new AirAsyncPlannerService.PlannerSession());
         synchronized (session) {
            session.desiredKey = request.requestKey();
            session.submittedThisTick = false;
            if (request.allowReuse() && session.hasUsableActivePlan() && request.requestKey().equals(session.activeKey)) {
               session.phase = AirPlannerPhase.READY;
               session.reason = "reused_active_plan";
               return this.snapshotOf(session);
            } else if (session.pendingRequestId != 0L && request.requestKey().equals(session.pendingKey)) {
               session.phase = AirPlannerPhase.PENDING;
               session.reason = "pending_request";
               return this.snapshotOf(session);
            } else {
               boolean cooldownReady = session.lastSubmittedTick == Long.MIN_VALUE
                  || request.submittedGameTick() - session.lastSubmittedTick >= (long)request.submitCooldownTicks();
               if (!cooldownReady) {
                  session.phase = session.hasUsableActivePlan() ? AirPlannerPhase.STALE : AirPlannerPhase.PENDING;
                  session.reason = "submit_cooldown";
                  return this.snapshotOf(session);
               } else {
                  long requestId = this.requestCounter.incrementAndGet();
                  AirPlannerRequest numberedRequest = this.plannerRequestOf(request, requestId);
                  session.pendingRequestId = requestId;
                  session.pendingKey = request.requestKey();
                  session.lastSubmittedTick = request.submittedGameTick();
                  session.submittedThisTick = true;
                  session.phase = AirPlannerPhase.PENDING;
                  session.reason = "submitted";
                  this.queuedJobs
                     .put(slot, new AirAsyncPlannerService.PlannerJob(slot, session, numberedRequest, request.requestKey(), request.submittedGameTick()));
                  this.scheduleWorker();
                  return this.snapshotOf(session);
               }
            }
         }
      }
   }

   @NotNull
   public AirPlannerSnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirAsyncPlannerService.PlannerSession session = this.sessions.get(slot);
      if (session == null) {
         return AirPlannerSnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            session.submittedThisTick = false;
            return this.snapshotOf(session);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirAsyncPlannerService.PlannerSession session = this.sessions.remove(slot);
      this.queuedJobs.remove(slot);
      if (session != null) {
         synchronized (session) {
            session.reason = reason == null ? "cleared" : reason;
            session.pendingRequestId = 0L;
            session.pendingKey = "";
         }
      }
   }

   @Override
   public void close() {
      if (this.closed.compareAndSet(false, true)) {
         this.queuedJobs.clear();
         this.sessions.clear();
         WORLD_PLANNERS.remove(this.level, this);
      }
   }

   public static void shutdownSharedExecutor() {
      ExecutorService executor = SHARED_EXECUTOR.getAndSet(null);
      if (executor != null) {
         executor.shutdownNow();
      }
   }

   private void scheduleWorker() {
      if (!this.closed.get()) {
         if (this.workerScheduled.compareAndSet(false, true)) {
            sharedExecutor().execute(() -> {
               try {
                  while (!this.closed.get()) {
                     AirAsyncPlannerService.PlannerJob job = this.pollNextJob();
                     if (job == null) {
                        break;
                     }

                     this.runJob(job);
                  }
               } finally {
                  this.workerScheduled.set(false);
                  if (!this.closed.get() && !this.queuedJobs.isEmpty()) {
                     this.scheduleWorker();
                  }
               }
            });
         }
      }
   }

   private AirAsyncPlannerService.PlannerJob pollNextJob() {
      for (Entry<AirServiceSlot, AirAsyncPlannerService.PlannerJob> entry : this.queuedJobs.entrySet()) {
         if (this.queuedJobs.remove(entry.getKey(), entry.getValue())) {
            return entry.getValue();
         }
      }

      return null;
   }

   private void runJob(AirAsyncPlannerService.PlannerJob job) {
      long startNanos = System.nanoTime();

      AirPlannerResult result;
      try {
         AirTerrainWindow window = AirTerrainWindowBuilder.buildCached(this.level, job.request());
         result = this.planner.plan(job.request(), window);
      } catch (Throwable var9) {
         result = AirPlannerResult.failed(job.request(), "planner_exception", System.nanoTime() - startNanos);
      }

      AirAsyncPlannerService.PlannerSession session = job.session();
      synchronized (session) {
         if (!this.closed.get()) {
            if (this.sessions.get(job.slot()) == session) {
               if (session.pendingRequestId == job.request().requestId()) {
                  session.pendingRequestId = 0L;
                  session.pendingKey = "";
                  if (result.isUsable()) {
                     session.activeKey = job.requestKey();
                     session.activeResult = result;
                     session.lastAcceptedTick = job.submittedGameTick();
                     session.phase = AirPlannerPhase.READY;
                     session.reason = result.status();
                  } else {
                     session.phase = AirPlannerPhase.FAILED;
                     session.reason = result.status();
                  }
               }
            }
         }
      }
   }

   private AirPlannerRequest plannerRequestOf(AirPlannerRequestSpec request, long requestId) {
      return new AirPlannerRequest(
         requestId,
         request.worldEpoch(),
         request.submittedGameTick(),
         request.dimension(),
         request.startX(),
         request.startY(),
         request.startZ(),
         request.startYawRad(),
         request.objective().goalX(),
         request.objective().goalY(),
         request.objective().goalZ(),
         request.objective().goalYawRad(),
         request.objective().preferredAltitude(),
         request.constraints()
      );
   }

   private AirPlannerSnapshot snapshotOf(AirAsyncPlannerService.PlannerSession session) {
      return new AirPlannerSnapshot(
         session.phase,
         session.desiredKey,
         session.activeKey,
         session.activeResult,
         session.submittedThisTick,
         session.lastSubmittedTick,
         session.lastAcceptedTick,
         session.reason
      );
   }

   private AirPlannerSnapshot failedSnapshot(String desiredKey, String reason) {
      return new AirPlannerSnapshot(
         AirPlannerPhase.FAILED,
         desiredKey == null ? "" : desiredKey,
         "",
         AirPlannerResult.empty(),
         false,
         Long.MIN_VALUE,
         Long.MIN_VALUE,
         reason == null ? "failed" : reason
      );
   }

   private static ExecutorService sharedExecutor() {
      while (true) {
         ExecutorService existing = SHARED_EXECUTOR.get();
         if (existing != null && !existing.isShutdown()) {
            return existing;
         }

         ExecutorService created = Executors.newFixedThreadPool(workerCount(), runnable -> {
            Thread thread = new Thread(runnable, "taov-air-async-planner-" + THREAD_COUNTER.incrementAndGet());
            thread.setDaemon(true);
            return thread;
         });
         if (SHARED_EXECUTOR.compareAndSet(existing, created)) {
            return created;
         }

         created.shutdownNow();
      }
   }

   private static int workerCount() {
      int cpus = Runtime.getRuntime().availableProcessors();
      return Math.max(1, Math.min(2, cpus / 4));
   }

   static {
      try {
         Runtime.getRuntime().addShutdownHook(new Thread(AirAsyncPlannerService::shutdownSharedExecutor, "taov-air-async-planner-shutdown"));
      } catch (IllegalStateException var1) {
         shutdownSharedExecutor();
      }
   }

   private static record PlannerJob(
      AirServiceSlot slot, AirAsyncPlannerService.PlannerSession session, AirPlannerRequest request, String requestKey, long submittedGameTick
   ) {
   }

   private static final class PlannerSession {
      private String desiredKey = "";
      private String pendingKey = "";
      private String activeKey = "";
      private AirPlannerResult activeResult = AirPlannerResult.empty();
      private long pendingRequestId = 0L;
      private long lastSubmittedTick = Long.MIN_VALUE;
      private long lastAcceptedTick = Long.MIN_VALUE;
      private AirPlannerPhase phase = AirPlannerPhase.IDLE;
      private boolean submittedThisTick = false;
      private String reason = "idle";

      private boolean hasUsableActivePlan() {
         return this.activeResult.isUsable() && !this.activeKey.isBlank();
      }
   }
}
