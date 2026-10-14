package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.eo.EoMouseInput;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Group;

/** Intercept before Entity.turn clamps pitch; do not steal and undo player look afterwards. */
@Mixin(MouseHandler.class)
public abstract class MixinMouseHandlerEo {
    // turn is inherited from Entity; Forge's AP cannot remap the LocalPlayer invocation owner.
    // The mandatory group requires exactly one of the verified development/SRG call sites.
    @Group(name = "eo_mouse_turn", min = 1, max = 1)
    @Redirect(method = {"turnPlayer", "m_91523_"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V", remap = false), remap = false, require = 0)
    private void radaraddon$opticalMouse(LocalPlayer player, double yaw, double pitch) {
        if (!EoMouseInput.capture(yaw, pitch)) player.turn(yaw, pitch);
    }
    @Group(name = "eo_mouse_turn", min = 1, max = 1)
    @Redirect(method = {"turnPlayer", "m_91523_"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;m_19884_(DD)V", remap = false), remap = false, require = 0)
    private void radaraddon$opticalMouseSrg(LocalPlayer player, double yaw, double pitch) {
        if (!EoMouseInput.capture(yaw, pitch)) player.turn(yaw, pitch);
    }
}
