package com.yourname.radaraddon.mixin.client;

import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.util.entry.RegistryEntry;
import java.util.function.Supplier;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item builders also append entries through the tab event, after the display list is built. */
@Pseudo
@Mixin(targets = "com.tterrag.registrate.util.CreativeModeTabModifier", remap = false)
abstract class MixinGlassTabAddition {
    @Inject(method = "accept(Ljava/util/function/Supplier;)V", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private void radaraddon$skipMissingCasing(Supplier<?> item, CallbackInfo ci) {
        if (item instanceof RegistryEntry<?> entry && !entry.isPresent()
                && "crystal_clear".equals(entry.getId().getNamespace())) {
            ci.cancel();
        } else if (item instanceof DataGenContext<?, ?> context) {
            // Newer item builders pass a deferred entry wrapped with its registry id.
            var id = context.getId();
            if ("crystal_clear".equals(id.getNamespace()) && !ForgeRegistries.ITEMS.containsKey(id)) {
                ci.cancel();
            }
        }
    }
}
