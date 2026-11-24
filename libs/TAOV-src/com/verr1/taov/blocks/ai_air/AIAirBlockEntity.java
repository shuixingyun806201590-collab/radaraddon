package com.verr1.taov.blocks.ai_air;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.TaovAIBase;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;
import com.verr1.taov.foundation.ai.air.AttackAirAction;
import com.verr1.taov.foundation.ai.air.CruiseAnchorAction;
import com.verr1.taov.foundation.ai.air.CruiseToAction;
import com.verr1.taov.foundation.ai.air.TestPivotAction;
import com.verr1.taov.foundation.ai.air.chase.FlatAAChaseAction;
import com.verr1.taov.foundation.ai.air.chase.FlatChaseEnterAction;
import com.verr1.taov.foundation.ai.air.chase.FlatChaseLeaveAction;
import com.verr1.taov.foundation.ai.air.chase.FlatEvadeUpAction;
import com.verr1.taov.foundation.ai.air.chase.FlatRocketChaseAction;
import com.verr1.taov.foundation.ai.air.conditions.AttackFlatOrAirCondition;
import com.verr1.taov.foundation.ai.air.conditions.AttackOrCruiseCondition;
import com.verr1.taov.foundation.ai.air.conditions.CruiseToOrAnchorCondition;
import com.verr1.taov.foundation.ai.air.conditions.FlatChaseOrTossCondition;
import com.verr1.taov.foundation.ai.air.conditions.RocketChaseOrAAChaseCondition;
import com.verr1.taov.foundation.ai.air.cycle.FlatAdjustAction;
import com.verr1.taov.foundation.ai.air.cycle.FlatArsenalAction;
import com.verr1.taov.foundation.ai.air.cycle.FlatEnterAction;
import com.verr1.taov.foundation.ai.air.cycle.FlatLeaveAction;
import com.verr1.taov.foundation.ai.context.IWorldContext;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.config.IAirAIDiveConfig;
import com.verr1.taov.foundation.ai.context.air.config.IAirAIFlatConfig;
import com.verr1.taov.foundation.ai.context.air.config.IAirChaseConfig;
import com.verr1.taov.foundation.ai.context.air.config.IAirSpaceConfig;
import com.verr1.taov.foundation.ai.context.air.config.ICruiseAnchorConfig;
import com.verr1.taov.foundation.ai.context.air.config.ITossConfig;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.AIAirPlant;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.Selector;
import com.verr1.taov.unstable.ai.core.nodes.Sequence;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AIAirBlockEntity
   extends TaovAIBase
   implements IAirControlContext,
   IWorldContext,
   IAirAIFlatConfig,
   IPlant,
   IAirSpaceConfig,
   IAirAIDiveConfig,
   ICruiseAnchorConfig,
   IAirChaseConfig,
   ITossConfig {
   private final TaovAirAwareness awareness = new TaovAirAwareness(this);
   private double speed = 0.0;
   private boolean dive = false;
   private double leaveDistance = 400.0;
   private double closeFlatRate = 0.7;
   private double closeDiveRate = 0.4;
   private double leaveHeight = 50.0;
   private double closeFlatHeight = 20.0;
   private double closeDiveHeight = 70.0;
   private double finalHeight = 20.0;
   private double diveAimHeight = 15.0;
   private double diveLowHeight = 20.0;
   private double diveLoweringStart = 20.0;
   private double diveCloseRange = 30.0;
   private double diveClosingStart = 60.0;
   private double attackSafeHeight = 40.0;
   private double escapeSafeHeight = 90.0;
   private double attackAggressiveStart = 0.95;
   private double attackPassiveStart = 0.55;
   private double attackAggressivePivot = 0.9;
   private double attackPassivePivot = 0.45;
   private double escapeAggressiveStart = 0.95;
   private double escapePassiveStart = 0.45;
   private double escapeMaxAggressivePivot = 0.85;
   private double escapeMinAggressivePivot = 0.35;
   private double escapePassivePivot = 0.15;
   private double evadeOmegaMin = 0.5;
   private double evadeOmegaMax = 1.0;
   private double evadeChangeChance = 0.5;
   private double aimExtrapolate = 0.0;
   private double heuristicDist = 200.0;
   private double closingSoftenPower = 1.5;
   private double minRw = 0.2;
   private double maxRw = 0.6;
   private double pvtDegree = 30.0;
   private double axisTol = 20.0;
   private double perpTol = 10.0;
   private double torpedoPredictHitTime = 10.0;
   private double bouncerPredictHitTime = 6.0;
   private double chaseSafeDistance = 30.0;
   private double evadeUpHeight = 60.0;
   private double evadeChaseHeight = 20.0;
   private double evadeEnterHeight = 20.0;
   private double chaseLeaveHeight = 40.0;
   private double chaseLeaveDistance = 200.0;
   private final AtomicReference<IAirParamsContext> controlParamsRef = new AtomicReference<>(null);
   private final Vector3d currentTargetDirection = new Vector3d();
   private final Vector3d currentYPR = new Vector3d();
   private boolean isManual = false;
   public final TestPivotAction action = new TestPivotAction(this, this.awareness, this);
   public final AIAirPlant plant = new AIAirPlant(this);

   public AIAirBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerString(this::debugTargetName, this::setDebugTargetName, TaovNetKeys.DB_TARGET);
      this.registerDouble(this::speed, this::setSpeed, TaovNetKeys.IDEAL_SPEED);
      this.registerBoolean(this::dive, this::setDive, TaovNetKeys.DIVE);
      this.registerDouble(this::leaveDistance, this::setLeaveDistance, TaovNetKeys.LEAVE_DISTANCE);
      this.registerDouble(this::closeFlatRate, this::setCloseFlatRate, TaovNetKeys.CLOSE_FLAT_RATE);
      this.registerDouble(this::closeDiveRate, this::setCloseDiveRate, TaovNetKeys.CLOSE_DIVE_RATE);
      this.registerDouble(this::chaseLeaveHeight, this::setLeaveHeight, TaovNetKeys.LEAVE_HEIGHT);
      this.registerDouble(this::closeFlatHeight, this::setCloseFlatHeight, TaovNetKeys.CLOSE_FLAT_HEIGHT);
      this.registerDouble(this::closeDiveHeight, this::setCloseDiveHeight, TaovNetKeys.CLOSE_DIVE_HEIGHT);
      this.registerDouble(this::finalHeight, this::setFinalHeight, TaovNetKeys.FINAL_HEIGHT);
      this.registerDouble(this::diveAimHeight, this::setDiveAimHeight, TaovNetKeys.DIVE_AIM_HEIGHT);
      this.registerDouble(this::diveLowHeight, this::setDiveLowHeight, TaovNetKeys.DIVE_LOW_HEIGHT);
      this.registerDouble(this::diveLoweringStart, this::setDiveLoweringStart, TaovNetKeys.DIVE_LOWERING_START);
      this.registerDouble(this::diveCloseRange, this::setDiveCloseRange, TaovNetKeys.DIVE_CLOSE_RANGE);
      this.registerDouble(this::diveClosingStart, this::setDiveClosingStart, TaovNetKeys.DIVE_CLOSING_START);
      this.registerDouble(this::attackSafeHeight, this::setAttackSafeHeight, TaovNetKeys.ATTACK_SAFE_HEIGHT);
      this.registerDouble(this::escapeSafeHeight, this::setEscapeSafeHeight, TaovNetKeys.ESCAPE_SAFE_HEIGHT);
      this.registerDouble(this::attackAggressiveStart, this::setAttackAggressiveStart, TaovNetKeys.ATTACK_AGGRESSIVE_START);
      this.registerDouble(this::attackPassiveStart, this::setAttackPassiveStart, TaovNetKeys.ATTACK_PASSIVE_START);
      this.registerDouble(this::attackAggressivePivot, this::setAttackAggressivePivot, TaovNetKeys.ATTACK_AGGRESSIVE_PIVOT);
      this.registerDouble(this::attackPassivePivot, this::setAttackPassivePivot, TaovNetKeys.ATTACK_PASSIVE_PIVOT);
      this.registerDouble(this::escapeAggressiveStart, this::setEscapeAggressiveStart, TaovNetKeys.ESCAPE_AGGRESSIVE_START);
      this.registerDouble(this::escapePassiveStart, this::setEscapePassiveStart, TaovNetKeys.ESCAPE_PASSIVE_START);
      this.registerDouble(this::escapeMaxAggressivePivot, this::setEscapeMaxAggressivePivot, TaovNetKeys.ESCAPE_MAX_AGGRESSIVE_PIVOT);
      this.registerDouble(this::escapeMinAggressivePivot, this::setEscapeMinAggressivePivot, TaovNetKeys.ESCAPE_MIN_AGGRESSIVE_PIVOT);
      this.registerDouble(this::escapePassivePivot, this::setEscapePassivePivot, TaovNetKeys.ESCAPE_PASSIVE_PIVOT);
      this.registerDouble(this::evadeOmegaMin, this::setEvadeOmegaMin, TaovNetKeys.EVADE_OMEGA_MIN);
      this.registerDouble(this::evadeOmegaMax, this::setEvadeOmegaMax, TaovNetKeys.EVADE_OMEGA_MAX);
      this.registerDouble(this::evadeChangeChance, this::setEvadeChangeChance, TaovNetKeys.EVADE_CHANGE_CHANCE);
      this.registerDouble(this::aimExtrapolate, this::setAimExtrapolate, TaovNetKeys.AIM_EXTRAPOLATE);
      this.registerDouble(this::heuristicDist, this::setHeuristicDist, TaovNetKeys.HEURISTIC_DIST);
      this.registerDouble(this::closingSoftenPower, this::setClosingSoftenPower, TaovNetKeys.CLOSING_SOFTEN_POWER);
      this.registerDouble(this::minRw, this::setMinRw, TaovNetKeys.MIN_RW);
      this.registerDouble(this::maxRw, this::setMaxRw, TaovNetKeys.MAX_RW);
      this.registerDouble(this::pvtDegree, this::setPvtDegree, TaovNetKeys.PVT_DEGREE);
      this.registerDouble(this::axisTol, this::setAxisTol, TaovNetKeys.AXIS_TOL);
      this.registerDouble(this::perpTol, this::setPerpTol, TaovNetKeys.PERP_TOL);
      this.registerDouble(this::torpedoPredictHitTime, this::setTorpedoPredictHitTime, TaovNetKeys.TORPEDO_TIME);
      this.registerDouble(this::bouncerPredictHitTime, this::setBouncerPredictHitTime, TaovNetKeys.BOUNCER_TIME);
      this.registerDouble(this::chaseSafeDistance, this::setChaseSafeDistance, TaovNetKeys.CHASE_SAFE_DISTANCE);
      this.registerDouble(this::evadeUpHeight, this::setEvadeUpHeight, TaovNetKeys.EVADE_UP_HEIGHT);
      this.registerDouble(this::evadeChaseHeight, this::setEvadeChaseHeight, TaovNetKeys.EVADE_CHASE_HEIGHT);
      this.registerDouble(this::evadeEnterHeight, this::setEvadeEnterHeight, TaovNetKeys.EVADE_ENTER_HEIGHT);
      this.registerDouble(this::chaseLeaveHeight, this::setChaseLeaveHeight, TaovNetKeys.CHASE_LEAVE_HEIGHT);
      this.registerDouble(this::chaseLeaveDistance, this::setChaseLeaveDistance, TaovNetKeys.CHASE_LEAVE_DISTANCE);
   }

   @Override
   protected BehaviorTree constructAI() {
      return new BehaviorTree(
         new Always(
            new ThenUntilElse(
               new AttackOrCruiseCondition(this.awareness),
               new ThenUntilElse(
                  new AttackFlatOrAirCondition(this.awareness),
                  new ThenUntilElse(
                     new FlatChaseOrTossCondition(this.awareness),
                     new Selector()
                        .addChild(
                           new Node[]{
                              new ThenUntilElse(
                                 new RocketChaseOrAAChaseCondition(this.awareness),
                                 new FlatRocketChaseAction(this, this.awareness, this, this, this),
                                 new Inverter(new RocketChaseOrAAChaseCondition(this.awareness)),
                                 new FlatAAChaseAction(this, this.awareness, this, this, this)
                              ),
                              new Sequence()
                                 .addChild(
                                    new Node[]{
                                       new FlatChaseLeaveAction(this, this.awareness, this),
                                       new FlatEvadeUpAction(this, this.awareness, this),
                                       new FlatChaseEnterAction(this, this.awareness, this)
                                    }
                                 )
                           }
                        ),
                     new Inverter(new FlatChaseOrTossCondition(this.awareness)),
                     new Sequence()
                        .addChild(
                           new Node[]{
                              new FlatLeaveAction(this, this.awareness, this),
                              new FlatArsenalAction(this.awareness),
                              new FlatEnterAction(this, this.awareness, this),
                              new FlatAdjustAction(this, this.awareness, this, this, this)
                           }
                        )
                  ),
                  new Inverter(new AttackFlatOrAirCondition(this.awareness)),
                  new AttackAirAction(this, this.awareness, this)
               ),
               new Inverter(new AttackOrCruiseCondition(this.awareness)),
               new ThenUntilElse(
                  new CruiseToOrAnchorCondition(this.awareness),
                  new CruiseToAction(this.awareness, this),
                  new Inverter(new CruiseToOrAnchorCondition(this.awareness)),
                  new CruiseAnchorAction(this.awareness, this, this)
               )
            )
         )
      );
   }

   public TaovAirAwareness awareness() {
      return this.awareness;
   }

   protected void tickFlight() {
      this.aiNetwork().ifPresent(n -> n.forEachObject(AIFlightBlockEntity.class, flight -> {
            flight.setManual(this.isManual);
            flight.yawManual(this.currentYPR.x);
            flight.pitchManual(this.currentYPR.y);
            flight.rollManual(this.currentYPR.z);
            flight.overrideTargetDirection(this.currentTargetDirection);
            flight.setSpeed(this.speed);
            this.controlParamsRef.set(flight);
         }));
   }

   protected void forceSpeed(double speed) {
      this.aiNetwork().ifPresent(n -> n.forEachObject(AIFlightBlockEntity.class, flight -> flight.setIdealSpeed(speed)));
   }

   @Override
   protected void tickAI() {
      super.tickAI();
      this.awareness.tick();
      this.tickFlight();
   }

   protected void tickDebugAttachment() {
      if (!this.isAI()) {
         this.aiNetwork().ifPresent(AIBlockNetwork::tick);
      }
   }

   public Optional<IAirParamsContext> controlParams() {
      IAirParamsContext params = this.controlParamsRef.get();
      return Optional.ofNullable(params);
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.tickDebugAttachment();
   }

   public void removeServer() {
      super.removeServer();
   }

   @Override
   public void setManual(boolean isManual) {
      this.isManual = isManual;
   }

   @Override
   public void overrideTargetDirection(Vector3dc directionWc) {
      this.currentTargetDirection.set(MathUtils.nonNan(directionWc));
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
   public Vector3dc currentDirection() {
      return this.currentTargetDirection;
   }

   public double speed() {
      return this.speed;
   }

   public String debugTargetName() {
      return this.awareness.debugTargetName();
   }

   public void setDebugTargetName(String debugTargetName) {
      this.awareness.setDebugTargetName(debugTargetName);
   }

   @Override
   public Level world() {
      return this.f_58857_;
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   @Override
   public boolean dive() {
      return this.dive;
   }

   @Override
   public double leaveDistance() {
      return this.leaveDistance;
   }

   public void setLeaveDistance(double leaveDistance) {
      this.leaveDistance = leaveDistance;
   }

   @Override
   public double closeFlatRate() {
      return this.closeFlatRate;
   }

   public void setCloseFlatRate(double closeFlatRate) {
      this.closeFlatRate = closeFlatRate;
   }

   @Override
   public double closeDiveRate() {
      return this.closeDiveRate;
   }

   public void setCloseDiveRate(double closeDiveRate) {
      this.closeDiveRate = closeDiveRate;
   }

   @Override
   public double leaveHeight() {
      return this.leaveHeight;
   }

   public void setLeaveHeight(double leaveHeight) {
      this.leaveHeight = leaveHeight;
   }

   @Override
   public double closeFlatHeight() {
      return this.closeFlatHeight;
   }

   public void setCloseFlatHeight(double closeFlatHeight) {
      this.closeFlatHeight = closeFlatHeight;
   }

   @Override
   public double closeDiveHeight() {
      return this.closeDiveHeight;
   }

   public void setCloseDiveHeight(double closeDiveHeight) {
      this.closeDiveHeight = closeDiveHeight;
   }

   @Override
   public double finalHeight() {
      return this.finalHeight;
   }

   public void setFinalHeight(double finalHeight) {
      this.finalHeight = finalHeight;
   }

   @Override
   public void setDive(boolean dive) {
      this.dive = dive;
   }

   @Override
   public double diveAimHeight() {
      return this.diveAimHeight;
   }

   public void setDiveAimHeight(double diveAimHeight) {
      this.diveAimHeight = diveAimHeight;
   }

   @Override
   public double diveLowHeight() {
      return this.diveLowHeight;
   }

   public void setDiveLowHeight(double diveLowHeight) {
      this.diveLowHeight = diveLowHeight;
   }

   @Override
   public double diveLoweringStart() {
      return this.diveLoweringStart;
   }

   public void setDiveLoweringStart(double diveLoweringStart) {
      this.diveLoweringStart = diveLoweringStart;
   }

   @Override
   public double diveCloseRange() {
      return this.diveCloseRange;
   }

   public void setDiveCloseRange(double diveCloseRange) {
      this.diveCloseRange = diveCloseRange;
   }

   @Override
   public double diveClosingStart() {
      return this.diveClosingStart;
   }

   public void setDiveClosingStart(double diveClosingStart) {
      this.diveClosingStart = diveClosingStart;
   }

   @Override
   public double attackSafeHeight() {
      return this.attackSafeHeight;
   }

   public void setAttackSafeHeight(double attackSafeHeight) {
      this.attackSafeHeight = attackSafeHeight;
   }

   @Override
   public double escapeSafeHeight() {
      return this.escapeSafeHeight;
   }

   public void setEscapeSafeHeight(double escapeSafeHeight) {
      this.escapeSafeHeight = escapeSafeHeight;
   }

   @Override
   public double attackAggressiveStart() {
      return this.attackAggressiveStart;
   }

   public void setAttackAggressiveStart(double attackAggressiveStart) {
      this.attackAggressiveStart = attackAggressiveStart;
   }

   @Override
   public double attackPassiveStart() {
      return this.attackPassiveStart;
   }

   public void setAttackPassiveStart(double attackPassiveStart) {
      this.attackPassiveStart = attackPassiveStart;
   }

   @Override
   public double attackAggressivePivot() {
      return this.attackAggressivePivot;
   }

   public void setAttackAggressivePivot(double attackAggressivePivot) {
      this.attackAggressivePivot = attackAggressivePivot;
   }

   @Override
   public double attackPassivePivot() {
      return this.attackPassivePivot;
   }

   public void setAttackPassivePivot(double attackPassivePivot) {
      this.attackPassivePivot = attackPassivePivot;
   }

   @Override
   public double escapeAggressiveStart() {
      return this.escapeAggressiveStart;
   }

   public void setEscapeAggressiveStart(double escapeAggressiveStart) {
      this.escapeAggressiveStart = escapeAggressiveStart;
   }

   @Override
   public double escapePassiveStart() {
      return this.escapePassiveStart;
   }

   public void setEscapePassiveStart(double escapePassiveStart) {
      this.escapePassiveStart = escapePassiveStart;
   }

   @Override
   public double escapeMaxAggressivePivot() {
      return this.escapeMaxAggressivePivot;
   }

   public void setEscapeMaxAggressivePivot(double escapeMaxAggressivePivot) {
      this.escapeMaxAggressivePivot = escapeMaxAggressivePivot;
   }

   @Override
   public double escapeMinAggressivePivot() {
      return this.escapeMinAggressivePivot;
   }

   public void setEscapeMinAggressivePivot(double escapeMinAggressivePivot) {
      this.escapeMinAggressivePivot = escapeMinAggressivePivot;
   }

   @Override
   public double escapePassivePivot() {
      return this.escapePassivePivot;
   }

   public void setEscapePassivePivot(double escapePassivePivot) {
      this.escapePassivePivot = escapePassivePivot;
   }

   @Override
   public double evadeOmegaMin() {
      return this.evadeOmegaMin;
   }

   public void setEvadeOmegaMin(double evadeOmegaMin) {
      this.evadeOmegaMin = evadeOmegaMin;
   }

   @Override
   public double evadeOmegaMax() {
      return this.evadeOmegaMax;
   }

   public void setEvadeOmegaMax(double evadeOmegaMax) {
      this.evadeOmegaMax = evadeOmegaMax;
   }

   @Override
   public double evadeChangeChance() {
      return this.evadeChangeChance;
   }

   public void setEvadeChangeChance(double evadeChangeChance) {
      this.evadeChangeChance = evadeChangeChance;
   }

   @Override
   public double aimExtrapolate() {
      return this.aimExtrapolate;
   }

   public void setAimExtrapolate(double aimExtrapolate) {
      this.aimExtrapolate = aimExtrapolate;
   }

   @Override
   public void setSpeed(double speed) {
      this.speed = speed;
   }

   @Override
   public double heuristicDist() {
      return this.heuristicDist;
   }

   public void setHeuristicDist(double heuristicDist) {
      this.heuristicDist = heuristicDist;
   }

   @Override
   public double closingSoftenPower() {
      return this.closingSoftenPower;
   }

   public void setClosingSoftenPower(double closingSoftenPower) {
      this.closingSoftenPower = closingSoftenPower;
   }

   @Override
   public double minRw() {
      return this.minRw;
   }

   public void setMinRw(double minRw) {
      this.minRw = minRw;
   }

   @Override
   public double maxRw() {
      return this.maxRw;
   }

   public void setMaxRw(double maxRw) {
      this.maxRw = maxRw;
   }

   @Override
   public double pvtDegree() {
      return this.pvtDegree;
   }

   public void setPvtDegree(double pvtDegree) {
      this.pvtDegree = pvtDegree;
   }

   @Override
   public double axisTol() {
      return this.axisTol;
   }

   public void setAxisTol(double axisTol) {
      this.axisTol = axisTol;
   }

   @Override
   public double perpTol() {
      return this.perpTol;
   }

   public void setPerpTol(double perpTol) {
      this.perpTol = perpTol;
   }

   @Override
   public double torpedoPredictHitTime() {
      return this.torpedoPredictHitTime;
   }

   public void setTorpedoPredictHitTime(double torpedoPredictHitTime) {
      this.torpedoPredictHitTime = torpedoPredictHitTime;
   }

   @Override
   public double bouncerPredictHitTime() {
      return this.bouncerPredictHitTime;
   }

   public void setBouncerPredictHitTime(double bouncerPredictHitTime) {
      this.bouncerPredictHitTime = bouncerPredictHitTime;
   }

   @Override
   public double evadeEnterHeight() {
      return this.evadeEnterHeight;
   }

   public void setEvadeEnterHeight(double evadeEnterHeight) {
      this.evadeEnterHeight = evadeEnterHeight;
   }

   @Override
   public double evadeChaseHeight() {
      return this.evadeChaseHeight;
   }

   public void setEvadeChaseHeight(double evadeChaseHeight) {
      this.evadeChaseHeight = evadeChaseHeight;
   }

   @Override
   public double evadeUpHeight() {
      return this.evadeUpHeight;
   }

   public void setEvadeUpHeight(double evadeUpHeight) {
      this.evadeUpHeight = evadeUpHeight;
   }

   @Override
   public double chaseSafeDistance() {
      return this.chaseSafeDistance;
   }

   public void setChaseSafeDistance(double chaseSafeDistance) {
      this.chaseSafeDistance = chaseSafeDistance;
   }

   @Override
   public double chaseLeaveHeight() {
      return this.chaseLeaveHeight;
   }

   public void setChaseLeaveHeight(double chaseLeaveHeight) {
      this.chaseLeaveHeight = chaseLeaveHeight;
   }

   @Override
   public double chaseLeaveDistance() {
      return this.chaseLeaveDistance;
   }

   public void setChaseLeaveDistance(double chaseLeaveDistance) {
      this.chaseLeaveDistance = chaseLeaveDistance;
   }
}
