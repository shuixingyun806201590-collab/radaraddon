package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.cainiao1053.cbcmoreshells.api.vs.ValkyrienSkies;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovClient;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.rocket_rack.IAvoidShooter;
import com.verr1.taov.events.game_events.HellFireLockEvent;
import com.verr1.taov.foundation.client.hud.objects.HellFireLockGuiObject;
import com.verr1.taov.index.TaovMunitionPropertiesHandlers;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.util.LazyTicker;
import com.verr1.taov.util.TaovEntityDataSerializers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonFuzePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.FluidDragHandler;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;

public class HellFireProjectile extends FuzedBigCannonProjectile implements IAvoidShooter {
   private static final int GUIDANCE_RAMP_TICKS = 12;
   private static final double MIN_GUIDANCE_ACCEL = 0.08;
   private static final double MAX_GUIDANCE_ACCEL = 0.35;
   private int maxLifeTime = 400;
   private int lifeTime = 0;
   @Nullable
   private BlockPos controllerPosition = null;
   private static final EntityDataAccessor<Vector3f> POS = SynchedEntityData.m_135353_(HellFireProjectile.class, EntityDataSerializers.f_268676_);
   private static final EntityDataAccessor<Vector3f> TARGET = SynchedEntityData.m_135353_(HellFireProjectile.class, EntityDataSerializers.f_268676_);
   private static final EntityDataAccessor<Vector3f> TARGET_V = SynchedEntityData.m_135353_(HellFireProjectile.class, EntityDataSerializers.f_268676_);
   private static final EntityDataAccessor<Float> COUNT = SynchedEntityData.m_135353_(HellFireProjectile.class, EntityDataSerializers.f_135029_);
   private static final EntityDataAccessor<Float> INACCURATE = SynchedEntityData.m_135353_(HellFireProjectile.class, EntityDataSerializers.f_135029_);
   private static final EntityDataAccessor<Long> SHIP_ID = SynchedEntityData.m_135353_(HellFireProjectile.class, EntityDataSerializers.f_244073_);
   private static final EntityDataAccessor<List<Long>> CLUSTER_SHIPS = SynchedEntityData.m_135353_(
      HellFireProjectile.class, TaovEntityDataSerializers.LONG_LIST
   );
   private final LazyTicker clientGuiObjectTicker = new LazyTicker(10, this::updateClientGuiObj);
   private final Vector3f lock = new Vector3f();
   private final Vector3f lockVel = new Vector3f();
   private float countRate = 1.0F;
   private long lockedShip = 1L;
   private boolean firstTick = false;

   public HellFireProjectile(EntityType<? extends FuzedBigCannonProjectile> type, Level level) {
      super(type, level);
   }

   public void setLifetime(int lifeTime) {
      this.maxLifeTime = lifeTime;
   }

   public void setControllerPosition(@Nullable BlockPos controllerPosition) {
      this.controllerPosition = controllerPosition;
   }

