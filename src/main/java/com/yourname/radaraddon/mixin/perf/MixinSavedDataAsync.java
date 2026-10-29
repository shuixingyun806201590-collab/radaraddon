package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.AsyncSavedData;
import java.io.File;
import net.minecraft.world.level.saveddata.SavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * PERF-2: radaraddon's own SavedData compress and write their file off the server thread (AsyncSavedData).
 * Other mods' SavedData keep vanilla's synchronous save. Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(SavedData.class)
public abstract class MixinSavedDataAsync {

    @Inject(method = {"save(Ljava/io/File;)V", "m_77757_(Ljava/io/File;)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$asyncSave(File file, CallbackInfo ci) {
        SavedData self = (SavedData) (Object) this;
        if (self.getClass().getName().startsWith("com.yourname.radaraddon.") && AsyncSavedData.save(self, file)) ci.cancel();
    }
}
