package com.yourname.radaraddon.client.thermal;
import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
/** Quads are collected while building, then uploaded once; the frame loop only issues one draw per section. */
public final class ThermalSectionMesh {
    public final ThermalSectionKey key;
    public final List<ThermalSurfaceQuad> quads=new ArrayList<>();
    public long builtTick,lastWantedTick;
    public int quadTotal;
    VertexBuffer gpu;
    public ThermalSectionMesh(ThermalSectionKey key,long tick){this.key=key;builtTick=lastWantedTick=tick;}
    /** Render thread only. Positions stay relative to the section, as in the CPU path it replaces. */
    void upload(BufferBuilder builder){
        quadTotal=quads.size();
        if(quadTotal==0)return;
        builder.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR_TEX);
        for(var surface:quads){
            int[] vertices=surface.quad().getVertices();int stride=vertices.length/4;
            int color=(int)(surface.heat()*(.86+.14*Math.abs(surface.quad().getDirection().getStepY())));
            for(int i=0;i<4;i++){
                int offset=i*stride;
                builder.vertex(surface.x()+Float.intBitsToFloat(vertices[offset]),surface.y()+Float.intBitsToFloat(vertices[offset+1]),surface.z()+Float.intBitsToFloat(vertices[offset+2]))
                        .color(color,color,color,255).uv(Float.intBitsToFloat(vertices[offset+4]),Float.intBitsToFloat(vertices[offset+5])).endVertex();
            }
        }
        gpu=new VertexBuffer(VertexBuffer.Usage.STATIC);
        gpu.bind();gpu.upload(builder.end());VertexBuffer.unbind();
        quads.clear();
    }
    void close(){if(gpu!=null){gpu.close();gpu=null;}}
}
