package com.verr1.taov.mixin.track;

import com.mojang.datafixers.util.Pair;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.mixinduck.ITrackableExplosion;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import org.valkyrienskies.mod.common.BlockStateInfo;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin({Explosion.class})
public class MixinExplosion implements ITrackableExplosion {
   @Unique
   private double taovmod$destroyedMass = 0.0;
   @Shadow
   @Final
   private Level f_46012_;

   @Inject(
      method = {"finalizeExplosion"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/block/state/BlockState;onBlockExploded(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Explosion;)V",
         remap = false
      )},
      locals = LocalCapture.CAPTURE_FAILSOFT
   )
   void trackExplode(
      boolean p_46076_,
      CallbackInfo ci,
      boolean flag,
      ObjectArrayList<Pair<ItemStack, BlockPos>> objectarraylist,
      boolean flag1,
      ObjectListIterator<Pair<ItemStack, BlockPos>> iter,
      BlockPos blockpos,
      BlockState blockstate,
      Block block,
      BlockPos immutable
   ) {
      if (!this.f_46012_.f_46443_) {
         if (VSGameUtilsKt.isBlockInShipyard(this.f_46012_, blockpos)) {
            double d0 = Optional.ofNullable(BlockStateInfo.INSTANCE.get(blockstate)).<Double>map(kotlin.Pair::getFirst).orElse(2.0);
            double d = 1.0;
            TaovDebugUtils.LOGGER.info("Explosion destroyed block at {}, state: {}, mass: {}, try actual: {}", immutable, blockstate, d, d0);
            this.taovmod$destroyedMass = this.taovmod$destroyedMass + Math.max(d, d0);
         }
      }
   }

   @Inject(
      method = {"finalizeExplosion"},
      at = {@At("RETURN")}
   )
   void fireEvent(boolean p_46076_, CallbackInfo ci) {
      TaovDebugUtils.LOGGER.info("Explosion destroyed total mass: {} kg", this.taovmod$destroyedMass);
      ProjectileTracker.onExplosionDetonate((Explosion)this, this.f_46012_);
   }

   @Override
   public double taovmod$destroyedMass() {
      return this.taovmod$destroyedMass;
   }
}
