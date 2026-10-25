package com.verr1.taov.unstable.blocks.cruiser;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.taov.unstable.ai.api.IAirCannon;
import com.verr1.taov.unstable.ai.api.IAnchorContext;
import com.verr1.taov.unstable.ai.api.ICircleContext;
import com.verr1.taov.unstable.ai.api.IFighterJetContext;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Inverter;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.Parallel;
import com.verr1.taov.unstable.ai.core.nodes.ParallelPolicy;
import com.verr1.taov.unstable.ai.core.nodes.ThenUntilElse;
import com.verr1.taov.unstable.ai.game.PivotAwayAction;
import com.verr1.taov.unstable.ai.game.PivotToAction;
import com.verr1.taov.unstable.ai.game.PivotUpAction;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.attacker.AnchorAction;
import com.verr1.taov.unstable.ai.game.attacker.CirclingAction;
import com.verr1.taov.unstable.ai.game.cruiser.FighterAwarenessAction;
import com.verr1.taov.unstable.ai.game.cruiser.FireAction;
import com.verr1.taov.unstable.ai.game.cruiser.SuicideAction;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.EvadeEnterCondition;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.EvadeExitCondition;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.FighterEnterCondition;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.FighterPullEnterCondition;
import com.verr1.taov.unstable.ai.game.cruiser.conditions.FighterPullExitCondition;
import com.verr1.taov.unstable.blocks.AiPlaneBase;
import com.verr1.taov.unstable.targeting.AirBaseTargetSelector;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CruiserBlockEntity extends AiPlaneBase implements IFighterJetContext {
   private final AirBaseTargetSelector selector = new AirBaseTargetSelector(this);
   private final Vector3d noTargetAround = new Vector3d();
   private double shootTolerance = 7.5;

   public CruiserBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerDouble(this::shootTolerance, this::setShootTolerance, SharedAIKeys.TOL);
      this.storage.set(SharedAIKeys.AIR_COMMON, this);
      this.storage.set(SharedAIKeys.FIGHTER_CONTEXT, this);
      this.storage.set(SharedAIKeys.AWARENESS, this.awareness);
      this.storage.set(SharedAIKeys.CIRCLE_CONTEXT, ICircleContext.ofFighter(this));
      this.storage.set(SharedAIKeys.ANCHOR_CONTEXT, IAnchorContext.of(this));
   }

   @Override
   protected BehaviorTree constructAI() {
      Node root = new Parallel(ParallelPolicy.SUCCEED_ON_ALL)
         .addChild(
            new Node[]{
               new Always(
                  new ThenUntilElse(
                     new FighterPullEnterCondition(),
                     new PivotUpAction(),
                     new FighterPullExitCondition(),
                     new ThenUntilElse(
                        new FighterEnterCondition(),
                        new ThenUntilElse(new EvadeEnterCondition(), new PivotAwayAction(), new EvadeExitCondition(), new PivotToAction()),
                        new Inverter(new FighterEnterCondition()),
                        new CirclingAction()
                     )
                  )
               ),
               new FireAction(),
               new SuicideAction(),
               new AnchorAction(),
               new FighterAwarenessAction()
            }
         );
      return new BehaviorTree(root);
   }

   @Override
   public double shootTolerance() {
      return this.shootTolerance;
   }

   public void setShootTolerance(double shootTolerance) {
      this.shootTolerance = shootTolerance;
   }

   @Override
   public Vector3dc getTargetPosition() {
      return this.debugTargetName().isEmpty()
         ? Optional.ofNullable(this.selector.getPositionOf(this.selector.getTarget())).orElse(this.noTargetAround)
         : this.debug_getTarget();
   }

   @Override
   public Vector3dc getTargetVelocity() {
      return this.debugTargetName().isEmpty() ? this.selector.getVelocityOf(this.selector.getTarget()) : this.debug_getTargetVelocity();
   }

   @Override
   public double cruiseRadius() {
      return 60.0;
   }

   @Override
   public boolean noTarget() {
      return this.debugTargetName().isEmpty() && this.selector.getTarget() == -1L;
   }

   public void tickIfNoTarget() {
      if (!this.noTarget() && !(this.noTargetAround.distance(this.getPosition()) < 500.0)) {
         ControlCraft.LOGGER.info("No Target, Setting An anchor, {}", this.m_58899_().m_123344_());
         this.noTargetAround.set(this.getPosition());
      }
   }

   @Override
   public void fireAt(Vector3dc target) {
      this.aiNetwork().ifPresent(n -> n.forEachObject(IAirCannon.class, cannon -> cannon.fireAt(target)));
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.tickAI();
      this.selector.tick();
      this.tickIfNoTarget();
      this.syncForAllPlayers(false, new NetworkKey[]{SharedAIKeys.GOAL, SharedAIKeys.PATH});
      this.syncCruiseTarget();
   }
}
