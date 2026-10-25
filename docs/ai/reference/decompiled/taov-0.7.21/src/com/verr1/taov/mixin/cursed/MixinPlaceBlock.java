package com.verr1.taov.mixin.cursed;

import com.verr1.taov.TaovMod;
import com.verr1.taov.util.TaovAIUtils;
import com.verr1.taov.util.TaovMinecraftUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ItemStack.class})
public class MixinPlaceBlock {
   @Inject(
      method = {"useOn"},
      at = {@At("HEAD")},
      cancellable = true
   )
   void doNotUse(UseOnContext useOnContext, CallbackInfoReturnable<InteractionResult> cir) {
      Level world = useOnContext.m_43725_();
      Player player = useOnContext.m_43723_();
      BlockPos position = useOnContext.m_8083_();
      if (player instanceof ServerPlayer serverPlayer) {
         if (!serverPlayer.m_7500_() && !TaovMinecraftUtils.hasPermission(serverPlayer, 4) && TaovAIUtils.blockIsOnAI(position, world)) {
            cir.setReturnValue(InteractionResult.FAIL);
            cir.cancel();
            TaovMod.LOGGER.info("{} try to interact with ai ship, a likely mal-behavior", player.m_7755_());
            serverPlayer.f_8906_.m_9942_(Component.m_237113_("Invalid Interaction"));
         }
      }
   }
}
