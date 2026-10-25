package com.verr1.taov.blocks.explosive_critical_area;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;

public class ExplosiveCriticalAreaBlock extends Block {
   public static final String ID = "explosive_critical_area";

   public ExplosiveCriticalAreaBlock(Properties properties) {
      super(properties);
   }

   public void m_5581_(@NotNull Level level, @NotNull BlockState state, @NotNull BlockHitResult hit, @NotNull Projectile projectile) {
      if (!level.f_46443_) {
         if (projectile instanceof AbstractCannonProjectile cannonPrj) {
            if (!((double)cannonPrj.getProjectileMass() < 2.5)) {
               BlockPos pos = hit.m_82425_();
               level.m_7471_(pos, false);
               ShellExplosion explosion = new ShellExplosion(
                  level,
                  null,
                  null,
                  (double)pos.m_123341_(),
                  (double)pos.m_123342_(),
                  (double)pos.m_123343_(),
                  5.5F,
                  false,
                  ((GriefState)CBCConfigs.SERVER.munitions.damageRestriction.get()).explosiveInteraction()
               );
               CreateBigCannons.handleCustomExplosion(level, explosion);
            }
         }
      }
   }

   public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
      super.onBlockExploded(state, level, pos, explosion);
   }
}
