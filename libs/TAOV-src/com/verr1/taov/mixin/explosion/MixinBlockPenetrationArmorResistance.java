package com.verr1.taov.mixin.explosion;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.verr1.taov.foundation.vs.attachments.AIManagerForceInducer;
import com.verr1.taov.misc.armor.ScaledBlockArmorPropertiesProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

@Mixin({AbstractBigCannonProjectile.class, AbstractAutocannonProjectile.class})
public class MixinBlockPenetrationArmorResistance {
   @WrapOperation(
      method = {"calculateBlockPenetration"},
      at = {@At(
         value = "INVOKE",
         target = "Lrbasamoyai/createbigcannons/block_armor_properties/BlockArmorPropertiesHandler;getProperties(Lnet/minecraft/world/level/block/state/BlockState;)Lrbasamoyai/createbigcannons/block_armor_properties/BlockArmorPropertiesProvider;"
      )},
      remap = false
   )
   private BlockArmorPropertiesProvider taovmod$wrapArmorProperties(
      BlockState state, Operation<BlockArmorPropertiesProvider> original, @Local(argsOnly = true) BlockHitResult blockHitResult
   ) {
      BlockArmorPropertiesProvider props = (BlockArmorPropertiesProvider)original.call(new Object[]{state});
      Object self = this;

      Level level;
      try {
         level = ((Entity)self).m_9236_();
      } catch (ClassCastException var11) {
         return props;
      }

      if (level.f_46443_) {
         return props;
      } else {
         BlockPos pos = blockHitResult.m_82425_();
         ServerShip ship = VSGameUtilsKt.getShipManagingPos((ServerLevel)level, pos);
         if (ship == null) {
            return props;
         } else {
            double mult = AIManagerForceInducer.getOrCreate(ship).armorResistanceMultiplier();
            return (BlockArmorPropertiesProvider)(mult == 1.0 ? props : new ScaledBlockArmorPropertiesProvider(props, mult));
         }
      }
   }
}
