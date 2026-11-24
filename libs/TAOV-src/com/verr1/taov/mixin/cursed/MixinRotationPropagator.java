package com.verr1.taov.mixin.cursed;

import com.simibubi.create.content.kinetics.RotationPropagator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity;

@Mixin({RotationPropagator.class})
public class MixinRotationPropagator {
   @Redirect(
      method = {"propagateNewSource"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/Level;destroyBlock(Lnet/minecraft/core/BlockPos;Z)Z"
      )
   )
   private static boolean taov$noDestroyCannonMount(Level level, BlockPos pos, boolean dropBlock) {
      BlockEntity be = level.m_7702_(pos);
      return !(be instanceof CannonMountBlockEntity) && !(be instanceof CannonMountInterfaceBlockEntity) ? level.m_46961_(pos, dropBlock) : false;
   }
}
