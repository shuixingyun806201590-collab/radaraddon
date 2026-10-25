package com.verr1.taov.mixin.cursed;

import com.verr1.taov.unstable.data.schematic.SchematicDropSuppressor;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Block.class})
public class MixinBlockPopResource {
   @Inject(
      method = {"popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void taov$suppressPopResource(Level level, BlockPos pos, ItemStack stack, CallbackInfo ci) {
      if (SchematicDropSuppressor.isSuppressingDrops()) {
         ci.cancel();
      }
   }

   @Inject(
      method = {"popResourceFromFace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/item/ItemStack;)V"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void taov$suppressPopResourceFromFace(Level level, BlockPos pos, Direction direction, ItemStack stack, CallbackInfo ci) {
      if (SchematicDropSuppressor.isSuppressingDrops()) {
         ci.cancel();
      }
   }

   @Inject(
      method = {"popResource(Lnet/minecraft/world/level/Level;Ljava/util/function/Supplier;Lnet/minecraft/world/item/ItemStack;)V"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void taov$suppressSuppliedPopResource(Level level, Supplier<ItemEntity> supplier, ItemStack stack, CallbackInfo ci) {
      if (SchematicDropSuppressor.isSuppressingDrops()) {
         ci.cancel();
      }
   }
}
