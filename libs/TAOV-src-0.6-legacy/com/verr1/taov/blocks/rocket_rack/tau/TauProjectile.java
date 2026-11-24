package com.verr1.taov.blocks.rocket_rack.tau;

import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.rocket_rack.IAvoidShooter;
import com.verr1.taov.index.TaovMunitionPropertiesHandlers;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import com.verr1.taov.util.TaovMathUtils;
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
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.ImpactResult;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonFuzePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.FluidDragHandler;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;

public class TauProjectile extends FuzedBigCannonProjectile implements IAvoidShooter {
   private int maxLifeTime = 200;
   private int lifeTime = 0;
   @Nullable
   private BlockPos controllerPosition = null;
   @Nullable
   private Vector3f[] controllerView = null;
   private static final EntityDataAccessor<Vector3f> VIEW = SynchedEntityData.m_135353_(TauProjectile.class, EntityDataSerializers.f_268676_);
   private static final EntityDataAccessor<Vector3f> POS = SynchedEntityData.m_135353_(TauProjectile.class, EntityDataSerializers.f_268676_);

   public TauProjectile(EntityType<? extends FuzedBigCannonProjectile> type, Level level) {
      super(type, level);
   }

   protected void m_8097_() {
      super.m_8097_();
      this.f_19804_.m_135372_(POS, new Vector3f());
      this.f_19804_.m_135372_(VIEW, new Vector3f());
   }

   @NotNull
   public EntityDamagePropertiesComponent getDamageProperties() {
      return new EntityDamagePropertiesComponent(10.0F, true, true, true, 1.0F);
   }

   public void detonateManual() {
      this.detonate();
      this.m_146870_();
   }

   public void setControllerPosition(@Nullable BlockPos controllerPosition) {
      this.controllerPosition = controllerPosition;
   }

   public void setLifetime(int lifeTime) {
      this.maxLifeTime = lifeTime;
   }

   public void m_8119_() {
      super.m_8119_();
      if (!this.m_9236_().f_46443_) {
         this.updateControllerView();
      }

      if (this.lifeTime++ > this.maxLifeTime) {
         this.m_146870_();
      }
   }

   protected double getDragForce() {
      BallisticPropertiesComponent properties = this.getBallisticProperties();
      double vel = this.m_20184_().m_82553_();
      double ssVel = (double)this.getAllProperties().steadyVel();
      double formDrag = properties.drag();
      double drag = formDrag * vel;
      FluidState fluidState = this.m_9236_().m_6425_(this.m_20183_());
      if (!fluidState.m_76178_()) {
         drag += FluidDragHandler.getFluidDrag(fluidState) * formDrag * vel;
      }

      if (this.lifeTime < this.getAllProperties().thrustTime()) {
         drag += 0.12 * -MathUtils.relu(ssVel - vel);
      }

      return drag;
   }

   protected boolean onImpact(HitResult hitResult, ImpactResult impactResult, ProjectileContext projectileContext) {
      super.onImpact(hitResult, impactResult, projectileContext);
      return true;
   }

   @NotNull
   protected BigCannonFuzePropertiesComponent getFuzeProperties() {
      return new BigCannonFuzePropertiesComponent(false);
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

   protected Vec3 getForces(Vec3 position, Vec3 velocity) {
      Vec3 drag = super.getForces(position, velocity);
      Vector3fc[] pv = this.getControllerView();
      if (pv == null) {
         return drag;
      } else {
         Vector3dc vel = ValkyrienSkies.toJOML(this.m_20184_());
         Vector3dc veld = MathUtils.safeNormalize(vel);
         Vector3dc view = pv[1].get(new Vector3d());
         Vector3dc pivot = TaovMathUtils.rotateAlign(veld, view, Math.toRadians(12.0));
         Vector3dc force = pivot.sub(veld, new Vector3d()).mul(vel.length());
         return drag.m_82549_(ValkyrienSkies.toMinecraft(force));
      }
   }

   @Nullable
   private Vector3f[] getClientControllerView() {
      return new Vector3f[]{nonNull((Vector3f)this.f_19804_.m_135370_(POS)), nonNull((Vector3f)this.f_19804_.m_135370_(VIEW))};
   }

   private static Vector3f nonNull(@Nullable Vector3f v) {
      return v == null ? new Vector3f() : v;
   }

   @Nullable
   private Vector3f[] getControllerView() {
      return this.m_9236_().f_46443_ ? this.getClientControllerView() : this.controllerView;
   }

   private void updateControllerView() {
      BlockPos controller = this.controllerPosition;
      if (controller != null) {
         TauRackBlockEntity tau = (TauRackBlockEntity)BlockEntityGetter.getLevelBlockEntityAt(this.m_9236_(), controller, TauRackBlockEntity.class)
            .orElse(null);
         if (tau != null) {
            Vector3f view = tau.getViewVector().get(new Vector3f());
            Vector3f pos = tau.getViewPosition().get(new Vector3f());
            this.controllerView = new Vector3f[]{pos, view};
            this.f_19804_.m_135381_(VIEW, view);
            this.f_19804_.m_135381_(POS, pos);
         }
      }
   }

   public BlockState getRenderedBlockState() {
      return (BlockState)TaovWeaponBlocks.TAU_MISSILE.getDefaultState().m_61124_(BlockStateProperties.f_61372_, Direction.NORTH);
   }

   @NotNull
   protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
      return new BigCannonProjectilePropertiesComponent(0.0F, 0.0F, false, 0.0F);
   }

   @NotNull
   protected BallisticPropertiesComponent getBallisticProperties() {
      return this.getAllProperties().ballistic();
   }

   protected TauProperty getAllProperties() {
      return (TauProperty)TaovMunitionPropertiesHandlers.TAU.getPropertiesOf(this);
   }
}
