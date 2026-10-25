package com.verr1.taov.foundation.ai.naval._old;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalCruiseContext;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.TaovMinecraftUtils;
import com.verr1.taov.util.VariableTimer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class CruiseNextAction extends Action {
   final INavalCruiseContext context;
   final VariableTimer timer = new VariableTimer(15);

   public CruiseNextAction(@NotNull INavalCruiseContext context) {
      this.context = context;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      if (!this.timer.tick()) {
         return Status.SUCCESS;
      } else {
         INonNullAITarget target = this.context.target();
         if (target.status() == TargetStatus.NO_TARGET) {
            this.timer.setNextCooldown(4);
            return Status.SUCCESS;
         } else if (detectFrontalCollision(this.context)) {
            TaovMod.LOGGER.debug("[AI] Collision Detected, Evasive Maneuver Engaged");
            this.timer.setNextCooldown((int)(this.context.pivotCooldown() * 2.5));
            return Status.SUCCESS;
         } else {
            Vector3dc targetPosition = target.position();
            Vector3dc selfPosition = this.context.position();
            Vector3dc forward = crankY(this.context.forward());
            Vector3dc relative = new Vector3d(targetPosition).sub(selfPosition).setComponent(1, 0.0);
            double angle = relative.angle(forward);
            double dist = relative.length();
            boolean pivotAxis = forward.cross(relative, new Vector3d()).y() > 0.0;
            double rate = dist / this.context.preferredRadius();
            boolean tooFar = rate > 1.5;
            boolean tooClose = rate < 0.5;
            double mode = Math.max(0.0, Math.min(1.0, 0.5 + 0.5 * (1.0 - rate)));
            double tri = sampleTriangular(0.0, 1.0, mode);
            double pivot = tooFar ? 0.0 : (tooClose ? 1.0 : MathUtils.lerp(tri, angle, -(Math.PI - angle)));
            Vector3dc nextCruise = forward.rotateY(pivotAxis ? pivot : -pivot, new Vector3d());
            this.timer.setNextCooldown((int)this.context.pivotCooldown());
            return Status.SUCCESS;
         }
      }
   }

   public static double sampleTriangular(double left, double right, double mode) {
      if (mode <= left) {
         return left;
      } else if (mode >= right) {
         return right;
      } else {
         double u = Math.random();
         double fc = (mode - left) / (right - left);
         double den1 = (right - left) * (mode - left);
         double den2 = (right - left) * (right - mode);
         return u < fc ? left + Math.sqrt(u * den1) : right - Math.sqrt((1.0 - u) * den2);
      }
   }

   public static boolean detectFrontalCollision(ServerLevel level, Vector3dc position, Vector3dc direction, double distance, double tolerantDepth) {
      BlockHitResult hit = TaovMinecraftUtils.traverseDepth(
         level, VectorConversionsMCKt.toMinecraft(position), VectorConversionsMCKt.toMinecraft(direction), distance, 1.0, tolerantDepth, false
      );
      return hit.m_6662_() != Type.MISS;
   }

   public static boolean detectFrontalCollision(INavalCruiseContext context) {
      int sideInflate = (int)context.clearanceInflate();
      double sideStep = context.sideStep();

      for (int i = -sideInflate / 2; i <= sideInflate / 2; i++) {
         double inflate = (double)i * sideStep;
         if (detectFrontalCollision(Math.toRadians(inflate), context)) {
            return true;
         }
      }

      return false;
   }

   protected static boolean detectFrontalCollision(double inflate, INavalCruiseContext context) {
      Vector3dc position = context.position();
      Vector3dc direction = crankY(context.forward()).rotateY(inflate, new Vector3d());
      return detectFrontalCollision((ServerLevel)context.world(), position, direction, context.frontalCheckDistance(), 2.0);
   }

   public static Vector3dc crankY(Vector3dc original) {
      return MathUtils.safeNormalize(new Vector3d(original).setComponent(1, 0.0));
   }

   public static double collisionDistance(ServerLevel world, Vector3dc start, Vector3dc dir, double distance, int tolerantDepth, boolean useOnlyCache) {
      BlockHitResult hit = TaovMinecraftUtils.traverseDepth(
         world, VectorConversionsMCKt.toMinecraft(start), VectorConversionsMCKt.toMinecraft(dir), distance, 1.0, (double)tolerantDepth, false
      );
      return Vec3.m_82512_(hit.m_82425_()).m_82554_(VectorConversionsMCKt.toMinecraft(start));
   }

   public static Vector3dc collisionFreePivot(INavalCruiseContext context) {
      double stepAngle = Math.toRadians(20.0);
      Vector3dc forward = context.forward();
      double maxScore = Double.MIN_VALUE;
      Vector3dc bestDir = forward;

      for (int i = -9; i <= 9; i++) {
         Vector3dc testDir = forward.rotateY((double)i * stepAngle, new Vector3d());
         double dist = collisionDistance((ServerLevel)context.world(), context.position(), testDir, context.frontalCheckDistance(), 2, false);
         if (dist > maxScore) {
            maxScore = dist;
            bestDir = testDir;
         }
      }

      return bestDir;
   }

   public static void unsafeRenderDirection(Vector3dc direction, INavalCruiseContext context) {
   }
}
