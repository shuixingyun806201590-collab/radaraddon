package com.verr1.taov.unstable.blocks.attacker;

import com.google.common.util.concurrent.AtomicDouble;
import com.verr1.taov.unstable.ai.api.IAirCannon;
import com.verr1.taov.unstable.ai.api.IAnchorContext;
import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.api.ICircleContext;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.Parallel;
import com.verr1.taov.unstable.ai.core.nodes.ParallelPolicy;
import com.verr1.taov.unstable.ai.core.nodes.Sequence;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;
import com.verr1.taov.unstable.ai.game.PivotAwayAction;
import com.verr1.taov.unstable.ai.game.PivotToAction;
import com.verr1.taov.unstable.ai.game.PivotUpAction;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.attacker.AirFireAction;
import com.verr1.taov.unstable.ai.game.attacker.AnchorAction;
import com.verr1.taov.unstable.ai.game.attacker.AttackerAwarenessAction;
import com.verr1.taov.unstable.ai.game.attacker.AvoidCollideAction;
import com.verr1.taov.unstable.ai.game.attacker.CirclingAction;
import com.verr1.taov.unstable.ai.game.attacker.MakeAdjustPathAction;
import com.verr1.taov.unstable.ai.game.attacker.MakeStrikePathAction;
import com.verr1.taov.unstable.ai.game.attacker.PathAlongAction;
import com.verr1.taov.unstable.ai.game.attacker.TossAction;
import com.verr1.taov.unstable.ai.game.attacker.conditions.AttackEnterCondition;
import com.verr1.taov.unstable.ai.game.attacker.conditions.AttackerEvadeEnterCondition;
import com.verr1.taov.unstable.ai.game.attacker.conditions.AttackerEvadeExitCondition;
import com.verr1.taov.unstable.ai.game.attacker.conditions.AttackerPullEnterCondition;
import com.verr1.taov.unstable.ai.game.attacker.conditions.AttackerPullExitCondition;
import com.verr1.taov.unstable.ai.game.cruiser.SuicideAction;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.FighterEnterCondition;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.FighterPullEnterCondition;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.FighterPullExitCondition;
import com.verr1.taov.unstable.blocks.AiPlaneBase;
import com.verr1.taov.unstable.pathing.path.IPath;
import com.verr1.taov.unstable.targeting.AirAttackerTargetSelector;
import com.verr1.taov.unstable.valkyrienskies.context.CruiseController;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AiAttackerBlockEntity extends AiPlaneBase implements IAttackerContext {
   public static Address<IPath> CURRENT_CRUISE = new Address<>("cruiser_current_cruise", IPath.class);
   private double cruiseRadius = 20.0;
   private double cruiseVelocity = 50.0;
   private double shootTolerance = 7.5;
   private double strikeDistance = 30.0;
   private double strikeEndHeight = 30.0;
   private double enterMinPitch = 30.0;
   private double enterMaxPitch = 60.0;
   private final AirAttackerTargetSelector selector = new AirAttackerTargetSelector(this);

   public AiAttackerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerDouble(this::shootTolerance, this::setShootTolerance, SharedAIKeys.TOL);
      this.registerDouble(this::cruiseRadius, this::setCruiseRadius, SharedAIKeys.RAD);
      this.registerDouble(this::strikeDistance, this::setStrikeDistance, SharedAIKeys.STRIKE_D);
      this.registerDouble(this::strikeEndHeight, this::setStrikeEndHeight, SharedAIKeys.STRIKE_H);
      this.registerDouble(this::enterMaxPitch, this::setEnterMaxPitch, SharedAIKeys.ENTER_MAX);
      this.registerDouble(this::enterMinPitch, this::setEnterMinPitch, SharedAIKeys.ENTER_MIN);
      this.storage.set(SharedAIKeys.ATTACKER_CONTEXT, this);
      this.storage.set(SharedAIKeys.AIR_COMMON, this);
      this.storage.set(SharedAIKeys.AWARENESS, this.awareness);
      this.storage.set(SharedAIKeys.CIRCLE_CONTEXT, ICircleContext.ofAttacker(this));
      this.storage.set(SharedAIKeys.ANCHOR_CONTEXT, IAnchorContext.of(this));
   }

   @Override
   protected BehaviorTree constructAI() {
      Node root = new Parallel(ParallelPolicy.SUCCEED_ON_ALL)
         .addChild(
            new Node[]{
               new Always(
                  new ThenUntilElse(
                     new AttackerPullEnterCondition(),
                     new AvoidCollideAction(),
                     new AttackerPullExitCondition(),
                     new ThenUntilElse(
                        new AttackEnterCondition(),
                        new Sequence()
                           .addChild(
                              new Node[]{
                                 new MakeAdjustPathAction(), new PathAlongAction(), new MakeStrikePathAction(), new PathAlongAction(), new TossAction()
                              }
                           ),
                        new Inverter(new AttackEnterCondition()),
                        new ThenUntilElse(
                           new FighterEnterCondition(),
                           new ThenUntilElse(
                              new FighterPullEnterCondition(),
                              new PivotUpAction(),
                              new FighterPullExitCondition(),
                              new ThenUntilElse(new AttackerEvadeEnterCondition(), new PivotAwayAction(), new AttackerEvadeExitCondition(), new PivotToAction())
                           ),
                           new Inverter(new FighterEnterCondition()),
                           new CirclingAction()
                        )
                     )
                  )
               ),
               new AnchorAction(),
               new AttackerAwarenessAction(),
               new AirFireAction(),
               new SuicideAction()
            }
         );
      return new BehaviorTree(root);
   }

   public void setStrikeDistance(double strikeDistance) {
      this.strikeDistance = strikeDistance;
   }

   public void setStrikeEndHeight(double strikeEndHeight) {
      this.strikeEndHeight = strikeEndHeight;
   }

   public void setEnterMinPitch(double enterMinPitch) {
      this.enterMinPitch = enterMinPitch;
   }

   public void setEnterMaxPitch(double enterMaxPitch) {
      this.enterMaxPitch = enterMaxPitch;
   }

   @Override
   public double shootTolerance() {
      return this.shootTolerance;
   }

   @Override
   public double fireCooldown() {
      AtomicDouble minCoolDown = new AtomicDouble(1000.0);
      this.aiNetwork().ifPresent(n -> n.forEachObject(IAirCannon.class, c -> minCoolDown.set(Math.min(minCoolDown.get(), (double)c.getCooldown()))));
      return minCoolDown.get();
   }

   @Override
   public void fireAt(Vector3dc direction) {
      this.aiNetwork().ifPresent(n -> n.forEachObject(IAirCannon.class, cannon -> cannon.fireAt(direction)));
   }

   @Override
   public double strikeDistance() {
      return this.strikeDistance;
   }

   @Override
   public double strikeEndHeight() {
      return this.strikeEndHeight;
   }

   @Override
   public double enterMinPitch() {
      return this.enterMinPitch;
   }

   @Override
   public double enterMaxPitch() {
      return this.enterMaxPitch;
   }

   public void setShootTolerance(double shootTolerance) {
      this.shootTolerance = shootTolerance;
   }

   @Override
   public double cruiseVelocity() {
      return this.cruiseVelocity;
   }

   @Override
   public void setCruiseVelocity(double cruiseVelocity) {
      this.cruiseVelocity = cruiseVelocity;
      this.controller().setVelocity(cruiseVelocity);
   }

   @Override
   public Level world() {
      return this.m_58904_();
   }

   @Override
   public Long shipId() {
      return this.getShipOrGroundID();
   }

   @Override
   public double cruiseRadius() {
      return this.cruiseRadius;
   }

   @Override
   public double extremeRadius() {
      return this.controller().radius();
   }

   public void setCruiseRadius(double radius) {
      this.cruiseRadius = radius;
   }

   @Override
   public void setExtremeRadius(double radius) {
      this.controller().setRadius(radius);
   }

   private boolean useDebugTarget() {
      return !this.debugTargetName.isEmpty();
   }

   @NotNull
   @Override
   public CruiseController controller() {
      return this.cruiseController;
   }

   @NotNull
   @Override
   public Vector3dc getGroundTarget() {
      return this.useDebugTarget()
         ? Optional.ofNullable(this.debug_getTarget()).orElseGet(this::below)
         : Optional.ofNullable(this.selector.getPositionOf(this.selector.findGroundTarget())).orElseGet(this::below);
   }

   @NotNull
   @Override
   public Vector3dc getGroundTargetVelocity() {
      return this.useDebugTarget()
         ? Optional.ofNullable(this.debug_getTargetVelocity()).orElseGet(Vector3d::new)
         : Optional.ofNullable(this.selector.getVelocityOf(this.selector.findGroundTarget())).orElseGet(Vector3d::new);
   }

   @Override
   public Vector3dc getAirTarget() {
      return this.useDebugTarget()
         ? this.debug_getTarget()
         : Optional.ofNullable(this.selector.getPositionOf(this.selector.findAirTarget())).orElse(this.getPosition());
   }

   @Override
   public Vector3dc getAirTargetVelocity() {
      return this.useDebugTarget()
         ? this.debug_getTargetVelocity()
         : Optional.ofNullable(this.selector.getVelocityOf(this.selector.findAirTarget())).orElse(new Vector3d());
   }

   @Override
   public Vector3dc getCruiseTarget() {
      return this.getPosition().add(this.controller().targetDirection(), new Vector3d());
   }

   @NotNull
   @Override
   public Vector3dc getPosition() {
      return this.readSelf().position();
   }

   @NotNull
   @Override
   public Vector3dc getVelocity() {
      return this.readSelf().velocity();
   }

   @NotNull
   @Override
   public Vector3dc getHeading() {
      return this.readSelf().s2wTransform().transformDirection(new Vector3d(0.0, 0.0, 1.0));
   }

   @Override
   public Quaterniondc getRotation() {
      return this.readSelf().quaternion();
   }

   @Override
   public boolean noGroundTarget() {
      return this.useDebugTarget() ? this.debug_getTarget() == null : this.selector.findGroundTarget() == -1L;
   }

   @Override
   public boolean hasAirThreat() {
      return this.useDebugTarget() ? false : this.selector.findAirTarget() != -1L;
   }

   public void tickTarget() {
      this.selector.tick();
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.tickAI();
      this.syncCruiseTarget();
      this.tickTarget();
   }
}
