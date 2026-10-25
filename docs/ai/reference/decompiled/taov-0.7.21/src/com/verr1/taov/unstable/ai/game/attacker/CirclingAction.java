package com.verr1.taov.unstable.ai.game.attacker;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.ai.api.IAttackerContext;
import com.verr1.taov.unstable.ai.api.ICircleContext;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.ai.core.nodes.Interruptible;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CirclingAction extends Action implements Interruptible {
   public static final Random random = new Random();
   public static final Address<Double> LATEST_Y = new Address<>("latest_target", Double.class);
   public static final Address<Vector3dc> LOOKAHEAD = new Address<>("prev_lookAhead", Vector3dc.class);

   @Override
   protected Status perform(Blackboard blackboard) {
      ControlCraft.LOGGER.debug("try circling");
      ICircleContext context = blackboard.get(SharedAIKeys.CIRCLE_CONTEXT);
      if (context == null) {
         return Status.FAILURE;
      } else {
         Vector3dc latestAnchor = (Vector3dc)blackboard.get(AnchorAction.LATEST);
         if (latestAnchor == null) {
            return Status.FAILURE;
         } else {
            double latestY = blackboard.computeIfAbsent(LATEST_Y, () -> -256.0);
            double y0 = context.height() + context.circleRadius() * 1.5;
            double cr = context.circleRadius() * 3.0;
            double yt = MathUtils.clamp(latestY, y0, y0 + context.circleRadius());
            blackboard.set(LATEST_Y, yt);
            Vector3dc prevLookAhead = blackboard.computeIfAbsent(LOOKAHEAD, Vector3d::new);
            Vector3dc lookaheadPoint = computeLookaheadPoint(
               context.getPosition(), context.getVelocity(), latestAnchor, yt, cr, Math.PI / 4, context.circleRadius() * 4.0, 0.1, 0.5, prevLookAhead
            );
            blackboard.set(LOOKAHEAD, lookaheadPoint);
            Vector3dc dir = lookaheadPoint.sub(context.getPosition(), new Vector3d());
            context.controller().overrideTarget(dir);
            PathAlongAction.unsafeRenderPosition(lookaheadPoint, this);
            return Status.RUNNING;
         }
      }
   }

   @Override
   public void interrupt(Blackboard board) {
      IAttackerContext context = board.get(SharedAIKeys.ATTACKER_CONTEXT);
      if (context != null) {
         board.remove(LOOKAHEAD);
      }
   }

   public static Vector3d computeLookaheadPoint(
      @NotNull Vector3dc currentPos,
      @NotNull Vector3dc currentVel,
      @NotNull Vector3dc baseXZ,
      double cruiseY,
      double lookaheadDist,
      double maxBiasAngle,
      double regionRadius,
      double smoothFactor,
      double noiseAmp,
      @NotNull Vector3dc prevLookahead
   ) {
      double velLength = currentVel.length();
      Vector3d unitDir = new Vector3d(currentVel);
      if (velLength < 1.0E-6) {
         unitDir = new Vector3d(baseXZ).sub(currentPos).normalize();
      } else {
         unitDir.div(velLength);
      }

      double biasAngle = random.nextDouble() * maxBiasAngle * (double)(random.nextBoolean() ? 1 : -1);
      Vector3d biasedDir = new Vector3d(unitDir).rotateY(biasAngle);
      Vector3d forwardPoint = new Vector3d(currentPos).add(biasedDir.mul(lookaheadDist));
      Vector3d offsetFromBase = new Vector3d(forwardPoint).sub(baseXZ);
      offsetFromBase.y = 0.0;
      double distToBase = offsetFromBase.length();
      if (distToBase > regionRadius) {
         offsetFromBase.normalize().mul(regionRadius);
         forwardPoint = new Vector3d(baseXZ).add(offsetFromBase);
      }

      forwardPoint.add(random.nextDouble() * noiseAmp - noiseAmp / 2.0, 0.0, random.nextDouble() * noiseAmp - noiseAmp / 2.0);
      Vector3d newLookAhead = new Vector3d(prevLookahead);
      if (newLookAhead.lengthSquared() == 0.0) {
         newLookAhead.set(forwardPoint);
      }

      newLookAhead.lerp(forwardPoint, smoothFactor);
      newLookAhead.y = cruiseY;
      return newLookAhead;
   }
}
