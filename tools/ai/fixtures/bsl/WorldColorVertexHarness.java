package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class WorldColorVertexHarness {
    private static void verify(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static void run(boolean pack, boolean texture, VertexFormat.Mode mode) {
        ShaderPipelineCompat.active = pack;
        WorldColorBuffer builder = new WorldColorBuffer(128);
        var input = texture ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR;
        builder.beginMaterial(mode, input, texture);
        int count = mode==VertexFormat.Mode.DEBUG_LINES ? 2 : mode==VertexFormat.Mode.TRIANGLES ? 3 : 4;
        float[] alphas = {0.015f,0.075f,.21f,.9f};
        for (int i=0;i<count;i++) {
            var vertex=builder.vertex(i,2,-3);
            if (texture) vertex.uv(1.5f+i, -.25f);
            vertex.color(.8f,.6f,.2f,alphas[i]).endVertex();
        }
        var batch=builder.end();
        try {
            var format=pack?DefaultVertexFormat.NEW_ENTITY:input;
            verify(batch.drawState().format()==format,"mesh/stock program format");
            ByteBuffer bytes=batch.vertexBuffer().order(ByteOrder.nativeOrder());
            verify(bytes.remaining()==count*format.getVertexSize(),"vertex count and stride");
            for(int i=0;i<count;i++){
                int base=i*format.getVertexSize();
                verify(bytes.getFloat(base)==i && bytes.getFloat(base+8)==-3,"position");
                int color=base+(texture&&!pack?20:12);
                verify(Byte.toUnsignedInt(bytes.get(color+3))==(int)(255*alphas[i]),"low alpha survived");
                verify(Byte.toUnsignedInt(bytes.get(color+1))==(int)(255*.6f),"tint survived");
                if(pack||texture){
                    int uv=base+(pack?16:12);
                    verify(bytes.getFloat(uv)==(texture?1.5f+i:.5f),"unclamped U");
                    verify(bytes.getFloat(uv+4)==(texture?-.25f:.5f),"V");
                }
                if(pack){
                    verify(bytes.getInt(base+24)==OverlayTexture.NO_OVERLAY,"overlay");
                    verify(bytes.getInt(base+28)==LightTexture.FULL_BRIGHT,"light");
                    verify(bytes.get(base+33)==127 && bytes.get(base+34)==0,"normal");
                }
            }
        }finally{batch.release();}
    }
    public static void main(String[] args) {
        // WorldColorBuffer reads the frame's view rotation; no level frame here, so marks keep world up.
        com.mojang.blaze3d.systems.RenderSystem.initRenderThread();
        for(boolean pack:new boolean[]{false,true}) {
            run(pack,false,VertexFormat.Mode.DEBUG_LINES);
            run(pack,false,VertexFormat.Mode.QUADS);
            run(pack,true,VertexFormat.Mode.TRIANGLES);
        }
        var originalSteel = new WorldColorBuffer(128);
        originalSteel.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        BufferBuilder.RenderedBuffer empty=originalSteel.end();
        try{verify(empty.drawState().format()==DefaultVertexFormat.POSITION_TEX_COLOR,"unselected textured pathway");}
        finally{empty.release();}
        System.out.println("PASS real Minecraft marker/trail buffers: packed/off line, quad, textured triangle, vanilla steel");
    }
}
