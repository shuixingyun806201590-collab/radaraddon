package com.verr1.taov.foundation.debug;

import net.minecraft.core.Position;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.he_shell.HEShellProjectile;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class DebugHEProjectile extends HEShellProjectile {
   public DebugHEProjectile(EntityType<? extends HEShellProjectile> type, Level level) {
      super(type, level);
   }

   @NotNull
   protected BallisticPropertiesComponent getBallisticProperties() {
      BallisticPropertiesComponent original = super.getBallisticProperties();
      return new BallisticPropertiesComponent(0.0, 0.0, false, original.durabilityMass(), original.penetration(), original.toughness(), original.deflection());
   }

   protected void detonate(Position position) {
      double radius = 12.0;
      ShellExplosion explosion = new ShellExplosion(
         this.m_9236_(),
         this,
         this.indirectArtilleryFire(false),
         position.m_7096_(),
         position.m_7098_(),
         position.m_7094_(),
         (float)radius,
         false,
         ((GriefState)CBCConfigs.SERVER.munitions.damageRestriction.get()).explosiveInteraction()
      );
      CreateBigCannons.handleCustomExplosion(this.m_9236_(), explosion);
   }
}
