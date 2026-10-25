package com.verr1.taov.unstable.blocks;

import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.unstable.ai.api.IAirCannon;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.misc.AiCannonPlant;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public abstract class AiCannonBaseBlockEntity extends AiUtilBlockEntity implements IAirCannon, IPlant {
   protected final AiCannonPlant plant = new AiCannonPlant(this);
   protected double spawnDistance = 10.0;
   protected int cooldown = 0;
   protected int fireRate = 0;
   protected double tol = 7.5;
   protected double spread = 0.0;
   protected double projectileVel = 9.0;
   private int currentRedstone = 0;

   public AiCannonBaseBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerDouble(this::shootTolerance, this::setShootTolerance, SharedAIKeys.TOL);
      this.registerDouble(this::fireRate, this::setFireRate, SharedAIKeys.FIRE_RATE);
      this.registerDouble(this::projectileVel, this::setProjectileVel, SharedAIKeys.PROJ_VEL);
      this.registerDouble(this::spread, this::setSpread, SharedAIKeys.SPREAD);
      this.registerDouble(this::spawnDistance, this::setSpawnDistance, SharedAIKeys.DISTANCE);
   }

   public double spawnDistance() {
      return this.spawnDistance;
   }

   public void setSpawnDistance(double spawnDistance) {
      this.spawnDistance = spawnDistance;
   }

   public double spread() {
      return this.spread;
   }

   public void setSpread(double spread) {
      this.spread = Math.abs(spread);
   }

   public void tickFire() {
      if (this.currentRedstone > 0) {
         this.fireAt(this.frontLocal());
      }
   }

   public void onRedstoneUpdate(int signal) {
      this.currentRedstone = signal;
   }

   public double projectileVel() {
      return this.projectileVel;
   }

   public void setProjectileVel(double projectileVel) {
      this.projectileVel = projectileVel;
   }

   @Override
   public int getCooldown() {
      return this.cooldown;
   }

   public void tickCooldown() {
      if (this.cooldown > 0) {
         this.cooldown--;
      }
   }

   public double fireRate() {
      return (double)this.fireRate;
   }

   public void setFireRate(double fireRate) {
      this.fireRate = (int)fireRate;
   }

   public void tickServer() {
      super.tickServer();
      this.tickCooldown();
      this.tickFire();
   }

   @NotNull
   public AiCannonPlant plant() {
      return this.plant;
   }

   public double shootTolerance() {
      return this.tol;
   }

   public void setShootTolerance(double shootTolerance) {
      this.tol = shootTolerance;
   }

   public abstract Projectile getProjectile();

   public void fire() {
      this.fireAt(this.front());
   }

   @Override
   public void fireAt(Vector3dc direction) {
      if (!this.isClientSide()) {
         if (!(direction.angle(this.front()) > Math.toRadians(this.tol))) {
            if (this.cooldown <= 0) {
               this.cooldown = this.fireRate;
               Objects.requireNonNull(this.f_58857_);
               Vector3dc p = this.positionModel();
               Vector3dc front = this.frontLocal();
               Vector3dc spawn = p.fma(this.spawnDistance, front, new Vector3d());
               Projectile ap = this.getProjectile();
               if (ap != null) {
                  ap.m_146884_(ValkyrienSkies.toMinecraft(spawn));
                  ap.m_6686_(direction.x(), direction.y(), direction.z(), (float)this.projectileVel, (float)this.spread);
                  this.f_58857_.m_7967_(ap);
               }
            }
         }
      }
   }
}
