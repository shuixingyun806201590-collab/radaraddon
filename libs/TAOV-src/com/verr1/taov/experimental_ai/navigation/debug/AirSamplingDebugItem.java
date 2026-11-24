package com.verr1.taov.experimental_ai.navigation.debug;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovServer;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatAvoidanceProbeProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatTerrainProbeProfile;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceObstacleSample;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryResult;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryService;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySpec;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryTrace;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceSweepTrace;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePath;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePoint;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplePoint;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingService;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSpec;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingTrace;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.ui.element.item.TaovItemUI;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import com.verr1.taov.network.synchronizer.INetworkItem;
import java.awt.Color;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.shao.shaolib.ShaoLib;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public class AirSamplingDebugItem extends Item implements INetworkItem {
   private static final long STATIC_WORLD_EPOCH = 0L;
   private static final String TAG_LAST_SPINE_LINES = "last_spine_lines";
   private static final String TAG_LAST_SWEEP_LINES = "last_sweep_lines";
   private static final int RENDER_TIME = 1200;
   private static final double SPINE_NODE_SIZE = 0.12;
   private static final double SAMPLE_POINT_SIZE = 0.1;
   private static final double PEAK_POINT_SIZE = 0.26;
   private static final double HIT_POINT_SIZE = 0.18;
   private static final double OBSTACLE_POINT_SIZE = 0.16;
   private static final AirTerrainSamplingService TERRAIN_SERVICE = new AirTerrainSamplingService();
   private static final AirAvoidanceQueryService AVOIDANCE_SERVICE = new AirAvoidanceQueryService();
   private static final AirFlatTerrainProbeProfile DEFAULT_TERRAIN_PROFILE = new AirFlatTerrainProbeProfile();
   private static final AirFlatAvoidanceProbeProfile DEFAULT_AVOIDANCE_PROFILE = new AirFlatAvoidanceProbeProfile();
   public static final ItemNetworkKey<Boolean> K_INITIALIZED = new ItemNetworkKey<>("init", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Double> K_PROBE_DISTANCE = new ItemNetworkKey<>("probe_distance", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_TERRAIN_CORRIDOR_HALF_WIDTH = new ItemNetworkKey<>(
      "terrain_corridor_half_width", Double.class, SerializeUtils.DOUBLE
   );
   public static final ItemNetworkKey<Double> K_AVOIDANCE_CORRIDOR_HALF_WIDTH = new ItemNetworkKey<>(
      "avoidance_corridor_half_width", Double.class, SerializeUtils.DOUBLE
   );

   public AirSamplingDebugItem(Properties properties) {
      super(properties.m_41487_(1));
   }

   @Override
   public Collection<ItemNetworkKey<?>> modifiableNetworkKeys(ItemStack stack) {
      return List.of(K_INITIALIZED, K_PROBE_DISTANCE, K_TERRAIN_CORRIDOR_HALF_WIDTH, K_AVOIDANCE_CORRIDOR_HALF_WIDTH);
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level world, @NotNull Player player, @NotNull InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      this.ensureInitialized(stack);
      if (player.m_6144_()) {
         if (world.f_46443_) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> AirSamplingDebugItem::displayScreen);
         }

         return InteractionResultHolder.m_19090_(stack);
      } else {
         if (!world.f_46443_ && player instanceof ServerPlayer serverPlayer) {
            this.sampleAndRender(serverPlayer, stack);
         }

         return InteractionResultHolder.m_19090_(stack);
      }
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      this.ensureInitialized(stack);
      Player player = context.m_43723_();
      if (player == null) {
         return InteractionResult.PASS;
      } else if (player.m_6144_()) {
         if (context.m_43725_().f_46443_) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> AirSamplingDebugItem::displayScreen);
         }

         return InteractionResult.SUCCESS;
      } else if (!context.m_43725_().f_46443_ && player instanceof ServerPlayer serverPlayer) {
         this.sampleAndRender(serverPlayer, stack);
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.SUCCESS;
      }
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      tooltip.add(Component.m_237113_("Right click to sample terrain and avoidance ahead."));
      tooltip.add(Component.m_237113_("Shift + right click to adjust sampling parameters."));
   }

   @OnlyIn(Dist.CLIENT)
   public static void displayScreen() {
      ScreenOpener.open(TaovItemUI.createAirSamplingDebugger());
   }

   private void sampleAndRender(ServerPlayer player, ItemStack stack) {
      ensureTracked(player);
      ServerLevel level = player.m_284548_();
      Vector3d start = eyePosition(player);
      Vector3d direction = lookDirection(player);
      double yawRad = yawOf(direction, player.m_146908_());
      double probeDistance = this.readPositiveDouble(stack, K_PROBE_DISTANCE, DEFAULT_TERRAIN_PROFILE.probeDistance(), 8.0);
      double terrainWidth = this.readNonNegativeDouble(stack, K_TERRAIN_CORRIDOR_HALF_WIDTH, DEFAULT_TERRAIN_PROFILE.corridorHalfWidth());
      double avoidanceWidth = this.readNonNegativeDouble(stack, K_AVOIDANCE_CORRIDOR_HALF_WIDTH, DEFAULT_AVOIDANCE_PROFILE.corridorHalfWidth());
      Vector3d end = new Vector3d(start).fma(probeDistance, direction);
      AirTerrainProbePath path = AirTerrainProbePath.builder(start, yawRad).lineTo(end, yawRad).build();
      IWorld world = IWorld.ofActualOrCached(level, ShaoLib.WORKER);
      AirTerrainSamplingSnapshot terrain = TERRAIN_SERVICE.sample(
         terrainSlot(player),
         new AirTerrainSamplingSpec(
            "debug:" + player.m_20148_(),
            level.m_46467_(),
            0L,
            world,
            new Vector3d(start),
            path,
            Types.WORLD_SURFACE,
            DEFAULT_TERRAIN_PROFILE.longitudinalStep(),
            terrainWidth,
            DEFAULT_TERRAIN_PROFILE.lateralStep(),
            DEFAULT_TERRAIN_PROFILE.reuseLateralTolerance(),
            DEFAULT_TERRAIN_PROFILE.reuseLongitudinalTolerance(),
            DEFAULT_TERRAIN_PROFILE.reuseHeadingToleranceRad(),
            true,
            true
         )
      );
      AirAvoidanceQuerySnapshot avoidance = AVOIDANCE_SERVICE.query(
         avoidanceSlot(player),
         new AirAvoidanceQuerySpec(
            "debug:" + player.m_20148_(),
            level.m_46467_(),
            0L,
            world,
            new Vector3d(start),
            path,
            DEFAULT_AVOIDANCE_PROFILE.longitudinalStep(),
            avoidanceWidth,
            DEFAULT_AVOIDANCE_PROFILE.lateralStep(),
            DEFAULT_AVOIDANCE_PROFILE.collisionInflate(),
            DEFAULT_AVOIDANCE_PROFILE.maxRecordedObstacles(),
            DEFAULT_AVOIDANCE_PROFILE.fanHalfAngleRad(),
            DEFAULT_AVOIDANCE_PROFILE.fanRayCount(),
            DEFAULT_AVOIDANCE_PROFILE.fanReuseForwardTolerance(),
            DEFAULT_AVOIDANCE_PROFILE.fanReuseLateralTolerance(),
            DEFAULT_AVOIDANCE_PROFILE.fanReuseHeadingToleranceRad(),
            DEFAULT_AVOIDANCE_PROFILE.reuseLateralTolerance(),
            DEFAULT_AVOIDANCE_PROFILE.reuseLongitudinalTolerance(),
            DEFAULT_AVOIDANCE_PROFILE.reuseHeadingToleranceRad(),
            true,
            true
         )
      );
      this.renderProbe(player, stack, terrain, avoidance);
      this.sendSummary(player, terrain.result(), avoidance.result(), probeDistance);
   }

   private void renderProbe(ServerPlayer player, ItemStack stack, AirTerrainSamplingSnapshot terrainSnapshot, AirAvoidanceQuerySnapshot avoidanceSnapshot) {
      String tokenBase = tokenBase(player);
      int spineLineCount = this.renderSpine(tokenBase, terrainSnapshot.debugTrace().path(), new Color(240, 240, 240));
      this.renderTerrainSamples(tokenBase, terrainSnapshot.debugTrace(), terrainSnapshot.result());
      int sweepLineCount = this.renderAvoidanceSweeps(tokenBase, avoidanceSnapshot.debugTrace(), avoidanceSnapshot.result());
      this.cleanupStaleLines(player, stack, spineLineCount, sweepLineCount);
   }

   private int renderSpine(String tokenBase, AirTerrainProbePath path, Color color) {
      List<AirTerrainProbePoint> spine = path.spinePoints();

      for (int i = 0; i < spine.size(); i++) {
         Vector3d position = spine.get(i).position();
         TaovDebugUtils.safeRenderBox(position, 0.12, tokenBase + "_spine_node_" + i, color, 1200);
         if (i > 0) {
            TaovDebugUtils.safeRenderLine(spine.get(i - 1).position(), position, 1.5, tokenBase + "_spine_line_" + i, color);
         }
      }

      return Math.max(0, spine.size() - 1);
   }

   private void renderTerrainSamples(String tokenBase, AirTerrainSamplingTrace trace, AirTerrainSampleResult result) {
      for (int i = 0; i < trace.samplePoints().size(); i++) {
         AirTerrainSamplePoint point = trace.samplePoints().get(i);
         TaovDebugUtils.safeRenderBox(point.position(), 0.1, tokenBase + "_terrain_sample_" + i, new Color(90, 220, 255), 1200);
      }

      if (result.hasPeak()) {
         TaovDebugUtils.safeRenderBox(result.highestPoint(), 0.26, tokenBase + "_terrain_peak", new Color(255, 80, 80), 1200);
      }
   }

   private int renderAvoidanceSweeps(String tokenBase, AirAvoidanceQueryTrace trace, AirAvoidanceQueryResult result) {
      for (int i = 0; i < trace.sweeps().size(); i++) {
         AirAvoidanceSweepTrace sweep = trace.sweeps().get(i);
         Color lineColor = sweep.hit() ? new Color(255, 170, 50) : new Color(170, 120, 50);
         TaovDebugUtils.safeRenderLine(sweep.from(), sweep.to(), 1.0, tokenBase + "_avoid_sweep_" + i, lineColor);
         if (sweep.hit()) {
            TaovDebugUtils.safeRenderBox(sweep.hitPoint(), 0.18, tokenBase + "_avoid_hit_" + i, new Color(255, 0, 180), 1200);
         }
      }

      for (int ix = 0; ix < result.obstacles().size(); ix++) {
         AirAvoidanceObstacleSample obstacle = result.obstacles().get(ix);
         TaovDebugUtils.safeRenderBox(obstacle.position(), 0.16, tokenBase + "_avoid_obstacle_" + ix, new Color(255, 235, 80), 1200);
      }

      return trace.sweeps().size();
   }

   private void cleanupStaleLines(ServerPlayer player, ItemStack stack, int spineLineCount, int sweepLineCount) {
      Vector3d anchor = eyePosition(player);
      String tokenBase = tokenBase(player);
      int previousSpineLineCount = this.mainTag(stack).m_128451_("last_spine_lines");
      int previousSweepLineCount = this.mainTag(stack).m_128451_("last_sweep_lines");

      for (int i = spineLineCount + 1; i <= previousSpineLineCount; i++) {
         TaovDebugUtils.safeRenderLine(anchor, anchor, 0.01, tokenBase + "_spine_line_" + i, Color.BLACK);
      }

      for (int i = sweepLineCount; i < previousSweepLineCount; i++) {
         TaovDebugUtils.safeRenderLine(anchor, anchor, 0.01, tokenBase + "_avoid_sweep_" + i, Color.BLACK);
      }

      this.mainTag(stack).m_128405_("last_spine_lines", spineLineCount);
      this.mainTag(stack).m_128405_("last_sweep_lines", sweepLineCount);
   }

   private void sendSummary(ServerPlayer player, AirTerrainSampleResult terrain, AirAvoidanceQueryResult avoidance, double probeDistance) {
      String terrainMode = terrain.reusedCoverage() ? "reuse" : "sample";
      player.m_213846_(
         Component.m_237113_(
            String.format(
               "Terrain %s: ahead %.1f, peakY %.1f, peak+%.1f, samples %d, reason=%s",
               terrainMode,
               probeDistance,
               terrain.highestTerrainY(),
               terrain.highestDistanceAlong(),
               terrain.sampledPointCount(),
               terrain.reason()
            )
         )
      );
      String hitText = Double.isFinite(avoidance.firstHitDistanceAlong()) ? String.format("%.1f", avoidance.firstHitDistanceAlong()) : "none";
      String avoidanceMode = avoidance.reusedObstacles() ? "reuse" : "query";
      player.m_213846_(
         Component.m_237113_(
            String.format(
               "Avoidance %s: firstHit %s, obstacles %d, sweeps %d, openFan %d/%d, L/C/R=%d/%d/%d, reason=%s",
               avoidanceMode,
               hitText,
               avoidance.obstacleCount(),
               avoidance.checkedSweepCount(),
               avoidance.fanOpenCandidateCount(),
               avoidance.fanCandidateCount(),
               avoidance.leftHitCount(),
               avoidance.centerHitCount(),
               avoidance.rightHitCount(),
               avoidance.reason()
            )
         )
      );
   }

   private void ensureInitialized(ItemStack stack) {
      if (!this.get(stack, K_INITIALIZED)) {
         this.set(stack, K_INITIALIZED, Boolean.valueOf(true));
         this.set(stack, K_PROBE_DISTANCE, Double.valueOf(DEFAULT_TERRAIN_PROFILE.probeDistance()));
         this.set(stack, K_TERRAIN_CORRIDOR_HALF_WIDTH, Double.valueOf(DEFAULT_TERRAIN_PROFILE.corridorHalfWidth()));
         this.set(stack, K_AVOIDANCE_CORRIDOR_HALF_WIDTH, Double.valueOf(DEFAULT_AVOIDANCE_PROFILE.corridorHalfWidth()));
      }
   }

   private static void ensureTracked(ServerPlayer player) {
      TaovServer.RENDER_DISPATCHER.track(player);
   }

   private static AirServiceSlot terrainSlot(ServerPlayer player) {
      return AirServiceSlot.of("terrain_debug:" + player.m_20148_());
   }

   private static AirServiceSlot avoidanceSlot(ServerPlayer player) {
      return AirServiceSlot.of("avoidance_debug:" + player.m_20148_());
   }

   private static String tokenBase(ServerPlayer player) {
      UUID uuid = player.m_20148_();
      return "air_sampling_debug_" + uuid;
   }

   private static Vector3d eyePosition(Player player) {
      Vec3 eye = player.m_146892_();
      return new Vector3d(eye.f_82479_, eye.f_82480_, eye.f_82481_);
   }

   private static Vector3d lookDirection(Player player) {
      Vec3 look = player.m_20154_();
      Vector3d direction = new Vector3d(look.f_82479_, look.f_82480_, look.f_82481_);
      return direction.lengthSquared() < 1.0E-8 ? new Vector3d(0.0, 0.0, 1.0) : direction.normalize();
   }

   private static double yawOf(Vector3d direction, float fallbackYawDeg) {
      Vector3d horizontal = new Vector3d(direction.x, 0.0, direction.z);
      if (horizontal.lengthSquared() < 1.0E-8) {
         return Math.toRadians((double)(-fallbackYawDeg));
      } else {
         horizontal.normalize();
         return Math.atan2(horizontal.x, horizontal.z);
      }
   }

   private double readPositiveDouble(ItemStack stack, ItemNetworkKey<Double> key, double fallback, double minValue) {
      double value = this.get(stack, key);
      return Double.isFinite(value) && !(value <= 0.0) ? Math.max(minValue, value) : fallback;
   }

   private double readNonNegativeDouble(ItemStack stack, ItemNetworkKey<Double> key, double fallback) {
      double value = this.get(stack, key);
      return Double.isFinite(value) && !(value < 0.0) ? value : fallback;
   }
}
