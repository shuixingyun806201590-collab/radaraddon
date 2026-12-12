package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Time the concrete dropped-item overload only, not the synthetic Entity bridge. */
@Mixin(ItemEntityRenderer.class)
public abstract class MixinItemDrawTrace {
    @Unique private static final String radaraddon$itemSignature =
            "(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    @Unique private long radaraddon$itemStart;

    @Inject(method={"render"+radaraddon$itemSignature, "m_7392_"+radaraddon$itemSignature},
            at=@At("HEAD"), remap=false, require=0)
    private void radaraddon$beginItem(CallbackInfo ci) {
        radaraddon$itemStart = CombatPerfProbe.start();
    }

    @Inject(method={"render"+radaraddon$itemSignature, "m_7392_"+radaraddon$itemSignature},
            at=@At("RETURN"), remap=false, require=0)
    private void radaraddon$endItem(CallbackInfo ci) {
        if (radaraddon$itemStart == 0) return;
        CombatPerfProbe.end(CombatPerfProbe.ITEM_DRAW_NS, radaraddon$itemStart);
        CombatPerfProbe.count(CombatPerfProbe.ITEM_DRAWS);
        radaraddon$itemStart = 0;
    }
}
