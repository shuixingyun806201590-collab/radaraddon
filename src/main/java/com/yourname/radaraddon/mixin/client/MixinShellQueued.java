package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.farshell.client.ShellClient;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class MixinShellQueued {
    @Inject(method={"render","m_114384_"},at=@At("RETURN"),remap=false,require=0)
    private void radaraddon$proxyQueued(Entity e,double x,double y,double z,float yaw,float partial,PoseStack pose,
                                        MultiBufferSource buffers,int light,CallbackInfo ci){
        if(e instanceof AbstractContraptionEntity)ShellClient.drawn(e);
    }
}
