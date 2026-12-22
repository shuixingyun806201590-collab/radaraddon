package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import com.mojang.math.Axis;
import org.joml.Vector3f;
import java.nio.*;
import java.util.*;

/** Offline exercise of the actual Minecraft baked models and NEW_ENTITY stream.
 * Does not estimate GPU cost or FPS. All outputs retained in the same authored order. */
public final class FleetPayloadCheck {
    static final BufferBuilder buffer = new BufferBuilder(131072);
    static final int light=0xc000b0;
    static int total;
    static float maxPos,maxNormal;
    static BufferBuilder.RenderedBuffer render(FleetBakedModel baked,PoseStack p,int light) {
        buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        baked.model().renderToBuffer(p,buffer,light,OverlayTexture.NO_OVERLAY,1,1,1,1);
        return buffer.end();
    }
    static ByteBuffer bytes(BufferBuilder.RenderedBuffer b){
        ByteBuffer in=b.vertexBuffer();
        ByteBuffer out=ByteBuffer.allocate(in.remaining()).order(ByteOrder.nativeOrder()).put(in).flip();
        b.release();
        return out;
    }
    public static void main(String[] args) {
        for(var visual:new FleetVisual[]{ FleetVisual.KH38MT,FleetVisual.AIM54,FleetVisual.KH31P,FleetVisual.AIM260,
                FleetVisual.LD10,FleetVisual.KH58,FleetVisual.R37M,FleetVisual.MK62 }){
            var model=visual.factory.apply(visual.definition.get().bakeRoot());
            var root=((FleetGeometry)model).fleetRoot();
            FleetSuspensionPose.apply(visual,root);
            FleetHousingPose.apply(visual,root);
            var baked=new FleetBakedModel(model,root,root.getAllParts().toList());
            var local=bytes(render(baked,new PoseStack(),0));
            if(local.limit()%144!=0 || local.limit()<256*36)throw new AssertionError(visual);
            long[] times=new long[52];
            var p=new PoseStack();
            for(int t=0;t<times.length;t++){
                p.pushPose();
                p.translate(4.4,-5.5,7.125);
                p.mulPose(Axis.YP.rotationDegrees(t*17));
                p.mulPose(Axis.XP.rotationDegrees(-90));
                if(t%2==0)p.scale(.65f,.65f,.65f);else if(visual==FleetVisual.MK62)p.scale(1.25f,1.25f,1.25f);else p.mulPose(Axis.ZP.rotationDegrees(180));
                long start=System.nanoTime();
                var rendered=render(baked,p,light);
                times[t]=System.nanoTime()-start;
                if(t<8)check(local,bytes(rendered),p.last());
                else rendered.release();
                p.popPose();
            }
            Arrays.sort(times);
            System.out.println(visual+" vertices "+local.limit()/36+" bytes "+local.limit()+" direct CPU-only median ns "+times[26]);
        }
        System.out.println("PASS vertices "+total+" max position delta "+maxPos+" max normal delta "+maxNormal);
    }
    static void check(ByteBuffer mesh,ByteBuffer dynamic,PoseStack.Pose transform){
        if(mesh.limit()!=dynamic.limit())throw new AssertionError();
        Vector3f temp=new Vector3f();
        for(int off=0;off<mesh.limit();off+=36){
            temp.set(mesh.getFloat(off),mesh.getFloat(off+4),mesh.getFloat(off+8)).mulPosition(transform.pose());
            for(int j=0;j<3;j++)maxPos=Math.max(maxPos,Math.abs(temp.get(j)-dynamic.getFloat(off+j*4)));
            for(int j=12;j<28;j+=4)if(mesh.getInt(off+j)!=dynamic.getInt(off+j))throw new AssertionError("color, UV or overlay");
            if(mesh.getInt(off+28)!=0 || dynamic.getInt(off+28)!=light)throw new AssertionError("lighting");
            temp.set(mesh.get(off+32),mesh.get(off+33),mesh.get(off+34)).mul(transform.normal());
            for(int j=0;j<3;j++)maxNormal=Math.max(maxNormal,Math.abs(temp.get(j)-dynamic.get(off+32+j)));
            total++;
        }
        if(!(maxPos<0.00001f && maxNormal<=3))throw new AssertionError(maxPos+" "+maxNormal);
    }
}
