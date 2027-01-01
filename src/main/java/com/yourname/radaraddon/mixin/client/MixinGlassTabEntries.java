package com.yourname.radaraddon.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tterrag.registrate.util.entry.RegistryEntry;
import java.util.ArrayList;
import java.util.Collection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** The local catalog can outlive entries removed by a server registry snapshot. */
@Pseudo
@Mixin(targets = "com.cyvack.crystal_clear.common.creative_tab.ItemVisibilityHandler$CrystalClearDisplay", remap = false)
abstract class MixinGlassTabEntries {
    @ModifyExpressionValue(method = {"accept", "m_257865_"}, remap = false, require = 0,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lcom/cyvack/crystal_clear/common/CCCRegistrate;getAll(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Collection;"))
    private Collection<RegistryEntry<?>> radaraddon$availableItems(Collection<RegistryEntry<?>> entries) {
        // Never edit or cache the catalog. Reconnecting can restore the full set.
        var present = new ArrayList<RegistryEntry<?>>(entries.size());
        for (var entry : entries) {
            if (entry.isPresent()) present.add(entry);
        }
        return present.size() == entries.size() ? entries : present;
    }
}
