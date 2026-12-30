package com.yourname.radaraddon.mixin.xaero;

import com.llamalad7.mixinextras.sugar.Local;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reuse the host's camera, rotation, zoom and framebuffer clipping. */
@Pseudo
@Mixin(targets="xaero.common.minimap.element.render.map.MinimapElementMapRendererHandler",remap=false)
abstract class MixinEventMinimap {
    @Unique private static MethodHandle radaraddon$map;
    @Unique private static boolean radaraddon$unavailable;

    @Inject(method="render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/entity/Entity;"
            +"Lnet/minecraft/world/entity/player/Player;DDDDDDDZFLcom/mojang/blaze3d/pipeline/RenderTarget;"
            +"Lxaero/common/IXaeroMinimap;Lxaero/common/minimap/render/MinimapRendererHelper;"
            +"Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/gui/Font;"
            +"Lxaero/common/graphics/renderer/multitexture/MultiTextureRenderTypeRendererProvider;F)V",
            at=@At("RETURN"),require=0,remap=false)
    private void radaraddon$mapMarkers(CallbackInfo ci,
            @Local(argsOnly=true,index=1) GuiGraphics graphics,
            @Local(argsOnly=true,index=4) double x, @Local(argsOnly=true,index=8) double z,
            @Local(argsOnly=true,index=10) double div, @Local(argsOnly=true,index=12) double cos,
            @Local(argsOnly=true,index=14) double sin, @Local(argsOnly=true,index=16) double zoom,
            @Local(argsOnly=true,index=26) float half) {
        if (radaraddon$unavailable) return;
        try {
            if (radaraddon$map==null) {
                var owner=Class.forName("com.yourname.radaraddon.eventplatform.air.client.AirClient");
                radaraddon$map=MethodHandles.publicLookup().findStatic(owner,"mini",
                        MethodType.methodType(void.class,GuiGraphics.class,double.class,double.class,
                                double.class,double.class,double.class,double.class,float.class));
            }
            radaraddon$map.invokeExact(graphics,x,z,div,cos,sin,zoom,half);
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) throw fatal;
            if (failure instanceof ThreadDeath death) throw death;
            radaraddon$unavailable=true;
            System.err.println("[RadarAddon] Event minimap bridge unavailable: "+failure);
        }
    }
}
