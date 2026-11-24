package com.verr1.taov.experimental_ai.debug.render;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuidePath;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuideState;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceFanCandidate;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceObstacleSample;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryResult;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySpec;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceReuseDecision;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityCandidate;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQueryResult;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilitySeverity;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatResult;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSample;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePath;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePoint;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.awt.Color;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AIDebugRenderViews {
   private static final Color TERRAIN_COLOR = new Color(3917823);
   private static final Color AVOIDANCE_COLOR = new Color(16751419);
   private static final Color PROJECTILE_COLOR = new Color(16730698);
   private static final Color BOMB_COLOR = new Color(16769098);
   private static final Color TARGET_COLOR = new Color(16734162);
   private static final Color THREAT_COLOR = new Color(16724016);
   private static final Color DOGFIGHT_ANCHOR_COLOR = new Color(16765514);
   private static final Color PLANNER_COLOR = new Color(7667562);
   private static final Color GUIDANCE_TRAVEL_COLOR = new Color(4884223);
   private static final Color GUIDANCE_AIM_COLOR = new Color(9418751);
   private static final Color COMMAND_COLOR = new Color(16777215);
   private static final Color PASSABILITY_OPEN_COLOR = new Color(7667562);
   private static final Color PASSABILITY_PRESSURED_COLOR = new Color(16763981);
   private static final Color PASSABILITY_BLOCKED_COLOR = new Color(16735067);

   private AIDebugRenderViews() {
   }

   public static void terrainProbe(
      @Nullable AIDebugRenderService render, String key, AirSenseFrame sense, AirTerrainProbePath path, AirTerrainSampleResult result
   ) {
      if (render != null && sense != null && path != null) {
         List<Vector3d> spine = path.spinePoints().stream().map(AirTerrainProbePoint::position).<Vector3d>map(Vector3d::new).toList();
         render.scope("terrain").polyline(2, AIDebugRenderChannel.TERRAIN, key + ".spine", spine, 2.0, TERRAIN_COLOR);
         Vector3d surfacePoint = new Vector3d(sense.position().x(), sense.surfaceHeight(), sense.position().z());
         render.scope("terrain").line(2, AIDebugRenderChannel.TERRAIN, key + ".altitude", sense.position(), surfacePoint, 1.4, TERRAIN_COLOR.darker());
         if (result != null && result.hasPeak()) {
            render.scope("terrain").point(2, AIDebugRenderChannel.TERRAIN, key + ".peak", result.highestPoint(), 4.0, TERRAIN_COLOR.brighter(), 2);
         }
      }
   }

   public static void avoidanceProbe(
      @Nullable AIDebugRenderService render, String key, AirAvoidanceQuerySpec spec, AirTerrainProbePath path, AirAvoidanceQuerySnapshot snapshot
   ) {
      if (render != null && spec != null && path != null && snapshot != null) {
         AirAvoidanceQueryResult result = snapshot.result();
         List<Vector3d> centerSpine = liftedSpine(path, 0.45, 0.0);
         List<Vector3d> leftRail = liftedSpine(path, 0.8, -spec.corridorHalfWidth());
         List<Vector3d> rightRail = liftedSpine(path, 0.8, spec.corridorHalfWidth());
         render.scope("avoidance").polyline(2, AIDebugRenderChannel.AVOIDANCE, key + ".center", centerSpine, 1.8, AVOIDANCE_COLOR);
         if (spec.corridorHalfWidth() > 0.25) {
            render.scope("avoidance").polyline(2, AIDebugRenderChannel.AVOIDANCE, key + ".leftRail", leftRail, 1.2, AVOIDANCE_COLOR.brighter());
            render.scope("avoidance").polyline(2, AIDebugRenderChannel.AVOIDANCE, key + ".rightRail", rightRail, 1.2, AVOIDANCE_COLOR.brighter());
         }

         Vector3d referenceOrigin = new Vector3d(path.sampleAt(result.referenceDistanceAlong()).position()).add(0.0, 0.9, 0.0);
         renderAvoidanceReuseMarkers(render, key, referenceOrigin, snapshot.reuseDecision());
         renderAvoidanceFan(render, key, referenceOrigin, path, result);
         if (result.hasObstacle() && result.firstHitDistanceAlong() < Double.POSITIVE_INFINITY) {
            Vector3d origin = new Vector3d(path.sampleAt(result.referenceDistanceAlong()).position()).add(0.0, 0.45, 0.0);
            Vector3d liftedHit = new Vector3d(result.firstHitPoint()).add(0.0, 0.45, 0.0);
            render.scope("avoidance").line(2, AIDebugRenderChannel.AVOIDANCE, key + ".firstHitLine", origin, liftedHit, 1.5, AVOIDANCE_COLOR.brighter());
            render.scope("avoidance").point(2, AIDebugRenderChannel.AVOIDANCE, key + ".firstHit", result.firstHitPoint(), 4.0, AVOIDANCE_COLOR, 2);
         }

         List<AirAvoidanceObstacleSample> obstacles = result.obstacles();

         for (int i = 0; i < obstacles.size(); i++) {
            AirAvoidanceObstacleSample obstacle = obstacles.get(i);
            render.scope("avoidance").point(0, AIDebugRenderChannel.AVOIDANCE, key + ".obstacle." + i, obstacle.position(), 0.25, AVOIDANCE_COLOR.darker(), 2);
         }
      }
   }

   public static void passability(
      @Nullable AIDebugRenderService render, String key, Vector3dc origin, Vector3dc baseDirection, AirPassabilityQuerySnapshot snapshot
   ) {
      if (render != null && origin != null && baseDirection != null && snapshot != null) {
         AirPassabilityQueryResult result = snapshot.result();
         Vector3d liftedOrigin = new Vector3d(origin).add(0.0, 1.15, 0.0);
         render.scope("passability")
            .arrow(1, AIDebugRenderChannel.AVOIDANCE, key + ".front", liftedOrigin, baseDirection, 10.0, 0.8, colorForSeverity(result.frontSeverity()));

         for (int i = 0; i < result.candidates().size(); i++) {
            AirPassabilityCandidate candidate = result.candidates().get(i);
            double length = Math.min(20.0, Math.max(5.0, candidate.obstacleDistanceAhead()));
            render.scope("passability")
               .arrow(
                  0,
                  AIDebugRenderChannel.AVOIDANCE,
                  key + ".candidate." + i,
                  liftedOrigin,
                  candidate.direction(),
                  length,
                  0.65,
                  colorForSeverity(candidate.severity())
               );
         }

         if (result.hasUsableEscapeDirection()) {
            render.scope("passability")
               .arrow(
                  2,
                  AIDebugRenderChannel.AVOIDANCE,
                  key + ".best",
                  liftedOrigin,
                  result.bestEscapeDirection(),
                  16.0,
                  1.1,
                  colorForSeverity(result.bestSeverity()).brighter()
               );
            Vector3d tip = new Vector3d(liftedOrigin).fma(16.0, new Vector3d(result.bestEscapeDirection()).normalize());
            render.scope("passability")
               .point(2, AIDebugRenderChannel.AVOIDANCE, key + ".bestTip", tip, 0.24, colorForSeverity(result.bestSeverity()).brighter(), 2);
         }

         render.scope("passability")
            .point(
               2,
               AIDebugRenderChannel.AVOIDANCE,
               key + ".status",
               new Vector3d(liftedOrigin).add(0.0, 0.55, 0.0),
               0.22,
               colorForSeverity(result.frontSeverity()),
               2
            );
      }
   }

   private static List<Vector3d> liftedSpine(AirTerrainProbePath path, double yOffset, double lateralOffset) {
      return path.spinePoints().stream().map(point -> offsetPoint(point, yOffset, lateralOffset)).toList();
   }

   private static Vector3d offsetPoint(AirTerrainProbePoint point, double yOffset, double lateralOffset) {
      Vector3d position = new Vector3d(point.position());
      position.y += yOffset;
      if (Math.abs(lateralOffset) > 1.0E-6) {
         double yaw = point.yawRad();
         double rightX = Math.cos(yaw);
         double rightZ = -Math.sin(yaw);
         position.add(rightX * lateralOffset, 0.0, rightZ * lateralOffset);
      }

      return position;
   }

   private static void renderAvoidanceReuseMarkers(AIDebugRenderService render, String key, Vector3dc origin, AirAvoidanceReuseDecision reuseDecision) {
      Color centerColor = switch (reuseDecision) {
         case FULL_REUSE, CENTER_ONLY_REUSE -> PASSABILITY_OPEN_COLOR;
         case FAN_ONLY_REUSE, NO_REUSE -> PASSABILITY_BLOCKED_COLOR;
      };

      Color fanColor = switch (reuseDecision) {
         case FULL_REUSE, FAN_ONLY_REUSE -> PASSABILITY_OPEN_COLOR;
         case CENTER_ONLY_REUSE, NO_REUSE -> PASSABILITY_BLOCKED_COLOR;
      };

      Color overallColor = switch (reuseDecision) {
         case FULL_REUSE -> PASSABILITY_OPEN_COLOR;
         case CENTER_ONLY_REUSE, FAN_ONLY_REUSE -> PASSABILITY_PRESSURED_COLOR;
         case NO_REUSE -> PASSABILITY_BLOCKED_COLOR;
      };
      render.scope("avoidance")
         .point(2, AIDebugRenderChannel.AVOIDANCE, key + ".reuse.center", new Vector3d(origin).add(-0.45, 0.3, 0.0), 0.16, centerColor, 2);
      render.scope("avoidance").point(2, AIDebugRenderChannel.AVOIDANCE, key + ".reuse.fan", new Vector3d(origin).add(0.45, 0.3, 0.0), 0.16, fanColor, 2);
      render.scope("avoidance")
         .point(2, AIDebugRenderChannel.AVOIDANCE, key + ".reuse.overall", new Vector3d(origin).add(0.0, 0.45, 0.0), 0.2, overallColor, 2);
   }

   private static void renderAvoidanceFan(AIDebugRenderService render, String key, Vector3dc origin, AirTerrainProbePath path, AirAvoidanceQueryResult result) {
      if (!result.fanCandidates().isEmpty()) {
         double baseYaw = path.sampleAt(result.referenceDistanceAlong()).yawRad();
         AirAvoidanceFanCandidate best = result.bestFanCandidate();

         for (int i = 0; i < result.fanCandidates().size(); i++) {
            AirAvoidanceFanCandidate candidate = result.fanCandidates().get(i);
            double yaw = baseYaw + candidate.yawOffsetRad();
            Vector3d direction = new Vector3d(Math.sin(yaw), 0.0, Math.cos(yaw));
            double length = Double.isFinite(candidate.firstHitDistanceAlong()) ? Math.min(18.0, Math.max(4.0, candidate.firstHitDistanceAlong())) : 18.0;
            Color color = candidate.clear() ? PASSABILITY_OPEN_COLOR : PASSABILITY_PRESSURED_COLOR;
            if (!candidate.clear() && candidate.hitCount() > 2) {
               color = PASSABILITY_BLOCKED_COLOR;
            }

            double width = 0.6;
            if (best != null && Math.abs(candidate.yawOffsetRad() - best.yawOffsetRad()) < 1.0E-6) {
               color = color.brighter();
               width = 0.95;
            }

            render.scope("avoidance").arrow(1, AIDebugRenderChannel.AVOIDANCE, key + ".fan." + i, origin, direction, length, width, color);
         }
      }
   }

   private static Color colorForSeverity(AirPassabilitySeverity severity) {
      if (severity == null) {
         return PASSABILITY_BLOCKED_COLOR;
      } else {
         return switch (severity) {
            case OPEN -> PASSABILITY_OPEN_COLOR;
            case PRESSURED -> PASSABILITY_PRESSURED_COLOR;
            case BLOCKED -> PASSABILITY_BLOCKED_COLOR;
         };
      }
   }

   public static void weaponLead(@Nullable AIDebugRenderService render, String key, Vector3dc selfPosition, AirWeaponLeadSolution solution) {
      if (render != null && selfPosition != null && solution != null) {
         Color color = solution.releaseWindow() ? BOMB_COLOR.brighter() : BOMB_COLOR;
         Color referenceColor = TARGET_COLOR;
         render.scope("bomb").point(3, AIDebugRenderChannel.BOMB, key + ".impact", solution.projectileImpact(), 0.55, color, 2);
         render.scope("bomb").line(1, AIDebugRenderChannel.BOMB, key + ".impactLine", selfPosition, solution.projectileImpact(), 1.0, color);
         if (solution.leadReferencePoint().distanceSquared(solution.projectileImpact()) > 1.0E-6) {
            render.scope("bomb").point(1, AIDebugRenderChannel.BOMB, key + ".reference", solution.leadReferencePoint(), 0.4, referenceColor, 2);
            render.scope("bomb").line(1, AIDebugRenderChannel.BOMB, key + ".referenceLine", selfPosition, solution.leadReferencePoint(), 0.8, referenceColor);
         }
      }
   }

   public static void projectileThreat(@Nullable AIDebugRenderService render, String key, Vector3dc selfPosition, AirProjectileThreatResult result) {
      if (render != null && selfPosition != null && result != null && result.hasThreat()) {
         Color color = result.held() ? PROJECTILE_COLOR.darker() : PROJECTILE_COLOR;
         render.scope("projectile").line(1, AIDebugRenderChannel.PROJECTILE, key + ".dominantLine", selfPosition, result.dominantThreatPosition(), 1.0, color);
         render.scope("projectile").point(2, AIDebugRenderChannel.PROJECTILE, key + ".dominant", result.dominantThreatPosition(), 0.5, color, 2);
         render.scope("projectile")
            .arrow(1, AIDebugRenderChannel.PROJECTILE, key + ".evade", selfPosition, result.rawAvoidanceDirection(), 12.0, 1.0, color.brighter());

         for (int i = 0; i < result.urgentThreats().size(); i++) {
            AirProjectileThreatSample sample = result.urgentThreats().get(i);
            render.scope("projectile").point(0, AIDebugRenderChannel.PROJECTILE, key + ".threat." + i, sample.position(), 0.25, color, 2);
         }
      }
   }

   public static void targetLock(@Nullable AIDebugRenderService render, String key, Vector3dc selfPosition, @Nullable INonNullAITarget target) {
      if (render != null && selfPosition != null && target != null) {
         render.scope("target").point(2, AIDebugRenderChannel.TARGET, key + ".target", target.position(), 0.6, TARGET_COLOR, 2);
         render.scope("target").line(1, AIDebugRenderChannel.TARGET, key + ".line", selfPosition, target.position(), 1.0, TARGET_COLOR);
      }
   }

   public static void threatLock(@Nullable AIDebugRenderService render, String key, Vector3dc selfPosition, @Nullable INonNullAITarget threat) {
      if (render != null && selfPosition != null && threat != null) {
         render.scope("target").point(2, AIDebugRenderChannel.TARGET, key + ".threatBox", threat.position(), 1.25, THREAT_COLOR, 2);
         render.scope("target").line(1, AIDebugRenderChannel.TARGET, key + ".line", selfPosition, threat.position(), 1.25, THREAT_COLOR);
      }
   }

   public static void dogfightAnchor(@Nullable AIDebugRenderService render, String key, @Nullable Vector3dc anchorPoint) {
      if (render != null && anchorPoint != null) {
         render.scope("target").point(2, AIDebugRenderChannel.TARGET, key + ".anchor", anchorPoint, 4.0, DOGFIGHT_ANCHOR_COLOR, 2);
      }
   }

   public static void plannerPath(@Nullable AIDebugRenderService render, String key, @Nullable AirGuidePath path) {
      if (render != null && path != null && !path.isEmpty()) {
         List<Vector3d> points = path.states().stream().map(AirGuideState::position).<Vector3d>map(Vector3d::new).toList();
         render.scope("planner")
            .polyline(1, AIDebugRenderChannel.PLANNER, key + ".path", points, 1.35, path.partial() ? PLANNER_COLOR.darker() : PLANNER_COLOR);
      }
   }

   public static void guidance(@Nullable AIDebugRenderService render, String key, Vector3dc origin, Vector3dc travelDirection, Vector3dc aimDirection) {
      if (render != null && origin != null) {
         if (travelDirection != null) {
            render.scope("guidance").arrow(1, AIDebugRenderChannel.GUIDANCE, key + ".travel", origin, travelDirection, 16.0, 1.1, GUIDANCE_TRAVEL_COLOR);
         }

         if (aimDirection != null) {
            render.scope("guidance").arrow(1, AIDebugRenderChannel.GUIDANCE, key + ".aim", origin, aimDirection, 14.0, 0.9, GUIDANCE_AIM_COLOR);
         }
      }
   }

   public static void command(@Nullable AIDebugRenderService render, String key, Vector3dc origin, Vector3dc commandDirection) {
      if (render != null && origin != null && commandDirection != null) {
         render.scope("command").arrow(2, AIDebugRenderChannel.COMMAND, key + ".command", origin, commandDirection, 18.0, 1.25, COMMAND_COLOR);
      }
   }
}
