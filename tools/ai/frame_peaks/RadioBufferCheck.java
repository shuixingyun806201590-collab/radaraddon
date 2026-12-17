package com.yourname.radaraddon.client.backpack;

import com.mojang.blaze3d.vertex.*;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

public final class RadioBufferCheck {
    static void original(float[] t,int n,Matrix4f m,Matrix3f normal,VertexConsumer v) {
        for(int i=0;i<n;i++){
            int o=i*BackpackRadioMesh.STRIDE;
            for(int j=0;j<4;j++){
                int p=o+5*Math.min(j,2);
                v.vertex(m,t[p],t[p+1],t[p+2]).color(1f,1f,1f,1f).uv(t[p+3],t[p+4]).overlayCoords(0xa0000)
                        .uv2(0xf000f0).normal(normal,t[o+15],t[o+16],t[o+17]).endVertex();
            }
        }
    }
    public static void main(String[] args) throws Exception {
        BackpackRadioMesh mesh;
        try(var r=Files.newBufferedReader(Path.of(args[0]))) { mesh=BackpackRadioMesh.parse(r); }
        BufferBuilder old=new BufferBuilder(200000), fast=new BufferBuilder(200000);
        long[] x=new long[101], y=new long[101];
        for(int i=0;i<151;i++){
            Matrix4f mat=new Matrix4f().translation(i,-i,4).rotateXYZ(.13f*i,.27f*i,.08f).scale(.8f);
            Matrix3f normal=mat.normal(new Matrix3f());
            int n=(i&1)==1?mesh.count:mesh.iconCount;
            old.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
            fast.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
            long a=System.nanoTime();
            original(mesh.tris,n,mat,normal,old);
            long b=System.nanoTime();
            BackpackRadioRender.emit(mesh.tris,n,mat,normal,fast,0xf000f0,0xa0000,1,1,1,1);
            long c=System.nanoTime();
            if(i>=50){ x[i-50]=b-a; y[i-50]=c-b; }
            var l=old.end(); var r=fast.end();
            int mismatch=l.vertexBuffer().mismatch(r.vertexBuffer());
            if(mismatch>=0)throw new AssertionError(i+" mismatch byte "+mismatch);
            l.release();r.release();
        }
        Arrays.sort(x); Arrays.sort(y);
        System.out.printf(Locale.ROOT,"PASS 151 radio buffers identical, %d / %d triangles, median %.2f -> %.2f us%n",
                mesh.iconCount,mesh.count,x[50]/1e3,y[50]/1e3);
    }
}
