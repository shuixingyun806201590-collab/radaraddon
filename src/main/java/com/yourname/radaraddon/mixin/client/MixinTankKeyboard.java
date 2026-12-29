package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.tank.client.TankKeys;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge's Key event is posted after vanilla has dispatched the key and is not cancellable. */
@Mixin(KeyboardHandler.class)
public abstract class MixinTankKeyboard {
    @Inject(method = {"keyPress(JIIII)V", "m_90893_(JIIII)V"}, at = @At("HEAD"),
            cancellable = true, require = 1, remap = false)
    private void radaraddon$tankKey(long window, int key, int scan, int action, int modifiers, CallbackInfo ci) {
        if (TankKeys.onKey(window, key, scan, action)) ci.cancel();
    }
}
