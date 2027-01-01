package com.yourname.radaraddon.mixin.dh;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** The simulated seabed must not extrude an opaque deck up to a suspended glass stay. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.ColumnBox", remap = false)
abstract class MixinDhBridgeGlass {
    @ModifyExpressionValue(method = "addBoxQuadsToBuilder(Lcom/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodQuadBuilder;" +
            "Lcom/seibel/distanthorizons/core/pooling/PhantomArrayListCheckout;" +
            "Lcom/seibel/distanthorizons/core/level/IDhClientLevel;" +
            "SSSSSIBBBJJ[Lcom/seibel/distanthorizons/core/dataObjects/render/columnViews/ColumnArrayView;[Z)V", require = 1, remap = false,
            at = @At(value = "FIELD", target =
                    "Lcom/seibel/distanthorizons/api/enums/rendering/EDhApiTransparency;fakeTransparencyEnabled:Z"))
    private static boolean radaraddon$keepAir(boolean fake, @Local(argsOnly = true, index = 4) short height,
            @Local(argsOnly = true, index = 6) short bottom, @Local(argsOnly = true, index = 8) int colour,
            @Local(argsOnly = true, index = 12) long above) {
        // Leave water (material 12), transparent current boxes and contiguous surfaces alone.
        if (!fake || (colour >>> 24) != 255 || (above >>> 60) == 12 || (above >>> 56 & 15) == 15) return fake;
        return (above >>> 8 & 4095) <= bottom + height;
    }
}
