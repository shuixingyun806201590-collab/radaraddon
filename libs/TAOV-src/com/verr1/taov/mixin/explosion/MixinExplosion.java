package com.verr1.taov.mixin.explosion;

import com.google.common.collect.Sets;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.verr1.taov.Config;
import com.verr1.taov.misc.explosion.ExplosionQueryResult;
import com.verr1.taov.misc.explosion.WorldWithExplosionQuery;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin({Explosion.class})
public class MixinExplosion {
   @Shadow
   @Final
   private double f_46013_;
   @Shadow
   @Final
   private double f_46014_;
   @Shadow
   @Final
   private double f_46015_;
   @Shadow
   @Final
   private Level f_46012_;
   @Shadow
   @Final
   private float f_46017_;
   @Shadow
   @Final
   private ExplosionDamageCalculator f_46019_;
   @Shadow
   @Final
   private ObjectArrayList<BlockPos> f_46020_;

   @Inject(
      method = {"explode"},
      at = {@At("HEAD")},
      cancellable = true
   )
   void disableVsPerShipSolution(CallbackInfo ci) {
      if (Config.ENABLE_SHIP_BLOCKING_EXPLOSION && VSGameUtilsKt.isBlockInShipyard(this.f_46012_, this.f_46013_, this.f_46014_, this.f_46015_)) {
         ci.cancel();
      }
   }

   @WrapOperation(
      method = {"explode"},
      at = {@At(
         value = "INVOKE",
         target = "Lit/unimi/dsi/fastutil/objects/ObjectArrayList;addAll(Ljava/util/Collection;)Z",
         remap = false
      )}
   )
   private boolean recomputeCorrect(ObjectArrayList<BlockPos> toBlow, Collection<BlockPos> originalSet, Operation<Boolean> original) {
      if (!Config.ENABLE_SHIP_BLOCKING_EXPLOSION) {
         return (Boolean)original.call(new Object[]{toBlow, originalSet});
      } else {
         Explosion self = Explosion.class.cast(this);
         Set<BlockPos> set = Sets.newHashSet();
         WorldWithExplosionQuery wwe = new WorldWithExplosionQuery(
            this.f_46012_, new Vector3d(this.f_46013_, this.f_46014_, this.f_46015_), (double)this.f_46017_
         );

         for (int j = 0; j < 16; j++) {
            for (int k = 0; k < 16; k++) {
               for (int l = 0; l < 16; l++) {
                  if (j == 0 || j == 15 || k == 0 || k == 15 || l == 0 || l == 15) {
                     double d0 = (double)((float)j / 15.0F * 2.0F - 1.0F);
                     double d1 = (double)((float)k / 15.0F * 2.0F - 1.0F);
                     double d2 = (double)((float)l / 15.0F * 2.0F - 1.0F);
                     double d3 = Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
                     d0 /= d3;
                     d1 /= d3;
                     d2 /= d3;
                     float f = this.f_46017_ * (0.7F + this.f_46012_.f_46441_.m_188501_() * 0.6F);
                     double dist = 0.0;
                     wwe.setDirection(d0, d1, d2);

                     while (f > 0.0F) {
                        for (ExplosionQueryResult res : wwe.get(dist, Integer.MAX_VALUE)) {
                           boolean isFluid = !res.state().m_60819_().m_76178_();
                           BlockState blockstate = isFluid ? Blocks.f_50016_.m_49966_() : res.state();
                           FluidState fluidstate = Fluids.f_76191_.m_76145_();
                           BlockPos originalPos = res.actualPosition();
                           float nerf = (float)res.nerf();
                           Optional<Float> optional = this.f_46019_.m_6617_(self, this.f_46012_, originalPos, blockstate, fluidstate);
                           if (optional.isPresent()) {
                              f -= (optional.get() * nerf + 0.3F) * 0.3F;
                           }

                           if (!isFluid && f > 0.0F && this.f_46019_.m_6714_(self, this.f_46012_, originalPos, blockstate, f)) {
                              set.add(originalPos);
                           }

                           if (f <= 0.0F) {
                              break;
                           }
                        }

                        dist += 0.3F;
                        f -= 0.22500001F;
                     }
                  }
               }
            }
         }

         return this.f_46020_.addAll(set);
      }
   }
}
