package com.verr1.taov.foundation.client.info_display.info_getter;

import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedDualCannonContraption;
import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedProjectileRackContraption;
import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedTorpedoTubeContraption;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.breeches.quick_firing_breech.DualCannonQuickfiringBreechBlockEntity;
import com.cainiao1053.cbcmoreshells.cannons.projectile_rack.breeches.quick_firing_breech.ProjectileRackQuickfiringBreechBlockEntity;
import com.cainiao1053.cbcmoreshells.cannons.torpedo_tube.breeches.quick_firing_breech.TorpQuickfiringBreechBlockEntity;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import java.lang.reflect.Field;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;

public class CannonMountReloadGetter implements NetInfoGetter<CannonMountBlockEntity> {
   public float get(CannonMountBlockEntity blockEntity) {
      return Optional.ofNullable(blockEntity)
         .map(CannonMountBlockEntity::getContraption)
         .<Contraption>map(AbstractContraptionEntity::getContraption)
         .filter(co -> co instanceof AbstractMountedCannonContraption)
         .map(AbstractMountedCannonContraption.class::cast)
         .map(
            cannon -> {
               Direction pushDirection = cannon.initialOrientation();
               Direction extractDirection = pushDirection.m_122424_();
               BlockPos startPos = cannon.getStartPos();
               BlockPos breechPos = startPos.m_121945_(extractDirection);
               if (cannon instanceof MountedBigCannonContraption bigCannon) {
                  return handleBigCannonReload((BlockEntity)bigCannon.presentBlockEntities.get(breechPos));
               } else if (cannon instanceof MountedTorpedoTubeContraption torpedo) {
                  return handleTorpedoReload((BlockEntity)torpedo.presentBlockEntities.get(breechPos));
               } else if (cannon instanceof MountedDualCannonContraption dualCannon) {
                  return handleDualCannonCommandReload((BlockEntity)dualCannon.presentBlockEntities.get(breechPos));
               } else {
                  return cannon instanceof MountedProjectileRackContraption rack
                     ? handleProjectileRackReload((BlockEntity)rack.presentBlockEntities.get(breechPos))
                     : 0.0F;
               }
            }
         )
         .orElse(0.0F);
   }

   public float getSecond(CannonMountBlockEntity blockEntity) {
      return Optional.ofNullable(blockEntity)
         .map(CannonMountBlockEntity::getContraption)
         .<Contraption>map(AbstractContraptionEntity::getContraption)
         .filter(co -> co instanceof AbstractMountedCannonContraption)
         .map(AbstractMountedCannonContraption.class::cast)
         .map(cannon -> cannon instanceof MountedDualCannonContraption dualCannon ? handleDualCannonCommandCooldown(dualCannon) : 0.0F)
         .orElse(0.0F);
   }

   @Override
   public Class<CannonMountBlockEntity> clazz() {
      return CannonMountBlockEntity.class;
   }

   public static float handleBigCannonReload(BlockEntity breech) {
      return breech instanceof QuickfiringBreechBlockEntity qfb ? (float)reflectGetCooldown(qfb) / 20.0F : 0.0F;
   }

   public static float handleTorpedoReload(BlockEntity breech) {
      return breech instanceof TorpQuickfiringBreechBlockEntity tqfb ? (float)tqfb.getBreechCooldown() / 20.0F : 0.0F;
   }

   public static float handleDualCannonCommandReload(BlockEntity breech) {
      return breech instanceof DualCannonQuickfiringBreechBlockEntity qfb ? (float)qfb.getBreechCooldown() / 20.0F : 0.0F;
   }

   public static float handleDualCannonCommandCooldown(MountedDualCannonContraption dualCannon) {
      return dualCannon.getCommandCooldown() > 0 ? (float)dualCannon.getCommandCooldown() / 20.0F : (float)dualCannon.getCommandLeft() / 20.0F;
   }

   public static float handleProjectileRackReload(BlockEntity breech) {
      return breech instanceof ProjectileRackQuickfiringBreechBlockEntity pqfb ? (float)pqfb.getBreechCooldown() / 20.0F : 0.0F;
   }

   private static int reflectGetCooldown(BlockEntity blockEntity) {
      try {
         Class<?> clazz = blockEntity.getClass();
         Field field = clazz.getDeclaredField("loadingCooldown");
         field.setAccessible(true);
         return (Integer)field.get(blockEntity);
      } catch (Exception var3) {
         return 0;
      }
   }
}
