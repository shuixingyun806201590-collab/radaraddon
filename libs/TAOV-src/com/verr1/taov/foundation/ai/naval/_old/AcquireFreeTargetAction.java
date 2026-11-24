package com.verr1.taov.foundation.ai.naval._old;

import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalCruiseContext;
import com.verr1.taov.foundation.ai.naval.low_level.CollideContext2d;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.util.LazyRandom;
import com.verr1.taov.util.VariableTimer;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AcquireFreeTargetAction extends Action {
   public static final Address<AITarget> TARGET = new Address<>("naval.acquire_free_target.target", AITarget.class);
   public static final Address<Boolean> SHOULD_EVADE = new Address<>("naval.acquire_free_target.should_evade", Boolean.class);
   final INavalCruiseContext context;
   final VariableTimer timer = new VariableTimer(10);
   final LazyRandom lazyRandom = new LazyRandom(10);

   public AcquireFreeTargetAction(INavalCruiseContext context) {
      this.context = context;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      AITarget publicTarget = blackboard.computeIfAbsent(TARGET, AITarget::new);
      if (!this.timer.tick()) {
         return Status.RUNNING;
      } else {
         INonNullAITarget target = this.context.target();
         Vector3dc position = this.context.position();
         Vector3dc velocity = this.context.velocity();
         Vector3dc targetPosition = target.position();
         Vector3dc targetVelocity = target.velocity();
         double distanceToTarget = position.distance(targetPosition);
         boolean canDirectlyReach = CollideContext2d.collideDistance(
               this.context.cachedWorld(), position, targetPosition, (int)this.context.clearanceInflate(), (int)this.context.depthTolerant()
            )
            >= distanceToTarget - 1.0;
         CollideContext2d collideContext = this.collideTest();
         blackboard.set(SHOULD_EVADE, collideContext.hasCollision);
         if (collideContext.hasCollision) {
            TaovMod.LOGGER.debug("should evade");
            publicTarget.setAsPosition(position.fma(120.0, collideContext.bestDirection, new Vector3d()));
            return Status.SUCCESS;
         } else {
            if (target.status() == TargetStatus.NO_TARGET) {
               publicTarget.clear();
            } else if (canDirectlyReach) {
               TaovMod.LOGGER.debug("can reach");
               publicTarget.setWrapped(target);
            } else {
               TaovMod.LOGGER.debug("random position");
               publicTarget.setAsPosition(position.fma(16.0, this.lazyRandomDirection(), new Vector3d()));
            }

            return Status.SUCCESS;
         }
      }
   }

   public Vector3dc lazyRandomDirection() {
      double angle = Math.toRadians(this.lazyRandom.next() * 360.0);
      return new Vector3d(Math.cos(angle), 0.0, Math.sin(angle));
   }

   public CollideContext2d collideTest() {
      CollideContext2d mutableContext = new CollideContext2d();
      int checks = (int)this.context.sideStep();
      double stepAngle = Math.toRadians(360.0 / (double)checks);

      for (int i = 0; i < checks; i++) {
         double angle = stepAngle * (double)i;
         Vector3dc dir = new Vector3d(Math.cos(angle), 0.0, Math.sin(angle));
         Vector3dc checkPos = this.context.position().add(dir.mul(this.context.frontalCheckDistance(), new Vector3d()), new Vector3d());
         double collideDistance = CollideContext2d.collideDistance(
            this.context.cachedWorld(), this.context.position(), checkPos, (int)this.context.clearanceInflate(), (int)this.context.depthTolerant()
         );
         mutableContext.receive(dir, collideDistance);
      }

      mutableContext.hasCollision = mutableContext.worstDistance < this.context.frontalCheckDistance() / 6.0;
      return mutableContext;
   }
}
