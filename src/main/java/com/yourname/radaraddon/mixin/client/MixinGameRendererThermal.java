package com.yourname.radaraddon.mixin.client;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=GameRenderer.class,priority=500)
public abstract class MixinGameRendererThermal {
    @Inject(method={"renderLevel", "m_109089_"},at=@At("RETURN"),remap=false)
    private void radaraddon$thermalFinal(float partial,long nanos,PoseStack pose,CallbackInfo ci) {
        com.yourname.radaraddon.client.LaserPodFlirEffects.composite(partial);
    }
}
