package com.yourname.radaraddon.mixin.xaero;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Account for preparing tile pixels as well as issuing the upload. MapProcessor
 * subtracts the returned cost from a local budget and still calls postUpload.
 * Keep its queue, native deadline, timers and the entire fullscreen map path. */
@Pseudo
@Mixin(targets="xaero.map.MapProcessor", remap=false)
abstract class MixinXaeroFrame {
    @Unique private long radaraddon$beforeTile;

    @Inject(method="onRenderProcess", require=1, at=@At(value="INVOKE",
        target="Lxaero/map/region/texture/RegionTexture;preUpload(Lxaero/map/MapProcessor;Lxaero/map/biome/BlockTintProvider;Lxaero/map/region/OverlayManager;Lxaero/map/region/LeveledRegion;ZLxaero/map/cache/BlockStateShortShapeCache;)V"))
    private void radaraddon$startTile(CallbackInfo ci) {
        radaraddon$beforeTile = Minecraft.getInstance().screen == null ? System.nanoTime() : 0L;
    }

    @ModifyExpressionValue(method="onRenderProcess", require=1, at=@At(value="INVOKE",
        target="Lxaero/map/region/texture/RegionTexture;uploadBuffer(Lxaero/map/highlight/DimensionHighlighterHandler;Lxaero/map/graphics/TextureUploader;Lxaero/map/region/LeveledRegion;Lxaero/map/region/texture/BranchTextureRenderer;II)J"))
    private long radaraddon$tileCost(long nativeCost, @Local(index=21) long remaining) {
        long start = radaraddon$beforeTile;
        if (start == 0L) return nativeCost;
        radaraddon$beforeTile = 0L;
        long elapsed = System.nanoTime() - start;
        // Once a single tile overruns the frame allowance, finish the current
        // tile but don't start another costly one from this frame's budget.
        return Math.max(nativeCost, elapsed >= 1_250_000L ? Math.max(elapsed, remaining) : elapsed);
    }
}
