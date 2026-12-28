package com.yourname.radaraddon.farshell.client;

import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.farshell.ShellMesh;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/** A view-independent, centred, static VBO. Greedy faces are wound outwards. */
final class ShellGpu implements AutoCloseable {
    private static final float[] LIGHT={.77f,.83f,.55f,1f,.68f,.74f};
    private static final BufferBuilder scratch=new BufferBuilder(16384);
    private final VertexBuffer buffer=new VertexBuffer(VertexBuffer.Usage.STATIC);
    final int sx,sy,sz;
    ShellGpu(ShellMesh m){
        sx=m.sx();sy=m.sy();sz=m.sz();
        int[] f=m.faces();
        float[] origin={sx*.5f,sy*.5f,sz*.5f},base=new float[3];
        scratch.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<f.length;i+=4){
            int side=f[i+3]>>>16,axis=side>>1,u=(axis+1)%3,v=(axis+2)%3;
            int rgb=ShellMesh.expand(f[i+3]&65535);
            base[0]=f[i]-origin[0];base[1]=(f[i+1]>>>16)-origin[1];base[2]=(f[i+1]&65535)-origin[2];
            base[axis]+=side&1;
            float shade=LIGHT[side];
            int r=(int)((rgb>>16)*shade),g=(int)((rgb>>8&255)*shade),b=(int)((rgb&255)*shade);
            float left=base[u],top=base[v];
            for(int n=0;n<4;n++){
                int j=(side&1)==0?3-n:n;
                base[u]=left+(j==1||j==2?f[i+2]>>>16:0);
                base[v]=top+(j>=2?f[i+2]&65535:0);
                scratch.vertex(base[0],base[1],base[2]).color(r,g,b,255).endVertex();
            }
        }
        buffer.bind();
        buffer.upload(scratch.end());
        VertexBuffer.unbind();
    }
    void draw(ShaderInstance shader,Matrix4f model,Matrix4f projection){
        buffer.bind();buffer.drawWithShader(model,projection,shader);
    }
    public void close(){buffer.close();}
}
