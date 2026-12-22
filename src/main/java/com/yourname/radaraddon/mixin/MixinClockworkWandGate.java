package com.yourname.radaraddon.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** On the reviewed Clockwork build the non-wand branch returns false after a
 * global VS ray cast. Test the same main hand before casting. Preserve subclasses. */
@Pseudo
@Mixin(targets = "org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderWandItem$Companion", remap = false)
public abstract class MixinClockworkWandGate {
    @Inject(method = "onAttack(Lnet/minecraft/world/entity/player/Player;)Z", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void radaraddon$skipUnrelatedClick(Player player, CallbackInfoReturnable<Boolean> cir) {
        for (Class<?> type = player.getMainHandItem().getItem().getClass(); type != null; type = type.getSuperclass()) {
            if ("org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderWandItem".equals(type.getName())) return;
        }
        cir.setReturnValue(false);
    }
}
