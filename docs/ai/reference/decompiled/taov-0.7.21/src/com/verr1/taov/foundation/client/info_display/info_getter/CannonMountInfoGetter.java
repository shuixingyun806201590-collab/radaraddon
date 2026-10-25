package com.verr1.taov.foundation.client.info_display.info_getter;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import java.lang.reflect.Field;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.config.CBCConfigs;

public class CannonMountInfoGetter implements NetInfoGetter<CannonMountBlockEntity> {
   public float get(CannonMountBlockEntity blockEntity) {
      return Optional.ofNullable(blockEntity)
         .map(CannonMountBlockEntity::getContraption)
         .<Contraption>map(AbstractContraptionEntity::getContraption)
         .filter(co -> co instanceof MountedBigCannonContraption)
         .map(MountedBigCannonContraption.class::cast)
         .map(bigCannon -> {
            Direction pushDirection = bigCannon.initialOrientation();
            Direction extractDirection = pushDirection.m_122424_();
            BlockPos startPos = bigCannon.getStartPos();
            BlockPos breechPos = startPos.m_121945_(extractDirection);
            return (BlockEntity)bigCannon.presentBlockEntities.get(breechPos);
         })
         .map(CannonMountInfoGetter::reflectGetCooldown)
         .map(f -> (float)f.intValue() / (float)((Integer)CBCConfigs.SERVER.cannons.quickfiringBreechLoadingCooldown.get()).intValue())
         .orElse(0.0F);
   }

   @Override
   public Class<CannonMountBlockEntity> clazz() {
      return CannonMountBlockEntity.class;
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
