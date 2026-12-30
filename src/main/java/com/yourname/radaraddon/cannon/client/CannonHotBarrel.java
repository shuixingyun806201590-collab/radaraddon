package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.joml.Matrix4f;

import java.util.List;

/** The rigid barrel's local overlay is baked once, independent of the 25 scene light levels. */
final class CannonHotBarrel {
    private CannonHotBarrel() {}

    static VertexBuffer bake(AircraftCannonProfile gun, List<BakedQuad> faces, BufferBuilder out) {
        out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
        float[] v=new float[12];
        for (var face:faces) {
            int[] raw=face.getVertices();
            int stride=raw.length/4;
            boolean tube=true;
            float minX=Float.POSITIVE_INFINITY,maxX=Float.NEGATIVE_INFINITY,peak=0;
            for (int i=0;i<4;i++) {
                int p=i*stride;
                float x=v[i*3]=Float.intBitsToFloat(raw[p]);
                float y=v[i*3+1]=Float.intBitsToFloat(raw[p+1]);
                float z=v[i*3+2]=Float.intBitsToFloat(raw[p+2]);
                if (!CannonHeatMask.accepts(gun,x,y)) { tube=false; break; }
                minX=Math.min(minX,x); maxX=Math.max(maxX,x);
                peak=Math.max(peak,CannonHeatMask.weight(gun,x,y,z));
            }
            if (!tube || peak==0 || !CannonHeatMask.sameTube(gun,minX,maxX)) continue;
            // Some tube sides are a single long quad. Subdivide only these, never the cold mesh.
            int cuts=Math.abs(v[2]-v[11])>.55f && v[2]==v[5] && v[8]==v[11] ? 6 : 1;
            for (int k=0;k<cuts;k++) {
                float a=(float)k/cuts,b=(k+1f)/cuts;
                emit(out,gun,v,0,9,a); emit(out,gun,v,3,6,a);
                emit(out,gun,v,3,6,b); emit(out,gun,v,0,9,b);
            }
        }
        var data=out.endOrDiscardIfEmpty();
        if (data==null) return null;
        VertexBuffer vbo=new VertexBuffer(VertexBuffer.Usage.STATIC);
        vbo.bind();
        vbo.upload(data);
        return vbo;
    }

    private static void emit(BufferBuilder out,AircraftCannonProfile gun,float[] v,int a,int b,float t) {
        float x=v[a]+(v[b]-v[a])*t, y=v[a+1]+(v[b+1]-v[a+1])*t, z=v[a+2]+(v[b+2]-v[a+2])*t;
        int weight=Math.round(255*CannonHeatMask.weight(gun,x,y,z));
        out.vertex(x,y,z).color(weight,weight,weight,255).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    /** Inside the entity cutout pass, with the original depth test, lightmap and final part transform. */
    static void draw(VertexBuffer vbo,Matrix4f transform,float heat) {
        float intensity=CannonHeatMask.intensity(heat);
        if (intensity==0 || vbo==null) return;
        // Native interpolated colour + packed light + fog. No atlas sampling or custom pack shader.
        var shader=GameRenderer.getRendertypeTextBackgroundShader();
        if (shader==null) return;
        int rgb=CannonHeatMask.colour(heat);
        if (shader.COLOR_MODULATOR==null || shader.MODEL_VIEW_MATRIX==null || shader.PROJECTION_MATRIX==null) return;
        // A second pass can only add radiance, never a second copy of the fog colour.
        shader.setSampler("Sampler2",RenderSystem.getShaderTexture(2));
        shader.MODEL_VIEW_MATRIX.set(transform);
        shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        if (shader.INVERSE_VIEW_ROTATION_MATRIX!=null)
            shader.INVERSE_VIEW_ROTATION_MATRIX.set(RenderSystem.getInverseViewRotationMatrix());
        if (shader.FOG_START!=null) shader.FOG_START.set(RenderSystem.getShaderFogStart());
        if (shader.FOG_END!=null) shader.FOG_END.set(RenderSystem.getShaderFogEnd());
        if (shader.FOG_SHAPE!=null) shader.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
        if (shader.FOG_COLOR!=null) shader.FOG_COLOR.set(0,0,0,RenderSystem.getShaderFogColor()[3]);
        float scale=intensity/255;
        shader.COLOR_MODULATOR.set((rgb>>16)*scale,((rgb>>8)&255)*scale,(rgb&255)*scale,1f);
        shader.apply();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ZERO,GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false);
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-.15f,-1f);
        try {
            vbo.bind();
            vbo.draw();
        } finally {
            shader.clear();
            RenderSystem.polygonOffset(0,0);
            RenderSystem.disablePolygonOffset();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }
}
