package com.verr1.taov.experimental_ai;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.taov.blocks.TaovAIBase;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;
import com.verr1.taov.events.game_events.AIConfigReloadEvent;
import com.verr1.taov.events.game_events.EventListener;
import com.verr1.taov.experimental_ai.act.AirActuator;
import com.verr1.taov.experimental_ai.act.AirCommandBuffer;
import com.verr1.taov.experimental_ai.act.AirCommandPostProcessor;
import com.verr1.taov.experimental_ai.act.AirFinalAvoidanceProcessor;
import com.verr1.taov.experimental_ai.act.BasicAirActuator;
import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AirConfigScope;
import com.verr1.taov.experimental_ai.config.AirConfigScopeBinder;
import com.verr1.taov.experimental_ai.config.AirConfigScopeCollector;
import com.verr1.taov.experimental_ai.config.AirConfigScopeSchemaExporter;
import com.verr1.taov.experimental_ai.config.AirParamBinder;
import com.verr1.taov.experimental_ai.config.AirTreeConfig;
import com.verr1.taov.experimental_ai.config.AirTreeConfigField;
import com.verr1.taov.experimental_ai.config.AirTreeConfigSchema;
import com.verr1.taov.experimental_ai.config.AirTreeConfigSchemaExporter;
import com.verr1.taov.experimental_ai.debug.AirDebugTraceService;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderChannel;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderService;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeRegistry;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import com.verr1.taov.experimental_ai.navigation.request.RequestBombRelease;
import com.verr1.taov.experimental_ai.navigation.request.RequestWeaponRelease;
import com.verr1.taov.experimental_ai.navigation.runtime.AirNavigationRuntime;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.perception.avoidance.AirAvoidancePerceptor;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.sense.AirSensor;
import com.verr1.taov.experimental_ai.targeting.provider.AirTargetCandidateProvider;
import com.verr1.taov.experimental_ai.targeting.provider.BasicWorldTargetCandidateProvider;
import com.verr1.taov.experimental_ai.targeting.runtime.AirTargetingRuntime;
import com.verr1.taov.experimental_ai.util.Digest;
import com.verr1.taov.experimental_ai.weapon.AIBlockNetworkAirArsenal;
import com.verr1.taov.experimental_ai.weapon.AirArsenal;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponSelectionContext;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AiAirBlockEntity extends TaovAIBase implements IAirControlContext {
   public static final NetworkKey EXP_TREE_TYPE = NetworkKey.create("air_tree_type");
   public static final NetworkKey EXP_DEBUG_TARGET = NetworkKey.create("air_debug_target");
   public static final NetworkKey EXP_DEBUG_THREAT_TARGET = NetworkKey.create("air_debug_threat_target");
   private static final AirWeaponSelectionContext WEAPON_SELECTION = new AirWeaponSelectionContext(false, true, true, Set.of());
   private final AtomicReference<IAirParamsContext> controlParamsRef = new AtomicReference<>(null);
   private final Vector3d currentTargetDirection = new Vector3d(0.0, 0.0, 1.0);
   private final Vector3d currentYPR = new Vector3d();
   private final AirDebugTraceService debugTrace;
   private final AIDebugRenderService debugRender;
   private final AirSensor sensor = new AirSensor();
   @AIModule("avoidancePerception")
   private final AirAvoidancePerceptor avoidancePerceptor = new AirAvoidancePerceptor();
   @AIModule("finalAvoidance")
   private final AirCommandPostProcessor finalAvoidanceProcessor = new AirFinalAvoidanceProcessor();
   private final AirDecisionRuntime decisionRuntime = new AirDecisionRuntime();
   private final AirTargetingRuntime targetingRuntime = new AirTargetingRuntime();
   private final AirNavigationRuntime navigationRuntime = new AirNavigationRuntime();
   private final AirCommandBuffer commandBuffer = new AirCommandBuffer();
   private final AirActuator actuator = new BasicAirActuator();
   private final AirArsenal arsenal;
   private AirTreeDefinition activeTreeDefinition;
   private AirTreeConfigSchema activeConfigSchema = new AirTreeConfigSchema("uninitialized", List.of());
   private AirTreeConfig activeConfig = new AirTreeConfig();
   private final AirTreeConfig runtimeOverrides = new AirTreeConfig();
   private List<AirConfigScope> activeModuleScopes = List.of();
   private long appliedPersistedConfigRevision = Long.MIN_VALUE;
   private String treeTypeId = "basic_bomb_cycle";
   private String debugTargetName = "";
   private String debugThreatTargetName = "";
   private boolean manual = false;
   private double speed = 0.0;

   public AiAirBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.arsenal = AIBlockNetworkAirArsenal.of(this);
      this.debugTrace = new AirDebugTraceService("ai_air@" + Digest.digest(pos.m_121878_()));
      this.debugRender = new AIDebugRenderService("ai_air@" + Digest.digest(pos.m_121878_()));
      this.registerString(this::treeTypeId, this::setTreeTypeId, EXP_TREE_TYPE);
      this.registerString(this::debugTargetName, this::setDebugTargetName, EXP_DEBUG_TARGET);
      this.registerString(this::debugThreatTargetName, this::setDebugThreatTargetName, EXP_DEBUG_THREAT_TARGET);
      this.targetingRuntime.setCandidateProvider(new BasicWorldTargetCandidateProvider());
   }

   @Override
   protected BehaviorTree constructAI() {
      this.decisionRuntime.clearTargetingScoreModifiers();
      AirBehaviorTreeFactory factory = AirBehaviorTreeRegistry.resolve(this.treeTypeId);
      this.activeTreeDefinition = factory.build(this.decisionRuntime);
      AirTreeConfigSchema treeSchema = AirTreeConfigSchemaExporter.export(this.activeTreeDefinition);
      this.activeModuleScopes = this.collectModuleScopes();
      List<AirTreeConfigField> mergedFields = new ArrayList<>(treeSchema.fields());
      mergedFields.addAll(AirConfigScopeSchemaExporter.export(this.activeModuleScopes));
      this.activeConfigSchema = new AirTreeConfigSchema(treeSchema.typeId(), mergedFields);
      AirTreeConfig defaultConfig = this.activeConfigSchema.toDefaultConfig();
      this.overlayKnownKeys(this.resolvePersistedConfig(), defaultConfig);
      this.overlayKnownKeys(this.runtimeOverrides, defaultConfig);
      this.activeConfig = defaultConfig;
      this.appliedPersistedConfigRevision = AIServer.AIR_CONFIGS.revision();
      AirParamBinder.bind(this.activeTreeDefinition, this.activeConfig);
      AirConfigScopeBinder.bind(this.activeModuleScopes, this.activeConfig);
      return new BehaviorTree(this.activeTreeDefinition.rootNode());
   }

   @Override
   protected void tickAI() {
      this.refreshPersistedConfigIfNeeded();
      AirSenseFrame sense = this.sensor.sample(this);
      AirPerception perception = new AirPerception(this.avoidancePerceptor.sample(this, sense));
      this.debugTrace.beginTick(sense.gameTick());
      this.debugRender.beginTick(sense.gameTick());
      this.targetingRuntime.beginTick(this, sense, perception);
      this.decisionRuntime.beginTick(this, sense, perception, this.targetingRuntime, this.navigationRuntime);
      this.navigationRuntime.beginTick(this, sense, this.targetingRuntime.frame(), perception, this.decisionRuntime.navigationExtraContext());
      super.tickAI();
      this.commandBuffer.clear();
      this.navigationRuntime.apply(this.commandBuffer);
      this.finalAvoidanceProcessor.apply(this, sense, perception, this.navigationRuntime.frame(), this.commandBuffer);
      this.dispatchRequests(this.navigationRuntime.requests());
      this.actuator.apply(this.commandBuffer, this);
      this.tickFlight();
      this.debugRender.flush();
   }

   @Override
   protected void onDiscardInternal() {
      this.navigationRuntime.close();
   }

   public AirTreeConfigSchema exportedConfigSchema() {
      return this.activeConfigSchema;
   }

   public AirTreeConfig exportedConfigValues() {
      return this.activeConfig.copy();
   }

   public void setConfigValue(String key, double value) {
      this.runtimeOverrides.set(key, value);
      this.activeConfig.set(key, value);
      this.rebindConfig();
   }

   public void setConfigValue(String key, boolean value) {
      this.runtimeOverrides.set(key, value);
      this.activeConfig.set(key, value);
      this.rebindConfig();
   }

   public void setConfigValue(String key, String value) {
      this.runtimeOverrides.set(key, value);
      this.activeConfig.set(key, value);
      this.rebindConfig();
   }

   public void rebindConfig() {
      if (this.activeTreeDefinition != null) {
         AirParamBinder.bind(this.activeTreeDefinition, this.activeConfig);
         AirConfigScopeBinder.bind(this.activeModuleScopes, this.activeConfig);
      }
   }

   public AirTargetingRuntime targetingRuntime() {
      return this.targetingRuntime;
   }

   public void setTargetCandidateProvider(AirTargetCandidateProvider candidateProvider) {
      this.targetingRuntime.setCandidateProvider(candidateProvider);
   }

   public AirNavigationRuntime navigationRuntime() {
      return this.navigationRuntime;
   }

   public AirDebugTraceService debugTrace() {
      return this.debugTrace;
   }

   public AIDebugRenderService debugRender() {
      return this.debugRender;
   }

   public int debugTraceLevel() {
      return this.debugTrace.level();
   }

   public void setDebugTraceLevel(int level) {
      this.debugTrace.setLevel(level);
   }

   public int debugRenderLevel() {
      return this.debugRender.level();
   }

   public void setDebugRenderLevel(int level) {
      this.debugRender.setLevel(level);
   }

   public void setDebugRenderChannelEnabled(AIDebugRenderChannel channel, boolean enabled) {
      this.debugRender.enable(channel, enabled);
   }

   public Optional<IAirParamsContext> controlParams() {
      return Optional.ofNullable(this.controlParamsRef.get());
   }

   public String treeTypeId() {
      return this.treeTypeId;
   }

   public void setTreeTypeId(String treeTypeId) {
      if (treeTypeId != null && !treeTypeId.isBlank()) {
         String normalized = treeTypeId.trim();
         if (!this.treeTypeId.equals(normalized)) {
            this.treeTypeId = normalized;
            this.reloadConfigs();
         }
      }
   }

   public void reloadConfigs() {
      if (this.ai != null && this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.clearAIStorage();
         this.ai = this.constructAI();
      }
   }

   public String debugTargetName() {
      return this.debugTargetName;
   }

   public void setDebugTargetName(String debugTargetName) {
      String normalized = debugTargetName == null ? "" : debugTargetName.trim();
      if (!this.debugTargetName.equals(normalized)) {
         this.debugTargetName = normalized;
         this.targetingRuntime.requestRefresh();
      }
   }

   public String debugThreatTargetName() {
      return this.debugThreatTargetName;
   }

   public void setDebugThreatTargetName(String debugThreatTargetName) {
      String normalized = debugThreatTargetName == null ? "" : debugThreatTargetName.trim();
      if (!this.debugThreatTargetName.equals(normalized)) {
         this.debugThreatTargetName = normalized;
         this.targetingRuntime.requestRefresh();
      }
   }

   public AirArsenal arsenal() {
      return this.arsenal;
   }

   public AirWeaponView selectWeapon(AirWeaponRole role) {
      return this.arsenal.select(role, WEAPON_SELECTION);
   }

   public AirWeaponView selectBombWeapon() {
      return this.selectWeapon(AirWeaponRole.BOMB);
   }

   public AirWeaponView selectRocketWeapon() {
      return this.selectWeapon(AirWeaponRole.ROCKET);
   }

   public AirWeaponView selectTorpedoWeapon() {
      return this.selectWeapon(AirWeaponRole.TORPEDO);
   }

   public AirWeaponView selectBouncerWeapon() {
      return this.selectWeapon(AirWeaponRole.BOUNCER);
   }

   public int bombWeaponCooldown() {
      AirWeaponView weapon = this.selectBombWeapon();
      return weapon == null ? Integer.MAX_VALUE : Math.max(0, weapon.readiness().cooldownTicks());
   }

   @Override
   public void setManual(boolean isManual) {
      this.manual = isManual;
   }

   @Override
   public void overrideTargetDirection(Vector3dc directionWc) {
      if (directionWc != null) {
         this.currentTargetDirection.set(directionWc);
      }
   }

   @Override
   public void overrideTargetDirectionX(double x) {
      this.currentTargetDirection.x = x;
   }

   @Override
   public void overrideTargetDirectionY(double y) {
      this.currentTargetDirection.y = y;
   }

   @Override
   public void overrideTargetDirectionZ(double z) {
      this.currentTargetDirection.z = z;
   }

   @Override
   public void rollManual(double rollOmega) {
      this.currentYPR.z = rollOmega;
   }

   @Override
   public void yawManual(double yawOmega) {
      this.currentYPR.x = yawOmega;
   }

   @Override
   public void pitchManual(double pitchOmega) {
      this.currentYPR.y = pitchOmega;
   }

   @Override
   public void setSpeed(double speed) {
      this.speed = speed;
   }

   @Override
   public Vector3dc currentDirection() {
      return this.currentTargetDirection;
   }

   private List<AirConfigScope> collectModuleScopes() {
      List<AirConfigScope> scopes = new ArrayList<>();
      scopes.addAll(AirConfigScopeCollector.collect(this.avoidancePerceptor));
      scopes.addAll(AirConfigScopeCollector.collect(this.finalAvoidanceProcessor));
      scopes.addAll(AirConfigScopeCollector.collect(this.targetingRuntime));
      scopes.addAll(AirConfigScopeCollector.collect(this.navigationRuntime));
      return List.copyOf(scopes);
   }

   private void tickFlight() {
      this.controlParamsRef.set(null);
      this.aiNetwork().ifPresent(network -> network.forEachObject(AIFlightBlockEntity.class, flight -> {
            flight.setManual(this.manual);
            flight.yawManual(this.currentYPR.x);
            flight.pitchManual(this.currentYPR.y);
            flight.rollManual(this.currentYPR.z);
            flight.overrideTargetDirection(this.currentTargetDirection);
            flight.setSpeed(this.speed);
            this.controlParamsRef.set(flight);
         }));
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeListenGame();
   }

   @EventListener
   private void onReloadConfig(AIConfigReloadEvent event) {
      this.reloadConfigs();
   }

   private void dispatchRequests(List<AirIntentRequest> requests) {
      for (AirIntentRequest request : requests) {
         if (request instanceof RequestBombRelease bombRelease) {
            this.releaseBomb(bombRelease);
         }

         if (request instanceof RequestWeaponRelease weaponRelease) {
            this.releaseWeapon(weaponRelease);
         }
      }
   }

   private boolean releaseBomb(RequestBombRelease request) {
      return this.arsenal.tryFireAt(request.weaponId(), request.directionInShip());
   }

   private boolean releaseWeapon(RequestWeaponRelease request) {
      return this.arsenal.tryFireAt(request.weaponId(), request.directionInShip());
   }

   private AirTreeConfig resolvePersistedConfig() {
      return this.f_58857_ != null && !this.f_58857_.f_46443_
         ? AIServer.AIR_CONFIGS.configFor(this.treeTypeId).orElseGet(AirTreeConfig::new)
         : new AirTreeConfig();
   }

   private void overlayKnownKeys(AirTreeConfig source, AirTreeConfig target) {
      if (source != null && !source.isEmpty()) {
         Set<String> knownKeys = new HashSet<>();

         for (AirTreeConfigField field : this.activeConfigSchema.fields()) {
            knownKeys.add(field.key());
         }

         source.values().forEach((key, value) -> {
            if (knownKeys.contains(key)) {
               target.set(key, value);
            }
         });
      }
   }

   private void refreshPersistedConfigIfNeeded() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         long currentRevision = AIServer.AIR_CONFIGS.revision();
         if (currentRevision != this.appliedPersistedConfigRevision && this.ai != null) {
            TaovDebugUtils.LOGGER.info("[AiAir] detected config revision change, rebuilding tree");
            this.ai = this.constructAI();
         }
      }
   }
}
