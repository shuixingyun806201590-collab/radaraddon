package com.verr1.controlcraft.mixin;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({Contraption.class})
public abstract class MixinContraption {
   @Shadow(
      remap = false
   )
   protected abstract BlockPos toLocalPos(BlockPos var1);

   @Inject(
      method = {"getBlockEntityNBT"},
      at = {@At("HEAD")},
      cancellable = true,
      remap = false
   )
   void controlCraft$getBlockEntityNBT(Level world, BlockPos pos, CallbackInfoReturnable<CompoundTag> cir) {
      BlockEntity blockEntity = world.m_7702_(pos);
      if (blockEntity == null) {
         cir.setReturnValue(null);
         cir.cancel();
      } else {
         CompoundTag nbt = blockEntity.m_187480_();
         if (blockEntity instanceof SpatialAnchorBlockEntity spatial) {
            nbt.m_128356_("protocol", spatial.getProtocol());
         } else {
            nbt.m_128473_("x");
            nbt.m_128473_("y");
            nbt.m_128473_("z");
         }

         if ((blockEntity instanceof FluidTankBlockEntity || blockEntity instanceof ItemVaultBlockEntity) && nbt.m_128441_("Controller")) {
            nbt.m_128365_("Controller", NbtUtils.m_129224_(this.toLocalPos(NbtUtils.m_129239_(nbt.m_128469_("Controller")))));
         }

         cir.setReturnValue(nbt);
         cir.cancel();
      }
   }
}
