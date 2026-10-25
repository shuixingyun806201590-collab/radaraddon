package com.verr1.taov.blocks.rocket_rack.hispeed_rocket;

import com.verr1.taov.blocks.rocket_rack.IAvoidShooter;
import com.verr1.taov.index.TaovMunitionPropertiesHandlers;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.NotNull;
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

public class HiSpeedRocketProjectile extends FuzedBigCannonProjectile implements IAvoidShooter {
   private int maxLifeTime = 0;
   private int lifeTime = 0;

   public HiSpeedRocketProjectile(EntityType<? extends FuzedBigCannonProjectile> type, Level level) {
      super(type, level);
   }

   @NotNull
   protected BigCannonFuzePropertiesComponent getFuzeProperties() {
      return new BigCannonFuzePropertiesComponent(false);
   }

   public void m_8119_() {
      super.m_8119_();
      if (this.lifeTime++ > this.maxLifeTime) {
         this.m_146870_();
      }
   }

   public void setLifetime(int lifeTime) {
      this.maxLifeTime = lifeTime;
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

   protected double getDragForce() {
      BallisticPropertiesComponent properties = this.getBallisticProperties();
      double vel = this.m_20184_().m_82553_();
      double formDrag = properties.drag();
      double drag = formDrag * vel;
      FluidState fluidState = this.m_9236_().m_6425_(this.m_20183_());
      if (!fluidState.m_76178_()) {
         drag += FluidDragHandler.getFluidDrag(fluidState) * formDrag * vel;
      }

      double accel = (double)this.getAllProperties().accel();
      if (this.lifeTime < this.getAllProperties().thrustTime()) {
         drag += -accel;
      }

      return drag;
   }

   protected double getGravity() {
      return this.lifeTime <= this.getAllProperties().thrustTime() ? 0.0 : super.getGravity();
   }

   public BlockState getRenderedBlockState() {
      return (BlockState)TaovWeaponBlocks.HISPEED_ROCKET.getDefaultState().m_61124_(DirectionalBlock.f_52588_, Direction.NORTH);
   }

   @NotNull
   protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
      return new BigCannonProjectilePropertiesComponent(0.0F, 0.0F, false, 0.0F);
   }

   @NotNull
   public EntityDamagePropertiesComponent getDamageProperties() {
      return new EntityDamagePropertiesComponent(10.0F, true, true, true, 1.0F);
   }

   @NotNull
   protected BallisticPropertiesComponent getBallisticProperties() {
      return this.getAllProperties().ballistic();
   }

   protected HiSpeedRocketProperty getAllProperties() {
      return (HiSpeedRocketProperty)TaovMunitionPropertiesHandlers.HISPEED.getPropertiesOf(this);
   }
}
