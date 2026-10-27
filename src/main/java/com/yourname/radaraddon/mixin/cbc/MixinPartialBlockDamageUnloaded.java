package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.destruction.CbcDamageUnloaded;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.base.PartialBlockDamageManager;

/**
 * PERF-1: CBC's damage tick no longer loads chunks; entries in unloaded chunks wait (and heal) outside its map
 * ({@link CbcDamageUnloaded}). CBC's own names are not obfuscated: remap = false.
 */
@Mixin(value = PartialBlockDamageManager.class, remap = false)
public class MixinPartialBlockDamageUnloaded {

    @Inject(method = "tick(Lnet/minecraft/world/level/Level;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$liftUnloaded(Level level, CallbackInfo ci) {
        if (CbcDamageUnloaded.before(this, level)) ci.cancel();
    }

    @Inject(method = "tick(Lnet/minecraft/world/level/Level;)V", at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$putBack(Level level, CallbackInfo ci) {
        CbcDamageUnloaded.after();
    }
}
