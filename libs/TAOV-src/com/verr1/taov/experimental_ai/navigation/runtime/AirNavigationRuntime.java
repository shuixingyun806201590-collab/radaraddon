package com.verr1.taov.experimental_ai.navigation.runtime;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.act.AirCommandBuffer;
import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderViews;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentExtraContext;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentFeedback;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentSolution;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.intent.api.IAirIntent;
import com.verr1.taov.experimental_ai.navigation.intent.defaults.BasicAirIntentExtraContext;
import com.verr1.taov.experimental_ai.navigation.intent.defaults.BasicAirIntentServices;
import com.verr1.taov.experimental_ai.navigation.intent.defaults.EmptyAirIntentState;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryService;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQueryService;
import com.verr1.taov.experimental_ai.navigation.service.planner.AirAsyncPlannerService;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatService;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingService;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirPathTrackingService;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirTargetTrackHistoryService;
import com.verr1.taov.experimental_ai.navigation.service.waiting.AirWaitingManeuverService;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

@AIConfigScope("navigation")
public final class AirNavigationRuntime implements AutoCloseable {
   @AIParam(
      key = "enabled",
      description = "Enable reproduce navigation runtime."
   )
   private boolean enabled = true;
   @AIParam(
      key = "manual",
      description = "Whether navigation writes commands in manual mode."
   )
   private boolean manual = false;
   @AIParam(
      key = "fallbackSpeed",
      description = "Fallback speed used when an intent does not request positive speed.",
      min = 0.0
   )
   private double fallbackSpeed = 28.0;
   private final AirTerrainSamplingService terrainSamplingService = new AirTerrainSamplingService();
   private final AirAvoidanceQueryService avoidanceQueryService = new AirAvoidanceQueryService();
   private final AirProjectileThreatService projectileThreatService = new AirProjectileThreatService();
   private final AirPassabilityQueryService passabilityQueryService = new AirPassabilityQueryService(this.terrainSamplingService, this.avoidanceQueryService);
   private final AirPathTrackingService pathTrackingService = new AirPathTrackingService();
   private final AirTargetTrackHistoryService targetTrackHistoryService = new AirTargetTrackHistoryService();
   private final AirWaitingManeuverService waitingManeuverService = new AirWaitingManeuverService();
   @AIModule("turnLimiter")
   private final AirTurnLimiter turnLimiter = new AirTurnLimiter();
   private final BasicAirIntentServices services = new BasicAirIntentServices();
   private IAirIntent requestedIntent;
   private IAirIntent activeIntent;
   private AirIntentState activeState = EmptyAirIntentState.INSTANCE;
   private AirNavigationFrame frame = AirNavigationFrame.empty();
   private List<AirIntentRequest> lastRequests = List.of();
   private String status = "idle";
   private AirIntentContext preparedContext;
   private AirIntentExtraContext preparedExtraContext = new BasicAirIntentExtraContext();

   public AirNavigationRuntime() {
      this.services.put(AirTerrainSamplingService.class, this.terrainSamplingService);
      this.services.put(AirAvoidanceQueryService.class, this.avoidanceQueryService);
      this.services.put(AirProjectileThreatService.class, this.projectileThreatService);
      this.services.put(AirPassabilityQueryService.class, this.passabilityQueryService);
      this.services.put(AirPathTrackingService.class, this.pathTrackingService);
      this.services.put(AirTargetTrackHistoryService.class, this.targetTrackHistoryService);
      this.services.put(AirWaitingManeuverService.class, this.waitingManeuverService);
   }

   public void setIntent(IAirIntent intent) {
      this.requestedIntent = intent;
   }

   public void clearIntent() {
      this.requestedIntent = null;
   }

   public void beginTick(
      AiAirBlockEntity entity, AirSenseFrame sense, AirTargetFrame target, AirPerception perception, @Nullable AirIntentExtraContext extraContext
   ) {
      this.preparedContext = new AirIntentContext(
         entity, sense, target == null ? AirTargetFrame.empty() : target, perception == null ? AirPerception.empty() : perception
      );
      this.preparedExtraContext = (AirIntentExtraContext)(extraContext == null ? new BasicAirIntentExtraContext() : extraContext);
      this.refreshPlannerService(entity);
      if (!this.enabled) {
         this.status = "disabled";
      }
   }

   public void apply(AirCommandBuffer commands) {
      if (this.preparedContext != null) {
         if (!this.enabled) {
            this.deactivateAndClear(this.preparedContext, this.preparedExtraContext);
            this.lastRequests = List.of();
            this.frame = AirNavigationFrame.empty();
            this.status = "disabled";
         } else {
            this.syncIntent(this.preparedContext, this.preparedExtraContext);
            if (this.activeIntent == null) {
               this.lastRequests = List.of();
               this.frame = AirNavigationFrame.empty();
               this.status = "idle";
            } else {
               AirIntentSolution solution = this.activeIntent.solveTick(this.preparedContext, this.preparedExtraContext, this.services, this.activeState);
               this.activeState = solution.nextState();
               IAirParamsContext params = this.preparedContext.entity() == null ? null : this.preparedContext.entity().controlParams().orElse(null);
               double altitude = this.preparedContext.sense().altitude();
               Vector3dc commandDirection = this.turnLimiter
                  .limit(
                     solution.solvedAimDirection(),
                     solution.turnRateScale(),
                     this.preparedContext.sense().front(),
                     this.preparedContext.sense().velocity(),
                     this.preparedContext.sense().angularVelocity(),
                     this.preparedContext.sense().quaternionToWorld(),
                     altitude,
                     params
                  );
               double commandSpeed = solution.solvedSpeed() > 0.0 ? solution.solvedSpeed() : this.fallbackSpeed;
               this.lastRequests = List.copyOf(solution.requests());
               this.status = solution.feedback().reason();
               this.frame = new AirNavigationFrame(
                  this.activeIntent.typeId(),
                  this.activeIntent.intentKey(),
                  solution.solvedTravelDirection(),
                  solution.solvedAimDirection(),
                  commandDirection,
                  commandSpeed,
                  solution.turnRateScale(),
                  solution.feedback(),
                  solution.executionProfile(),
                  this.lastRequests,
                  true,
                  this.status
               );
               this.renderFrame();
               this.observeTrace();
               this.writeCommands(commands);
            }
         }
      }
   }

