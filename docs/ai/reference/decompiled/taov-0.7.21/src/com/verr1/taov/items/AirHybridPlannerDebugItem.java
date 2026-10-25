package com.verr1.taov.items;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovServer;
import com.verr1.taov.experimental_ai.navigation.planner.hybrid.FixedWingHybridAStar;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuidePath;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuideState;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerConstraints;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerRequest;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerResult;
import com.verr1.taov.experimental_ai.navigation.planner.terrain.AirTerrainWindow;
import com.verr1.taov.experimental_ai.navigation.planner.terrain.AirTerrainWindowBuilder;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.ui.element.item.TaovItemUI;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import com.verr1.taov.network.synchronizer.INetworkItem;
import java.awt.Color;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AirHybridPlannerDebugItem extends Item implements INetworkItem {
   private static final double PICK_DISTANCE = 5.0;
   private static final double PATH_RENDER_STEP = 3.0;
   private static final double PATH_INTERPOLATED_POINT_SIZE = 0.12;
   private static final ExecutorService PLANNER_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
      Thread thread = new Thread(r, "taov-air-hybrid-debug-item");
      thread.setDaemon(true);
      return thread;
   });
   private static final FixedWingHybridAStar PLANNER = new FixedWingHybridAStar();
   private static final AtomicLong REQUEST_COUNTER = new AtomicLong();
   private static final ConcurrentMap<UUID, Long> ACTIVE_REQUESTS = new ConcurrentHashMap<>();
   private static final int RENDER_TIME = 1200;
   public static final ItemNetworkKey<Boolean> K_INITIALIZED = new ItemNetworkKey<>("init", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<String> K_DIMENSION = new ItemNetworkKey<>("dimension", String.class, SerializeUtils.STRING);
   public static final ItemNetworkKey<Boolean> K_HAS_START = new ItemNetworkKey<>("has_start", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Boolean> K_HAS_GOAL = new ItemNetworkKey<>("has_goal", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Vector3d> K_START = new ItemNetworkKey<>("start", Vector3d.class, SerializeUtils.VECTOR3D);
   public static final ItemNetworkKey<Vector3d> K_GOAL = new ItemNetworkKey<>("goal", Vector3d.class, SerializeUtils.VECTOR3D);
   public static final ItemNetworkKey<Double> K_START_YAW_DEG = new ItemNetworkKey<>("start_yaw_deg", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_GOAL_YAW_DEG = new ItemNetworkKey<>("goal_yaw_deg", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_PREFERRED_ALTITUDE = new ItemNetworkKey<>("preferred_altitude", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_CELL_SIZE = new ItemNetworkKey<>("cell_size", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_YAW_BINS = new ItemNetworkKey<>("yaw_bins", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_EXTRA_PADDING_CELLS = new ItemNetworkKey<>("extra_padding_cells", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_LEVEL_COUNT = new ItemNetworkKey<>("level_count", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_LEVEL_STEP = new ItemNetworkKey<>("level_step", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_PRIMITIVE_LENGTH = new ItemNetworkKey<>("primitive_length", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_MIN_TURN_RADIUS = new ItemNetworkKey<>("min_turn_radius", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_MIN_AGL = new ItemNetworkKey<>("min_agl", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_SAFE_CLEARANCE = new ItemNetworkKey<>("safe_clearance", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_TARGET_TOLERANCE = new ItemNetworkKey<>("target_tolerance", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_ANALYTIC_DISTANCE = new ItemNetworkKey<>("analytic_distance", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_MAX_EXPANDED_NODES = new ItemNetworkKey<>("max_expanded_nodes", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_PRIMITIVE_SAMPLES = new ItemNetworkKey<>("primitive_samples", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_TURN_PENALTY = new ItemNetworkKey<>("turn_penalty", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_LEVEL_CHANGE_PENALTY = new ItemNetworkKey<>("level_change_penalty", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_LOW_CLEARANCE_PENALTY = new ItemNetworkKey<>("low_clearance_penalty", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_SURFACE_SAMPLES_PER_CELL = new ItemNetworkKey<>("surface_samples_per_cell", Double.class, SerializeUtils.DOUBLE);

   public AirHybridPlannerDebugItem(Properties properties) {
      super(properties.m_41487_(1));
   }

   @Override
   public Collection<ItemNetworkKey<?>> modifiableNetworkKeys(ItemStack stack) {
      return List.of(
         K_INITIALIZED,
         K_DIMENSION,
         K_HAS_START,
         K_HAS_GOAL,
         K_START,
         K_GOAL,
         K_START_YAW_DEG,
         K_GOAL_YAW_DEG,
         K_PREFERRED_ALTITUDE,
         K_CELL_SIZE,
         K_YAW_BINS,
         K_EXTRA_PADDING_CELLS,
         K_LEVEL_COUNT,
         K_LEVEL_STEP,
         K_PRIMITIVE_LENGTH,
         K_MIN_TURN_RADIUS,
         K_MIN_AGL,
         K_SAFE_CLEARANCE,
         K_TARGET_TOLERANCE,
         K_ANALYTIC_DISTANCE,
         K_MAX_EXPANDED_NODES,
         K_PRIMITIVE_SAMPLES,
         K_TURN_PENALTY,
         K_LEVEL_CHANGE_PENALTY,
         K_LOW_CLEARANCE_PENALTY,
         K_SURFACE_SAMPLES_PER_CELL
      );
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level world, @NotNull Player player, @NotNull InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      this.ensureInitialized(stack);
      if (player.m_6144_()) {
         if (world.f_46443_) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> AirHybridPlannerDebugItem::displayScreen);
         }

         return InteractionResultHolder.m_19090_(stack);
      } else {
         Vector3d selectedPoint = pickSelectionPoint(player);
         if (world.f_46443_) {
            DistExecutor.unsafeRunWhenOn(
               Dist.CLIENT,
               () -> () -> {
                     ClientOutliner.drawOutline(
                        BlockPos.m_274561_(selectedPoint.x, selectedPoint.y, selectedPoint.z), Color.RED.getRGB(), "air_hybrid_planner_goal"
                     );
                     player.m_213846_(Component.m_237113_("Hybrid planner goal set by right click pick."));
                  }
            );
            return InteractionResultHolder.m_19090_(stack);
         } else {
            ServerPlayer serverPlayer = (ServerPlayer)player;
            this.applyGoalSelection(serverPlayer, stack, selectedPoint);
            return InteractionResultHolder.m_19090_(stack);
         }
      }
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      this.ensureInitialized(stack);
      Level world = context.m_43725_();
      Player player = context.m_43723_();
      if (player == null) {
         return InteractionResult.PASS;
      } else if (player.m_6144_()) {
         if (world.f_46443_) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> AirHybridPlannerDebugItem::displayScreen);
         }

         return InteractionResult.SUCCESS;
      } else {
         Vector3d selectedPoint = pickSelectionPoint(player);
         if (world.f_46443_) {
            DistExecutor.unsafeRunWhenOn(
               Dist.CLIENT,
               () -> () -> {
                     ClientOutliner.drawOutline(
                        BlockPos.m_274561_(selectedPoint.x, selectedPoint.y, selectedPoint.z), Color.RED.getRGB(), "air_hybrid_planner_goal"
                     );
                     player.m_213846_(Component.m_237113_("Hybrid planner goal set by right click pick."));
                  }
            );
            return InteractionResult.SUCCESS;
         } else {
            ServerPlayer serverPlayer = (ServerPlayer)player;
            this.applyGoalSelection(serverPlayer, stack, selectedPoint);
            return InteractionResult.SUCCESS;
         }
      }
   }

   public boolean onBlockStartBreak(ItemStack stack, BlockPos pos, Player player) {
      this.ensureInitialized(stack);
      Level world = player.m_9236_();
      Vector3d selectedPoint = pickSelectionPoint(player);
      if (world.f_46443_) {
         DistExecutor.unsafeRunWhenOn(
            Dist.CLIENT,
            () -> () -> {
                  ClientOutliner.drawOutline(
                     BlockPos.m_274561_(selectedPoint.x, selectedPoint.y, selectedPoint.z), Color.GREEN.getRGB(), "air_hybrid_planner_start"
                  );
                  player.m_213846_(Component.m_237113_("Hybrid planner start set by left click pick."));
               }
         );
         return true;
      } else {
         ServerPlayer serverPlayer = (ServerPlayer)player;
         this.applyStartSelection(serverPlayer, stack, selectedPoint);
         return true;
      }
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      tooltip.add(Component.m_237113_("Left click to pick a start point within 5 blocks."));
      tooltip.add(Component.m_237113_("Right click to pick a goal point within 5 blocks."));
      tooltip.add(Component.m_237113_("Shift + right click to open planner parameters."));
   }

   @OnlyIn(Dist.CLIENT)
   public static void displayScreen() {
      ScreenOpener.open(TaovItemUI.createAirHybridPlannerDebugger());
   }

   private void trySubmitPlan(ServerPlayer player, ItemStack stack) {
      if (this.get(stack, K_HAS_START) && this.get(stack, K_HAS_GOAL)) {
         ServerLevel level = player.m_284548_();
         Vector3d start = new Vector3d((Vector3dc)this.get(stack, K_START));
         Vector3d goal = new Vector3d((Vector3dc)this.get(stack, K_GOAL));
         AirPlannerRequest baseRequest = this.buildRequest(level, stack, start, goal);
         long requestId = REQUEST_COUNTER.incrementAndGet();
         ACTIVE_REQUESTS.put(player.m_20148_(), Long.valueOf(requestId));
         AirPlannerRequest request = baseRequest.withRequestId(requestId).withWorldEpoch(level.m_46467_());
         ensureTracked(player);
         player.m_213846_(Component.m_237113_("Submitted hybrid planner request #" + requestId));
         UUID playerId = player.m_20148_();
         MinecraftServer server = level.m_7654_();
         PLANNER_EXECUTOR.execute(() -> {
            try {
               AirTerrainWindow window = AirTerrainWindowBuilder.buildCached(level, request);
               AirPlannerResult result = PLANNER.plan(request, window);
               server.execute(() -> this.deliverResult(server, playerId, requestId, start, goal, result));
            } catch (Exception var11x) {
               server.execute(() -> this.deliverFailure(server, playerId, requestId, start, goal, var11x));
            }
         });
      }
   }

   public void handleLeftClickSelection(ServerPlayer player, ItemStack stack) {
      this.ensureInitialized(stack);
      this.applyStartSelection(player, stack, pickSelectionPoint(player));
   }

   private void applyStartSelection(ServerPlayer player, ItemStack stack, Vector3d selectedPoint) {
      this.prepareDimension(player.m_284548_(), stack, player);
      this.set(stack, K_HAS_START, Boolean.valueOf(true));
      this.set(stack, K_START, selectedPoint);
      this.set(stack, K_START_YAW_DEG, Double.valueOf((double)player.m_146908_()));
      this.renderSelectionMarkers(player, stack);
      player.m_213846_(
         Component.m_237113_(
            String.format(
               "Hybrid planner start: %.1f %.1f %.1f / yaw %.1f", selectedPoint.x, selectedPoint.y, selectedPoint.z, this.get(stack, K_START_YAW_DEG)
            )
         )
      );
      this.trySubmitPlan(player, stack);
   }

   private void applyGoalSelection(ServerPlayer player, ItemStack stack, Vector3d selectedPoint) {
      this.prepareDimension(player.m_284548_(), stack, player);
      this.set(stack, K_HAS_GOAL, Boolean.valueOf(true));
      this.set(stack, K_GOAL, selectedPoint);
      this.set(stack, K_GOAL_YAW_DEG, Double.valueOf((double)player.m_146908_()));
      this.renderSelectionMarkers(player, stack);
      player.m_213846_(
         Component.m_237113_(
            String.format("Hybrid planner goal: %.1f %.1f %.1f / yaw %.1f", selectedPoint.x, selectedPoint.y, selectedPoint.z, this.get(stack, K_GOAL_YAW_DEG))
         )
      );
      this.trySubmitPlan(player, stack);
   }

   private void deliverResult(MinecraftServer server, UUID playerId, long requestId, Vector3d start, Vector3d goal, AirPlannerResult result) {
      if (ACTIVE_REQUESTS.getOrDefault(playerId, 0L) == requestId) {
         ServerPlayer player = server.m_6846_().m_11259_(playerId);
         if (player != null) {
            this.renderPlan(player, start, goal, result);
            double elapsedMs = (double)result.elapsedNanos() / 1000000.0;
            player.m_213846_(
               Component.m_237113_(
                  String.format(
                     "Hybrid planner %s [%s], expanded=%d, generated=%d, cost=%.2f, time=%.2fms",
                     result.success() ? "success" : (result.partial() ? "partial" : "failed"),
                     result.status(),
                     result.expandedNodes(),
                     result.generatedNodes(),
                     result.guidePath().totalCost(),
                     elapsedMs
                  )
               )
            );
         }
      }
   }

   private void deliverFailure(MinecraftServer server, UUID playerId, long requestId, Vector3d start, Vector3d goal, Exception exception) {
      if (ACTIVE_REQUESTS.getOrDefault(playerId, 0L) == requestId) {
         ServerPlayer player = server.m_6846_().m_11259_(playerId);
         if (player != null) {
            this.renderEndpoints(player, start, goal);
            player.m_213846_(Component.m_237113_("Hybrid planner crashed: " + exception.getMessage()));
         }
      }
   }

   private AirPlannerRequest buildRequest(ServerLevel level, ItemStack stack, Vector3d start, Vector3d goal) {
      AirPlannerConstraints defaults = AirPlannerConstraints.defaultFixedWing();
      double preferredAltitude = this.get(stack, K_PREFERRED_ALTITUDE);
      if (preferredAltitude <= 0.0) {
         preferredAltitude = 0.5 * (start.y + goal.y);
      }

      AirPlannerConstraints constraints = new AirPlannerConstraints(
         this.readPositiveInt(stack, K_CELL_SIZE, defaults.cellSize(), 1),
         this.readPositiveInt(stack, K_YAW_BINS, defaults.yawBins(), 4),
         this.readNonNegativeInt(stack, K_EXTRA_PADDING_CELLS, defaults.extraPaddingCells()),
         this.readPositiveInt(stack, K_LEVEL_COUNT, defaults.levelCount(), 1),
         this.readPositiveDouble(stack, K_LEVEL_STEP, defaults.levelStep(), 0.1),
         this.readPositiveDouble(stack, K_PRIMITIVE_LENGTH, defaults.primitiveLength(), 0.1),
         this.readPositiveDouble(stack, K_MIN_TURN_RADIUS, defaults.minTurnRadius(), 0.1),
         this.readNonNegativeDouble(stack, K_MIN_AGL, defaults.minAgl()),
         this.readNonNegativeDouble(stack, K_SAFE_CLEARANCE, defaults.safeClearance()),
         this.readPositiveDouble(stack, K_TARGET_TOLERANCE, defaults.targetTolerance(), 0.1),
         this.readNonNegativeDouble(stack, K_ANALYTIC_DISTANCE, defaults.analyticDistance()),
         this.readPositiveInt(stack, K_MAX_EXPANDED_NODES, defaults.maxExpandedNodes(), 1),
         this.readPositiveInt(stack, K_PRIMITIVE_SAMPLES, defaults.primitiveSamples(), 1),
         this.readNonNegativeDouble(stack, K_TURN_PENALTY, defaults.turnPenalty()),
         this.readNonNegativeDouble(stack, K_LEVEL_CHANGE_PENALTY, defaults.levelChangePenalty()),
         this.readNonNegativeDouble(stack, K_LOW_CLEARANCE_PENALTY, defaults.lowClearancePenaltyScale()),
         this.readPositiveInt(stack, K_SURFACE_SAMPLES_PER_CELL, defaults.surfaceSamplesPerCell(), 1)
      );
      return new AirPlannerRequest(
         0L,
         level.m_46467_(),
         level.m_46467_(),
         level.m_46472_(),
         start.x,
         start.y,
         start.z,
         Math.toRadians(-this.get(stack, K_START_YAW_DEG)),
         goal.x,
         goal.y,
         goal.z,
         Math.toRadians(-this.get(stack, K_GOAL_YAW_DEG)),
         preferredAltitude,
         constraints
      );
   }

   private void renderSelectionMarkers(ServerPlayer player, ItemStack stack) {
      Vector3d start = this.get(stack, K_HAS_START) ? new Vector3d((Vector3dc)this.get(stack, K_START)) : null;
      Vector3d goal = this.get(stack, K_HAS_GOAL) ? new Vector3d((Vector3dc)this.get(stack, K_GOAL)) : null;
      String tokenBase = tokenBase(player);
      ensureTracked(player);
      if (start != null) {
         TaovDebugUtils.safeRenderBox(start, 0.35, tokenBase + "_start_anchor", Color.GREEN, 1200);
      }

      if (goal != null) {
         TaovDebugUtils.safeRenderBox(goal, 0.35, tokenBase + "_goal_anchor", Color.RED, 1200);
      }
   }

   private void renderPlan(ServerPlayer player, Vector3d start, Vector3d goal, AirPlannerResult result) {
      this.renderEndpoints(player, start, goal);
      AirGuidePath path = result.guidePath();
      if (path != null && !path.isEmpty()) {
         Color pathColor = result.success() ? new Color(4053503) : (result.partial() ? new Color(16766287) : new Color(16747109));
         String tokenBase = tokenBase(player);
         List<AirGuideState> states = path.states();

         for (int i = 0; i < states.size(); i++) {
            Vector3d position = states.get(i).position();
            TaovDebugUtils.safeRenderBox(position, 0.2, tokenBase + "_node_" + i, pathColor, 1200);
            if (i > 0) {
               Vector3d previous = states.get(i - 1).position();
               this.renderInterpolatedSegment(tokenBase, i, previous, position, pathColor);
               TaovDebugUtils.safeRenderLine(previous, position, 2.0, tokenBase + "_line_" + i, pathColor);
            }
         }
      }
   }

   private void renderEndpoints(ServerPlayer player, Vector3d start, Vector3d goal) {
      ensureTracked(player);
      String tokenBase = tokenBase(player);
      TaovDebugUtils.safeRenderBox(start, 0.35, tokenBase + "_start", Color.GREEN, 1200);
      TaovDebugUtils.safeRenderBox(goal, 0.35, tokenBase + "_goal", Color.RED, 1200);
      TaovDebugUtils.safeRenderLine(start, goal, 1.25, tokenBase + "_start_goal", new Color(9342606));
   }

   private void prepareDimension(ServerLevel level, ItemStack stack, ServerPlayer player) {
      String currentDimension = level.m_46472_().m_135782_().toString();
      String storedDimension = this.get(stack, K_DIMENSION);
      if (!storedDimension.isBlank() && !storedDimension.equals(currentDimension) && (this.get(stack, K_HAS_START) || this.get(stack, K_HAS_GOAL))) {
         this.clearSelections(stack);
         player.m_213846_(Component.m_237113_("Planner points cleared because the dimension changed."));
      }

      this.set(stack, K_DIMENSION, currentDimension);
   }

   private void clearSelections(ItemStack stack) {
      this.set(stack, K_HAS_START, Boolean.valueOf(false));
      this.set(stack, K_HAS_GOAL, Boolean.valueOf(false));
      this.set(stack, K_START, new Vector3d());
      this.set(stack, K_GOAL, new Vector3d());
   }

   private void ensureInitialized(ItemStack stack) {
      if (!this.get(stack, K_INITIALIZED)) {
         AirPlannerConstraints defaults = AirPlannerConstraints.defaultFixedWing();
         this.set(stack, K_INITIALIZED, Boolean.valueOf(true));
         this.set(stack, K_DIMENSION, "");
         this.set(stack, K_HAS_START, Boolean.valueOf(false));
         this.set(stack, K_HAS_GOAL, Boolean.valueOf(false));
         this.set(stack, K_START, new Vector3d());
         this.set(stack, K_GOAL, new Vector3d());
         this.set(stack, K_START_YAW_DEG, Double.valueOf(0.0));
         this.set(stack, K_GOAL_YAW_DEG, Double.valueOf(0.0));
         this.set(stack, K_PREFERRED_ALTITUDE, Double.valueOf(0.0));
         this.set(stack, K_CELL_SIZE, Double.valueOf((double)defaults.cellSize()));
         this.set(stack, K_YAW_BINS, Double.valueOf((double)defaults.yawBins()));
         this.set(stack, K_EXTRA_PADDING_CELLS, Double.valueOf((double)defaults.extraPaddingCells()));
         this.set(stack, K_LEVEL_COUNT, Double.valueOf((double)defaults.levelCount()));
         this.set(stack, K_LEVEL_STEP, Double.valueOf(defaults.levelStep()));
         this.set(stack, K_PRIMITIVE_LENGTH, Double.valueOf(defaults.primitiveLength()));
         this.set(stack, K_MIN_TURN_RADIUS, Double.valueOf(defaults.minTurnRadius()));
         this.set(stack, K_MIN_AGL, Double.valueOf(defaults.minAgl()));
         this.set(stack, K_SAFE_CLEARANCE, Double.valueOf(defaults.safeClearance()));
         this.set(stack, K_TARGET_TOLERANCE, Double.valueOf(defaults.targetTolerance()));
         this.set(stack, K_ANALYTIC_DISTANCE, Double.valueOf(defaults.analyticDistance()));
         this.set(stack, K_MAX_EXPANDED_NODES, Double.valueOf((double)defaults.maxExpandedNodes()));
         this.set(stack, K_PRIMITIVE_SAMPLES, Double.valueOf((double)defaults.primitiveSamples()));
         this.set(stack, K_TURN_PENALTY, Double.valueOf(defaults.turnPenalty()));
         this.set(stack, K_LEVEL_CHANGE_PENALTY, Double.valueOf(defaults.levelChangePenalty()));
         this.set(stack, K_LOW_CLEARANCE_PENALTY, Double.valueOf(defaults.lowClearancePenaltyScale()));
         this.set(stack, K_SURFACE_SAMPLES_PER_CELL, Double.valueOf((double)defaults.surfaceSamplesPerCell()));
      }
   }

   private static void ensureTracked(ServerPlayer player) {
      TaovServer.RENDER_DISPATCHER.track(player);
   }

   private static String tokenBase(ServerPlayer player) {
      return "air_hybrid_debug_" + player.m_20148_();
   }

   private static Vector3d centerOf(BlockPos pos) {
      Vec3 center = Vec3.m_82512_(pos);
      return new Vector3d(center.f_82479_, center.f_82480_, center.f_82481_);
   }

   private void renderInterpolatedSegment(String tokenBase, int segmentIndex, Vector3d start, Vector3d end, Color color) {
      double length = start.distance(end);
      int segments = Math.max(1, (int)Math.ceil(length / 3.0));

      for (int sample = 1; sample < segments; sample++) {
         double t = (double)sample / (double)segments;
         Vector3d interpolated = new Vector3d(lerp(start.x, end.x, t), lerp(start.y, end.y, t), lerp(start.z, end.z, t));
         TaovDebugUtils.safeRenderBox(interpolated, 0.12, tokenBase + "_interp_" + segmentIndex + "_" + sample, color, 1200);
      }
   }

   private static Vector3d pickSelectionPoint(Player player) {
      HitResult hitResult = player.m_19907_(5.0, 0.0F, false);
      Vec3 location;
      if (hitResult != null && hitResult.m_6662_() != Type.MISS) {
         location = hitResult.m_82450_();
      } else {
         location = player.m_146892_().m_82549_(player.m_20154_().m_82541_().m_82490_(5.0));
      }

      return new Vector3d(location.f_82479_, location.f_82480_, location.f_82481_);
   }

   private static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }

   private double readPositiveDouble(ItemStack stack, ItemNetworkKey<Double> key, double fallback, double minValue) {
      double value = this.get(stack, key);
      return Double.isFinite(value) && !(value <= 0.0) ? Math.max(minValue, value) : fallback;
   }

   private double readNonNegativeDouble(ItemStack stack, ItemNetworkKey<Double> key, double fallback) {
      double value = this.get(stack, key);
      return Double.isFinite(value) && !(value < 0.0) ? value : fallback;
   }

   private int readPositiveInt(ItemStack stack, ItemNetworkKey<Double> key, int fallback, int minValue) {
      double value = this.get(stack, key);
      return Double.isFinite(value) && !(value <= 0.0) ? Math.max(minValue, (int)Math.round(value)) : fallback;
   }

   private int readNonNegativeInt(ItemStack stack, ItemNetworkKey<Double> key, int fallback) {
      double value = this.get(stack, key);
      return Double.isFinite(value) && !(value < 0.0) ? Math.max(0, (int)Math.round(value)) : fallback;
   }
}
