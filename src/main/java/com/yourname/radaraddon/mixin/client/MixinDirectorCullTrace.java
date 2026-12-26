package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.director.DirectorTrace;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class MixinDirectorCullTrace {
    @Inject(method={"prepareCullFrustum","m_253210_"}, at=@At("HEAD"), remap=false, require=0)
    private void director$cull(PoseStack pose, Vec3 at, Matrix4f projection, CallbackInfo ci) {
        DirectorTrace.cull(at);
    }
}
