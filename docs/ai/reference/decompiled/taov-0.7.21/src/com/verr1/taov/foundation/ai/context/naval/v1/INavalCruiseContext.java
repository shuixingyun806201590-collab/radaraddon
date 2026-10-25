package com.verr1.taov.foundation.ai.context.naval.v1;

import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.util.TaovMinecraftUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public interface INavalCruiseContext extends INavalContext {
   INonNullAITarget target();

   void setReverseThrust(boolean var1);

   boolean reverseThrust();

   void setCurrentThrust(double var1);

   void setCurrentRudder(double var1);

   double frontDistance();

   double dwaVWSamples();

   double dwaPredictPathSamples();

   double dwaSideInflate();

   double fwdCoupledRatio();

   double preferredRadius();

   double pivotCooldown();

   double clearanceInflate();

   double depthTolerant();

   double navigatePredictTime();

   double sideStep();

   double frontalCheckDistance();

   double actualThrust();

   double actualRudder();

   double cruiseMaxAcceleration();

   double cruiseMaxAngularAcceleration();

   double cruiseAccelerationRate();

   double cruiseAngularAccelerationRate();

   double heuristicHeading();

   double heuristicDepth();

   double heuristicDist();

   double heuristicVelocity();

   default void toggleReverseThrust() {
      this.setReverseThrust(!this.reverseThrust());
   }

   default boolean detectFrontalCollision(Vector3dc relativeEnd, double tolerantDepth) {
      ServerLevel level = this.serverWorld();
      Vector3dc position = this.position();
      Vector3dc direction = new Vector3d(relativeEnd).normalize();
      double distance = relativeEnd.length();
      BlockHitResult hit = TaovMinecraftUtils.traverseDepth(
         level, VectorConversionsMCKt.toMinecraft(position), VectorConversionsMCKt.toMinecraft(direction), distance, 1.0, tolerantDepth, false
      );
      return hit.m_6662_() != Type.MISS;
   }
}