   public void writeCommands(AirCommandBuffer commands) {
      if (commands != null && this.frame.active()) {
         commands.setManual(this.manual);
         commands.setTargetDirection(this.frame.commandDirection());
         commands.setSpeed(this.frame.solvedSpeed());
      }
   }

   public AirNavigationFrame frame() {
      return this.frame;
   }

   public AirTurnLimiter turnLimiter() {
      return this.turnLimiter;
   }

   public List<AirIntentRequest> requests() {
      return this.lastRequests;
   }

   public AirIntentFeedback feedback() {
      return this.frame.feedback();
   }

   public IAirIntent activeIntent() {
      return this.activeIntent;
   }

   @Override
   public void close() {
      this.terrainSamplingService.close();
      this.avoidanceQueryService.close();
      this.projectileThreatService.close();
      this.passabilityQueryService.close();
      this.pathTrackingService.close();
      this.targetTrackHistoryService.close();
      this.waitingManeuverService.close();
      this.services.remove(AirAsyncPlannerService.class);
      this.requestedIntent = null;
      this.activeIntent = null;
      this.activeState = EmptyAirIntentState.INSTANCE;
      this.preparedContext = null;
      this.preparedExtraContext = new BasicAirIntentExtraContext();
      this.frame = AirNavigationFrame.empty();
      this.lastRequests = List.of();
   }

   private void syncIntent(AirIntentContext context, AirIntentExtraContext extraContext) {
      if (!sameIntent(this.activeIntent, this.requestedIntent)) {
         this.deactivateIfNeeded(context, extraContext);
         if (this.requestedIntent == null) {
            this.activeIntent = null;
            this.activeState = EmptyAirIntentState.INSTANCE;
         } else {
            this.activeIntent = this.requestedIntent;
            this.activeState = this.activeIntent.createState(context, extraContext, this.services);
            this.activeIntent.onEnter(context, extraContext, this.services, this.activeState);
         }
      }
   }

   private void deactivateIfNeeded(AirIntentContext context, AirIntentExtraContext extraContext) {
      if (this.activeIntent != null) {
         this.activeIntent.onExit(context, extraContext, this.services, this.activeState);
      }
   }

   private void deactivateAndClear(AirIntentContext context, AirIntentExtraContext extraContext) {
      this.deactivateIfNeeded(context, extraContext);
      this.activeIntent = null;
      this.activeState = EmptyAirIntentState.INSTANCE;
   }

   private static boolean sameIntent(IAirIntent a, IAirIntent b) {
      if (a == b) {
         return true;
      } else {
         return a != null && b != null ? a.getClass() == b.getClass() && a.intentKey().equals(b.intentKey()) : false;
      }
   }

   private void observeTrace() {
      if (this.preparedContext != null && this.preparedContext.entity() != null) {
         this.preparedContext
            .entity()
            .debugTrace()
            .scope("navigation")
            .observe(2, "activeIntent", this.frame.intentKey(), "type=" + this.frame.intentTypeId(), "status=" + this.status);
         this.preparedContext
            .entity()
            .debugTrace()
            .scope("navigation")
            .observe(
               2,
               "feedbackAdvice",
               this.frame.feedback().advice(),
               "progress=" + this.frame.feedback().progress(),
               "reason=" + this.frame.feedback().reason(),
               "turnRateScale=" + (Double.isFinite(this.frame.turnRateScale()) ? this.frame.turnRateScale() : "default")
            );
         this.preparedContext
            .entity()
            .debugTrace()
            .scope("navigation")
            .observe(1, "requestCount", this.lastRequests.size(), "intent=" + this.frame.intentKey());
      }
   }

   private void renderFrame() {
      if (this.preparedContext != null && this.preparedContext.entity() != null && this.frame.active()) {
         AIDebugRenderViews.guidance(
            this.preparedContext.entity().debugRender(),
            this.frame.intentKey(),
            this.preparedContext.sense().position(),
            this.frame.solvedTravelDirection(),
            this.frame.solvedAimDirection()
         );
         AIDebugRenderViews.command(
            this.preparedContext.entity().debugRender(), this.frame.intentKey(), this.preparedContext.sense().position(), this.frame.commandDirection()
         );
      }
   }

   private void refreshPlannerService(AiAirBlockEntity entity) {
      if (entity != null) {
         ServerLevel serverLevel = entity.level();
         this.services.put(AirAsyncPlannerService.class, AirAsyncPlannerService.getManagerForLevel(serverLevel));
      } else {
         this.services.remove(AirAsyncPlannerService.class);
      }
   }
}
