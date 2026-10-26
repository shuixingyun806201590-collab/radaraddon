package com.yourname.radaraddon.linecharge.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaternionf;

/** One glTF node of the UR-77 bay as imported by tools/ai/import_ur77.py: rest TRS, local mesh, raise / flash keys. */
public final class Ur77Node {
    final String name;
    final int parent;
    final boolean emissive;
    private final float[] t,r,s;
    private final List<float[]> quads=new ArrayList<>();
    private final float[][] raiseT,raiseR,raiseS,flashS;
    final List<Ur77Node> children=new ArrayList<>();
    Ur77Node(JsonObject j){
        name=j.get("name").getAsString();parent=j.get("parent").getAsInt();emissive=j.get("emissive").getAsBoolean();
        t=floats(j.getAsJsonArray("t"));r=floats(j.getAsJsonArray("r"));s=floats(j.getAsJsonArray("s"));
        for(JsonElement e:j.getAsJsonArray("q"))quads.add(floats(e.getAsJsonArray()));
        JsonObject raise=j.getAsJsonObject("raise"),flash=j.getAsJsonObject("flash");
        raiseT=keys(raise,"t");raiseR=keys(raise,"r");raiseS=keys(raise,"s");flashS=keys(flash,"s");
    }
    private static float[] floats(JsonArray a){float[] f=new float[a.size()];for(int i=0;i<f.length;i++)f[i]=a.get(i).getAsFloat();return f;}
    private static float[][] keys(JsonObject o,String k){
        if(o==null||!o.has(k))return null;
        JsonArray a=o.getAsJsonArray(k);float[][] out=new float[a.size()][];
        for(int i=0;i<out.length;i++)out[i]=floats(a.get(i).getAsJsonArray());
        return out.length==0?null:out;
    }
    /** Linear sample of a key track (time first); quaternions are lerped and renormalised (keys are 0.1 s apart). */
    private static float[] sample(float[][] keys,float time,float[] rest){
        if(keys==null||time<0)return rest;
        int n=keys[0].length-1;float[] out=new float[n];
        if(time<=keys[0][0]){System.arraycopy(keys[0],1,out,0,n);return out;}
        for(int i=1;i<keys.length;i++)if(time<=keys[i][0]){
            float[] a=keys[i-1],b=keys[i];float f=(time-a[0])/Math.max(1e-5f,b[0]-a[0]);
            float dot=0;if(n==4)for(int k=0;k<4;k++)dot+=a[k+1]*b[k+1];
            float sign=dot<0?-1:1;
            for(int k=0;k<n;k++)out[k]=a[k+1]+(b[k+1]*sign-a[k+1])*f;
            return out;
        }
        System.arraycopy(keys[keys.length-1],1,out,0,n);return out;
    }
    /**
     * Draw this node and its children. raise: seconds into raise_launcher (-1 = stowed rest pose); flash: seconds into
     * the launch for the exhaust (-1 = off). own=false draws the subtree at this node's origin (the flying rocket).
     */
    void draw(PoseStack p,VertexConsumer out,int light,int overlay,float raise,float flash,boolean own,java.util.function.Predicate<Ur77Node> skip){
        if(skip!=null&&skip.test(this))return;
        float[] tt=own?sample(raiseT,raise,t):null,rr=own?sample(raiseR,raise,r):null,ss=own?sample(raiseS,raise,s):s;
        if(flashS!=null)ss=sample(flashS,flash,s);
        if(Math.min(ss[0],Math.min(ss[1],ss[2]))<1e-3)return;
        p.pushPose();
        if(own){
            p.translate(tt[0],tt[1],tt[2]);
            float len=(float)Math.sqrt(rr[0]*rr[0]+rr[1]*rr[1]+rr[2]*rr[2]+rr[3]*rr[3]);
            if(len>1e-6)p.mulPose(new Quaternionf(rr[0]/len,rr[1]/len,rr[2]/len,rr[3]/len));
        }
        p.scale(ss[0],ss[1],ss[2]);
        var pose=p.last();
        int l=emissive?0x00F000F0:light;
        for(float[] q:quads)for(int i=0;i<32;i+=8)out.vertex(pose.pose(),q[i],q[i+1],q[i+2]).color(1f,1f,1f,1f).uv(q[i+3],q[i+4]).overlayCoords(overlay).uv2(l).normal(pose.normal(),q[i+5],q[i+6],q[i+7]).endVertex();
        for(Ur77Node c:children)c.draw(p,out,light,overlay,raise,flash,true,skip);
        p.popPose();
    }
}
