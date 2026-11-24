package com.verr1.taov.experimental;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.taov.blocks.TaovAIBase;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;
import com.verr1.taov.experimental.act.AirActuator;
import com.verr1.taov.experimental.act.BasicAirActuator;
import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.config.AirConfigScope;
import com.verr1.taov.experimental.decide.config.AirConfigScopeBinder;
import com.verr1.taov.experimental.decide.config.AirConfigScopeSchemaExporter;
import com.verr1.taov.experimental.decide.config.AirParamBinder;
import com.verr1.taov.experimental.decide.config.AirTreeConfig;
import com.verr1.taov.experimental.decide.config.AirTreeConfigField;
import com.verr1.taov.experimental.decide.config.AirTreeConfigSchema;
import com.verr1.taov.experimental.decide.config.AirTreeConfigSchemaExporter;
import com.verr1.taov.experimental.decide.post.AirCollisionAvoidancePostProcessor;
import com.verr1.taov.experimental.decide.post.AirDecisionPostProcessor;
import com.verr1.taov.experimental.decide.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental.decide.tree.AirBehaviorTreeRegistry;
import com.verr1.taov.experimental.decide.tree.AirTreeDefinition;
import com.verr1.taov.experimental.perception.AirPerceptionFrame;
import com.verr1.taov.experimental.perception.AirPerceptionSource;
import com.verr1.taov.experimental.perception.BasicAirPerceptionSource;
import com.verr1.taov.experimental.sense.AirSenseFrame;
import com.verr1.taov.experimental.sense.AirSenseSource;
import com.verr1.taov.experimental.sense.BasicAirSenseSource;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AiAirBlockEntity extends TaovAIBase implements IAirControlContext {
   private static final NetworkKey EXP_TREE_TYPE = NetworkKey.create("exp_air_tree_type");
   private final AtomicReference<IAirParamsContext> controlParamsRef = new AtomicReference<>(null);
   private final Vector3d currentTargetDirection = new Vector3d(0.0, 0.0, 1.0);
   private final Vector3d currentYPR = new Vector3d();
   private final AirDecisionRuntime decisionRuntime = new AirDecisionRuntime();
   private final AirSenseSource senseSource = new BasicAirSenseSource();
   private final AirPerceptionSource perceptionSource = new BasicAirPerceptionSource();
   private final AirDecisionPostProcessor postProcessor = new AirCollisionAvoidancePostProcessor();
   private final AirActuator actuator = new BasicAirActuator();
   private AirTreeDefinition activeTreeDefinition;
   private AirTreeConfigSchema activeConfigSchema = new AirTreeConfigSchema("uninitialized", List.of());
   private AirTreeConfig activeConfig = new AirTreeConfig();
   private List<AirConfigScope> activeModuleScopes = List.of();
   private String treeTypeId = "basic_altitude_guard";
   private boolean manual = false;
   private double speed = 0.0;

   public AiAirBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerString(this::treeTypeId, this::setTreeTypeId, EXP_TREE_TYPE);
      this.registerBoolean(this::manual, this::setManual, TaovNetKeys.MANUAL);
      this.registerDouble(this::speed, this::setSpeed, TaovNetKeys.IDEAL_SPEED);
   }

   @Override
   protected BehaviorTree constructAI() {
      AirBehaviorTreeFactory factory = AirBehaviorTreeRegistry.resolve(this.treeTypeId);
      this.activeTreeDefinition = factory.build(this.decisionRuntime);
      AirTreeConfigSchema treeSchema = AirTreeConfigSchemaExporter.export(this.activeTreeDefinition);
      this.activeModuleScopes = this.collectModuleScopes();
      List<AirTreeConfigField> mergedFields = new ArrayList<>(treeSchema.fields());
      mergedFields.addAll(AirConfigScopeSchemaExporter.export(this.activeModuleScopes));
      this.activeConfigSchema = new AirTreeConfigSchema(treeSchema.typeId(), mergedFields);
      AirTreeConfig defaultConfig = this.activeConfigSchema.toDefaultConfig();
      this.activeConfig.values().forEach(defaultConfig::set);
      this.activeConfig = defaultConfig;
      AirParamBinder.bind(this.activeTreeDefinition, this.activeConfig);
      AirConfigScopeBinder.bind(this.activeModuleScopes, this.activeConfig);
      return new BehaviorTree(this.activeTreeDefinition.rootNode());
   }

   @Override
   protected void tickAI() {
      AirSenseFrame sense = this.senseSource.sample(this);
      AirPerceptionFrame perception = this.perceptionSource.sample(this, sense);
      this.decisionRuntime.beginTick(sense, perception);
      super.tickAI();
      this.postProcessor.apply(this.decisionRuntime, this);
      this.actuator.apply(this.decisionRuntime.commands(), this);
      this.tickFlight();
   }

   protected void tickFlight() {
      this.aiNetwork().ifPresent(n -> n.forEachObject(AIFlightBlockEntity.class, flight -> {
            flight.setManual(this.manual);
            flight.yawManual(this.currentYPR.x);
            flight.pitchManual(this.currentYPR.y);
            flight.rollManual(this.currentYPR.z);
            flight.overrideTargetDirection(this.currentTargetDirection);
            flight.setSpeed(this.speed);
            this.controlParamsRef.set(flight);
         }));
   }

   public AirTreeConfigSchema exportedConfigSchema() {
      return this.activeConfigSchema;
   }

   public AirTreeConfig exportedConfigValues() {
      return this.activeConfig.copy();
   }

   public void setConfigValue(String key, double value) {
      this.activeConfig.set(key, value);
      this.rebindConfig();
   }

   public void setConfigValue(String key, boolean value) {
      this.activeConfig.set(key, value);
      this.rebindConfig();
   }

   public void setConfigValue(String key, String value) {
      this.activeConfig.set(key, value);
      this.rebindConfig();
   }

   public void rebindConfig() {
      if (this.activeTreeDefinition != null) {
         AirParamBinder.bind(this.activeTreeDefinition, this.activeConfig);
         AirConfigScopeBinder.bind(this.activeModuleScopes, this.activeConfig);
      }
   }

   private List<AirConfigScope> collectModuleScopes() {
      List<AirConfigScope> scopes = new ArrayList<>();
      scopes.addAll(this.perceptionSource.configScopes());
      scopes.addAll(this.postProcessor.configScopes());
      return List.copyOf(scopes);
   }

   public Optional<IAirParamsContext> controlParams() {
      return Optional.ofNullable(this.controlParamsRef.get());
   }

   public String treeTypeId() {
      return this.treeTypeId;
   }

   public void setTreeTypeId(String treeTypeId) {
      if (treeTypeId != null && !treeTypeId.isBlank()) {
         this.treeTypeId = treeTypeId;
         if (this.ai != null && this.f_58857_ != null && !this.f_58857_.f_46443_) {
            this.ai = this.constructAI();
         }
      }
   }

   public boolean manual() {
      return this.manual;
   }

   public double speed() {
      return this.speed;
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
}
