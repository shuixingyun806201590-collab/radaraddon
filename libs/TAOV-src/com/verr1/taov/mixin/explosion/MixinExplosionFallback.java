package com.verr1.taov.mixin.explosion;

import com.verr1.taov.Config;
import com.verr1.taov.foundation.vs.attachments.AIManagerForceInducer;
import com.verr1.taov.mixinduck.INerfableExplosion;
import com.verr1.taov.util.TaovShipUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@Mixin({Explosion.class})
public class MixinExplosionFallback implements INerfableExplosion {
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
   @Unique
   private double taovmod$explosionResistanceModifier = 1.0;
   @Unique
   double taovmod$additionalExplosionResistance = 0.0;
   @Unique
   private static double taovmod$groundResistanceCache = Double.NaN;

   @Override
   public double taovmod$explosionResistanceModifier() {
      return this.taovmod$explosionResistanceModifier;
   }

   @Override
   public void taovmod$setExplosionResistanceModifier(double modifier) {
      this.taovmod$explosionResistanceModifier = modifier;
   }

   @Override
   public double taovmod$additionalExplosionResistance() {
      return this.taovmod$additionalExplosionResistance;
   }

   @Override
   public void taovmod$setAdditionalExplosionResistance(double resistance) {
      this.taovmod$additionalExplosionResistance = resistance;
   }

   @Inject(
      method = {"explode"},
      at = {@At("HEAD")}
   )
   void modifyResistance(CallbackInfo ci) {
      BlockPos position = BlockPos.m_274561_(this.f_46013_, this.f_46014_, this.f_46015_);
      if (!this.f_46012_.f_46443_) {
         if (!TaovShipUtils.isOnShipFastCheck(position)) {
            if (Double.isNaN(taovmod$groundResistanceCache)) {
               taovmod$groundResistanceCache = (Double)Config.GROUND_RESISTANCE_BUFF.get();
            }

            this.taovmod$additionalExplosionResistance = taovmod$groundResistanceCache;
         }

         ServerShip ship = VSGameUtilsKt.getShipManagingPos((ServerLevel)this.f_46012_, position);
         if (ship != null) {
            this.taovmod$explosionResistanceModifier = AIManagerForceInducer.getOrCreate(ship).explosionResistanceNerf();
         }
      }
   }
}
