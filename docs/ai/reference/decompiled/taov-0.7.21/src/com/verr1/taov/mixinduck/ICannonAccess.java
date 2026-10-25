package com.verr1.taov.mixinduck;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

public interface ICannonAccess {
   void taov$setYaw(float var1);

   float taov$getYaw();

   float taov$getPrevYaw();

   void taov$setPitch(float var1);

   float taov$getPitch();

   float taov$getPrevPitch();

   void taov$fire(int var1, boolean var2);

   void taov$assemble();

   void taov$disassemble();

   boolean taov$isAssembled();

   Direction taov$getInitialDirection();

   PitchOrientedContraptionEntity taov$getContraption();

   boolean taov$isRemoved();

   BlockPos taov$getBlockPos();

   ItemStack taov$reloadCannon(ItemStack var1, boolean var2);

   CannonMountInterfaceBlockEntity taov$getPitchInterface();

   CannonMountInterfaceBlockEntity taov$getYawInterface();

   Direction taovmod$facing();

   double taovmod$offset();

   double taov$getReloadTime();

   boolean taov$setExtraSpread(float var1);

   boolean taov$canAutoControl();

   double taov$getCannonAddedLifetime();

   void taov$setAllowFireByRedstone(boolean var1);

   boolean taov$getAllowFireByRedstone();
}