   private void updateClientGuiObj() {
      DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TaovClient.WORLD_OBJECT_HUD.activateObject(this.m_20148_(), new HellFireLockGuiObject(this), 20));
   }

   public void m_8119_() {
      super.m_8119_();
      if (this.m_9236_().f_46443_) {
         this.clientGuiObjectTicker.tick();
      } else {
         if (!this.firstTick) {
            this.firstTick = true;
            this.f_19804_.m_135381_(SHIP_ID, this.getSourceShip());
            this.f_19804_.m_135381_(CLUSTER_SHIPS, this.getCluster());
         }

         if (this.lockedShip != -1L && AIServer.MANAGER.getShipOf(this.lockedShip).isPresent()) {
            TaovServer.GAME_EVENT_BUS.fireEvent(new HellFireLockEvent(this.lockedShip, this));
         }

         this.updateControllerView();
      }

      if (this.lifeTime++ > this.maxLifeTime) {
         this.m_146870_();
      }
   }

   public long getSourceShip() {
      return this.m_9236_().f_46443_ ? (Long)this.f_19804_.m_135370_(SHIP_ID) : this.getPersistentData().m_128454_("source_ship_id");
   }

   public List<Long> getCluster() {
      return this.m_9236_().f_46443_ ? (List)this.f_19804_.m_135370_(CLUSTER_SHIPS) : ConstraintClusterUtil.clusterOf(this.getSourceShip()).stream().toList();
   }

   private void updateControllerView() {
      BlockPos controller = this.controllerPosition;
      if (controller != null) {
         HellFireRackBlockEntity hellfire = (HellFireRackBlockEntity)BlockEntityGetter.getLevelBlockEntityAt(
               this.m_9236_(), controller, HellFireRackBlockEntity.class
            )
            .orElse(null);
         if (hellfire != null) {
            Vector3f front = ValkyrienSkies.toJOML(this.noLockLock()).get(new Vector3f());
            Vector3f lock = hellfire.computeLockToProjectile().map(v -> v.get(new Vector3f())).orElse(front);
            Vector3f lockVel = hellfire.lockVelocityToProjectile().get(new Vector3f());
            float count = hellfire.coneRateToProjectile();
            float inaccurate = (float)hellfire.inaccurateToProjectile();
            Vector3f actual = hellfire.actualLockToProjectile().map(v -> v.get(new Vector3f())).orElse(new Vector3f());
            this.lock.set(lock);
            this.lockVel.set(lockVel);
            this.countRate = count;
            this.lockedShip = hellfire.lockedShipToProjectile();
            this.f_19804_.m_135381_(POS, lock);
            this.f_19804_.m_135381_(COUNT, count);
            this.f_19804_.m_135381_(INACCURATE, inaccurate);
            this.f_19804_.m_135381_(TARGET, actual);
            this.f_19804_.m_135381_(TARGET_V, lockVel);
         }
      }
   }

   public Vector3fc getClientTarget() {
      return (Vector3fc)this.f_19804_.m_135370_(TARGET);
   }

   private Vec3 noLockLock() {
      return this.m_20184_().m_82541_().m_82490_(10000.0).m_82549_(this.m_20182_());
   }

   private Vector3f getLock() {
      return !this.m_9236_().f_46443_ ? this.lock : this.getClientLock();
   }

   private Vector3f getLockVel() {
      return !this.m_9236_().f_46443_ ? this.lockVel : (Vector3f)this.f_19804_.m_135370_(TARGET_V);
   }

   private Vector3f getClientLock() {
      Vector3f lock = (Vector3f)this.f_19804_.m_135370_(POS);
      return (double)lock.length() < 0.001 ? this.noLockLock().m_252839_() : lock;
   }

   protected double getDragForce() {
      BallisticPropertiesComponent properties = this.getBallisticProperties();
      double vel = this.m_20184_().m_82553_();
      double formDrag = properties.drag();
      double drag = formDrag * vel;
      FluidState fluidState = this.m_9236_().m_6425_(this.m_20183_());
      if (!fluidState.m_76178_()) {
         drag += FluidDragHandler.getFluidDrag(fluidState) * formDrag * vel;
      }

      if (this.lifeTime < this.getAllProperties().thrustTime()) {
         drag += (double)(-this.getAllProperties().accel());
      }

      return drag;
   }

   protected double getGravity() {
      return this.lifeTime <= this.getAllProperties().thrustTime() ? 0.0 : super.getGravity();
   }

   public float getLockRate() {
      return !this.m_9236_().f_46443_ ? this.countRate : (Float)this.f_19804_.m_135370_(COUNT);
   }

   public float getInaccurate() {
      return (Float)this.f_19804_.m_135370_(INACCURATE);
   }

   protected Vec3 getForces(Vec3 position, Vec3 velocity) {
      Vec3 drag = super.getForces(position, velocity);
      float lockRate = this.getLockRate();
      Vector3dc targetPos = this.getLock().get(new Vector3d());
      Vector3dc targetVel = this.getLockVel().get(new Vector3d()).mul(0.05);
      Vector3dc missilePos = ValkyrienSkies.toJOML(position);
      Vector3dc missileVel = com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies.toJOML(velocity);
      double missileSpeed = missileVel.length();
      if (missileSpeed < 0.001) {
         return drag;
      } else {
         Vector3d r = targetPos.sub(missilePos, new Vector3d());
         Vector3d v_rel = targetVel.sub(missileVel, new Vector3d());
         double distSq = r.lengthSquared();
         if (distSq < 4.0) {
            return drag;
         } else {
            Vector3d omega = r.cross(v_rel, new Vector3d()).div(distSq);
            double guidanceRamp = MathUtils.clamp((double)this.lifeTime / 12.0, 0.0, 1.0);
            double N = 5.0 * (double)lockRate * 1.0 * guidanceRamp;
            if (N < 1.0E-4) {
               return drag;
            } else {
               Vector3d a_cmd = omega.cross(missileVel, new Vector3d()).mul(N);
               double maxGuidanceAccel = 0.08 + 0.26999999999999996 * guidanceRamp;
               if (a_cmd.lengthSquared() > maxGuidanceAccel * maxGuidanceAccel) {
                  a_cmd.normalize(maxGuidanceAccel);
               }

               Vector3dc predictVel = missileVel.add(a_cmd, new Vector3d());
               if (predictVel.length() > missileSpeed) {
                  Vector3dc clampVel = predictVel.normalize(missileSpeed, new Vector3d());
                  a_cmd.set(clampVel.sub(missileVel, new Vector3d()));
               }

               Vector3dc inducedDrag = MathUtils.safeNormalize(missileVel).mul(-a_cmd.length() * 0.4);
               return drag.m_82549_(com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies.toMinecraft(a_cmd.add(inducedDrag)));
            }
         }
      }
   }

   protected void m_8097_() {
      super.m_8097_();
      this.f_19804_.m_135372_(POS, new Vector3f());
      this.f_19804_.m_135372_(COUNT, 1.0F);
      this.f_19804_.m_135372_(INACCURATE, 40.0F);
      this.f_19804_.m_135372_(SHIP_ID, -1L);
      this.f_19804_.m_135372_(TARGET, new Vector3f());
      this.f_19804_.m_135372_(TARGET_V, new Vector3f());
      this.f_19804_.m_135372_(CLUSTER_SHIPS, new ArrayList());
   }

   protected void detonate(Position position) {
      ShellExplosion explosion = new ShellExplosion(
         this.m_9236_(),
         this,
         this.indirectArtilleryFire(false),
         position.m_7096_(),
         position.m_7098_(),
         position.m_7094_(),
         this.getAllProperties().explosion(),
         false,
         ((GriefState)CBCConfigs.SERVER.munitions.damageRestriction.get()).explosiveInteraction()
      );
      CreateBigCannons.handleCustomExplosion(this.m_9236_(), explosion);
   }

   public BlockState getRenderedBlockState() {
      return (BlockState)TaovWeaponBlocks.HELL_FIRE_MISSILE.getDefaultState().m_61124_(BlockStateProperties.f_61372_, Direction.NORTH);
   }

   @NotNull
   protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
      return new BigCannonProjectilePropertiesComponent(0.0F, 0.0F, false, 0.0F);
   }

   @NotNull
   protected BigCannonFuzePropertiesComponent getFuzeProperties() {
      return new BigCannonFuzePropertiesComponent(false);
   }

   @NotNull
   protected BallisticPropertiesComponent getBallisticProperties() {
      return this.getAllProperties().ballistic();
   }

   @NotNull
   public EntityDamagePropertiesComponent getDamageProperties() {
      return new EntityDamagePropertiesComponent(10.0F, true, true, true, 1.0F);
   }

   protected HellFireProperty getAllProperties() {
      return (HellFireProperty)TaovMunitionPropertiesHandlers.HELLFIRE.getPropertiesOf(this);
   }
}
