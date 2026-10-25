package com.verr1.taov.foundation.ai.context.air;

import com.verr1.controlcraft.content.compact.shaolib.ShaoLibCompact;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.IPhysicsAwareness;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.context.IWorldContext;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.BlockHitResult;
import net.shao.shaolib.ShaoLib;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface IAirAwareness extends IPhysicsAwareness {
   Level world();

   Optional<IAirParamsContext> params();

   @Nullable
   <T extends IAIWeapon> T getWeapon(WeaponGroup var1, Class<T> var2, TriggerPolicy var3, MetricPolicy var4);

   IAirTargeter targeter();

   IWorldContext worldContext();

   double currentFrontClearance();

   IAIClock clock();

   Vector3dc collisionAvoidanceControl(Vector3dc var1);

   default IWorld cachedWorld() {
      return this.worldContext().cachedWorld();
   }

   default int heightAt(double x, double z) {
      return this.worldContext().cachedWorld().getHeight(Types.WORLD_SURFACE, (int)x, (int)z);
   }

   default IWorld iworld() {
      if (this.world().f_46443_) {
         throw new IllegalStateException("Cannot access IWorld on client side");
      } else {
         return IWorld.ofActualOrCached((ServerLevel)this.world(), ShaoLib.WORKER);
      }
   }

   default double lostTargetDistance() {
      return 1000.0;
   }

   default BlockHitResult see(Vector3dc off_sc, double clipDistance) {
      IWorldContext worldContext = this.worldContext();
      Quaterniondc s2w = this.currentQuaternion();
      Vector3dc start = s2w.transform(off_sc, new Vector3d()).add(this.currentPosition());
      Vector3dc end = start.fma(clipDistance, this.currentFront().normalize(new Vector3d()), new Vector3d());
      return ShaoLibCompact.fastClip(worldContext.serverWorld(), ValkyrienSkies.toMinecraft(start), ValkyrienSkies.toMinecraft(end));
   }

   default double seeObstacle(double distance) {
      Vector3dc start = this.currentPosition();
      BlockHitResult hit = this.see(new Vector3d(0.0, 0.0, 0.0), distance);
      return hit.m_82450_().m_82554_(ValkyrienSkies.toMinecraft(start));
   }

   default double currentHeight() {
      Vector3dc position = this.currentPosition();
      IWorldContext worldContext = this.worldContext();
      return (double)worldContext.cachedWorld().getHeight(Types.WORLD_SURFACE, (int)position.x(), (int)position.z());
   }

   default boolean isOnGround(INonNullAITarget target, double heightThreshold) {
      IWorldContext worldContext = this.worldContext();
      Vector3dc targetPosition = target.position();
      double groundY = (double)worldContext.cachedWorld().getHeight(Types.WORLD_SURFACE, (int)targetPosition.x(), (int)targetPosition.z());
      return targetPosition.y() <= groundY + heightThreshold;
   }

   default Vector3d relativeTo(INonNullAITarget target) {
      return this.relativeTo(target.position());
   }

   default Vector3d relativeTo(Vector3dc target) {
      return target.sub(this.currentPosition(), new Vector3d());
   }

   default double distanceTo(INonNullAITarget target) {
      return this.relativeTo(target).length();
   }

   default double distanceTo(Vector3dc target) {
      return this.relativeTo(target).length();
   }

   default double frontAngleTo(INonNullAITarget target) {
      return this.frontAngleTo(target.position());
   }

   default double frontAngleTo(Vector3dc target) {
      Vector3dc relative = this.relativeTo(target);
      return relative.angle(this.currentFront());
   }

   default boolean isInLossCone(INonNullAITarget target, double coneRadius) {
      double dh = this.distanceTo(target);
      double beta = dh > coneRadius ? Math.asin(coneRadius / (dh + 1.0E-8)) : Math.PI / 2;
      double gamma = this.frontAngleTo(target);
      return gamma > Math.PI - beta;
   }

   default boolean isInLossCone(Vector3dc target, double coneRadius) {
      double dh = this.distanceTo(target);
      double beta = dh > coneRadius ? Math.asin(coneRadius / (dh + 1.0E-8)) : Math.PI / 2;
      double gamma = this.frontAngleTo(target);
      return gamma > Math.PI - beta;
   }

   default boolean isSeaXZ(double x, double z, int samples, double step) {
      for (int i = -samples / 2; i < samples / 2; i++) {
         for (int j = samples / 2; j < samples / 2; j++) {
            int cx = (int)(x + (double)i * step);
            int cz = (int)(z + (double)j * step);
            if (this.worldContext().depthAt(cx, cz) < 5) {
               return false;
            }
         }
      }

      return true;
   }
}
