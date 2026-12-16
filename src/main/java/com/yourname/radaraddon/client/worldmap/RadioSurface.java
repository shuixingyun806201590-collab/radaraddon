package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.util.concurrent.CompletableFuture;

/** Render-thread ownership. The worker receives only a frozen tile. */
final class RadioSurface {
    long revision=-1,started,used;
    CompletableFuture<int[]> result;
    ResourceLocation id;
    private DynamicTexture texture;
    private NativeImage pixels;

    void upload(int[] colors,int side){
        if(pixels==null){
            pixels=new NativeImage(NativeImage.Format.RGBA,side,side,false);
            texture=new DynamicTexture(pixels);
            id=Minecraft.getInstance().getTextureManager().register("radaraddon_radio_gps",texture);
        }
        for(int i=0;i<colors.length;i++){
            int c=colors[i];
            pixels.setPixelRGBA(i%side,i/side,(c&0xff00ff00)|((c>>>16)&255)|((c&255)<<16));
        }
        ShaderPipelineCompat.aroundTextureUpload(texture::upload);
    }
    void close(){
        if(result!=null)result.cancel(false);
        if(id!=null)Minecraft.getInstance().getTextureManager().release(id);
        id=null;texture=null;pixels=null;result=null;
    }
}
