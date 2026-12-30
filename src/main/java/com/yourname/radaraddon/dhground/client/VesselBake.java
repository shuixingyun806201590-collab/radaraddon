package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.vessel.*;
import static com.yourname.radaraddon.vessel.VesselCells.*;

/** Worker-owned vertex stream. The fourth colour byte carries face/AO or billboard type. */
record VesselBake(int step,VesselLights lights,BufferBuilder.RenderedBuffer vertices,int bytes) {
    static VesselBake build(VesselCells input,int step,int bias,int unit,VesselLights lights) {
        if (lights==null) lights=VesselLights.extract(input,bias==0);
        VesselMesh mesh=VesselMesh.bake(input,step);
        if (mesh==null) return new VesselBake(step,lights,null,0);
        int bytes=(mesh.count()+lights.lamps().size()+lights.candidates().length)*64;
        var b=new BufferBuilder(bytes/6+8);
        b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        float[] p=new float[3];
        int[] faces=mesh.faces();
        for (int i=0;i<faces.length;i+=4) {
            int k=faces[i], m=faces[i+1], side=faces[i+3], a=side/2,u=(a+1)%3,v=(a+2)%3;
            int w=faces[i+2]>>>16,h=faces[i+2]&65535;
            p[a]=(axis(k,a)+edge(m,a,side&1))*step-bias;
            float left=axis(k,u)+edge(m,u,0),right=axis(k,u)+w-1+edge(m,u,1);
            float top=axis(k,v)+edge(m,v,0),bottom=axis(k,v)+h-1+edge(m,v,1);
            for (int j=0;j<4;j++) {
                int n=(side&1)==0?3-j:j;
                p[u]=(n==1||n==2?right:left)*step-bias;
                p[v]=(n>=2?bottom:top)*step-bias;
                b.vertex(p[0]*unit,p[1]*unit,p[2]*unit).color(m>>16&255,m>>8&255,m&255,side+6*(m>>>29)).endVertex();
            }
        }
        for (var l:lights.lamps()) light(b,l,bias,unit);
        for (var l:lights.candidates()) light(b,l,bias,unit);
        return new VesselBake(step,lights,b.end(),bytes);
    }
    private static void light(BufferBuilder b,VesselLight l,int bias,int unit) {
        int m=l.rgb();
        int tag=l.type()>=160?l.type():32+l.type()+8*Math.round(l.strength()*15);
        for (int i=0;i<4;i++) b.vertex((l.x()-bias)*unit,(l.y()-bias)*unit,(l.z()-bias)*unit)
                .color(m>>16&255,m>>8&255,m&255,tag).endVertex();
    }
}
