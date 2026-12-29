package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import static com.yourname.radaraddon.tank.client.TankPlume.*;

/** A single alpha-blended batch with its own atlas. All points are camera-relative. */
final class TankPlumeBatch {
    private DynamicTexture atlas;
    private VertexConsumer out;
    private Matrix4f matrix;
    private int tile, rgb, alpha;

    private static DynamicTexture create() {
        NativeImage img=new NativeImage(COLS*SIDE,ROWS*SIDE,false);
        for(int y=0;y<img.getHeight();y++) for(int x=0;x<img.getWidth();x++) {
            int tile=x/SIDE+y/SIDE*COLS;
            int c=argb(tile,(x%SIDE)/(SIDE-1.),(y%SIDE)/(SIDE-1.));
            img.setPixelRGBA(x,y,(c&0xff00ff00)|((c&255)<<16)|(c>>16&255));
        }
        DynamicTexture tex=new DynamicTexture(img);
        tex.setFilter(true,false);
        return tex;
    }

    void close() {
        if(atlas!=null) atlas.close();
        atlas=null;
    }

    void begin(ImmediateMeshGuard mesh,Matrix4f pose) {
        if(atlas==null) atlas=create();
        matrix=pose;
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,atlas.getId());
        out=mesh.beginWorldTexture(VertexFormat.Mode.QUADS);
    }

    private void material(int id,int color,double opacity) {
        tile=id;
        rgb=color;
        alpha=(int)(255*clamp(opacity));
    }
    private void vertex(Vec3 p,double u,double v) {
        float x=(float)((tile%COLS*SIDE+.5+u*(SIDE-1))/(COLS*SIDE));
        float y=(float)((tile/COLS*SIDE+.5+v*(SIDE-1))/(ROWS*SIDE));
        out.vertex(matrix,(float)p.x,(float)p.y,(float)p.z).uv(x,y).color(rgb>>16,rgb>>8&255,rgb&255,alpha).endVertex();
    }
    void panel(int id,Vec3 center,Vec3 horizontal,Vec3 vertical,int color,double opacity) {
        if(opacity<.004) return;
        material(id,color,opacity);
        Vec3 a=center.subtract(horizontal), b=center.add(horizontal);
        vertex(a.subtract(vertical),0,0);
        vertex(b.subtract(vertical),1,0);
        vertex(b.add(vertical),1,1);
        vertex(a.add(vertical),0,1);
    }
    // Limit the lower half at the surface without moving the throat off the bore axis.
    void bell(Vec3 center,Vec3 horizontal,Vec3 vertical,double upper,double lower,double opacity) {
        if(opacity<.004) return;
        material(BELL,0xffffff,opacity);
        Vec3 a=center.subtract(horizontal),b=center.add(horizontal);
        Vec3 top=vertical.scale(vertical.y>0?upper:lower),bottom=vertical.scale(vertical.y>0?lower:upper);
        vertex(a.subtract(bottom),0,0);vertex(b.subtract(bottom),1,0);vertex(b,1,.5);vertex(a,0,.5);
        vertex(a,0,.5);vertex(b,1,.5);vertex(b.add(top),1,1);vertex(a.add(top),0,1);
    }
    static Vec3 across(Vec3 axis) {
        return new Vec3(axis.z,0,-axis.x).lengthSqr()<1e-9 ? new Vec3(1,0,0) : new Vec3(axis.z,0,-axis.x).normalize();
    }
    // Derive tangent from the actual ray, including detached sights and camera angle overrides.
    void puff(int id,Vec3 pos,double radius,double roll,int color,double opacity) {
        if(opacity<.004 || radius<=0) return;
        Vec3 n=pos.normalize(), right=across(n),up=n.cross(right);
        Vec3 u=right.scale(radius*Math.cos(roll)).add(up.scale(radius*Math.sin(roll)));
        panel(id,pos,u,n.cross(u),color,opacity);
    }
    void taper(int id,Vec3 start,Vec3 end,double tail,double head,int color,double opacity) {
        if(opacity<.004) return;
        Vec3 normal=start.cross(end).normalize();
        if(normal.lengthSqr()<.5) return;
        material(id,color,opacity);
        int steps=id==JET?10:4;
        Vec3 p=start,w=normal.scale(tail*.5);
        for(int i=1;i<=steps;i++) {
            double f=i/(double)steps;
            Vec3 q=start.lerp(end,f);
            double jitter=id==JET ? 1+.1*Math.sin(i*5) : 1;
            Vec3 z=normal.scale((tail*(1-f)+head*f)*.5*jitter);
            vertex(p.subtract(w),(i-1.)/steps,0);
            vertex(q.subtract(z),f,0);
            vertex(q.add(z),f,1);
            vertex(p.add(w),(i-1.)/steps,1);
            p=q; w=z;
        }
    }

    void petal(Vec3 center,Vec3 axis,Vec3 radial,double time,int seed,double opacity) {
        // Built from three orthogonal half-axes. Each face has its own metal highlight.
        Vec3 tangential=axis.cross(radial);
        Quaterniond q=new Quaterniond().rotateXYZ(time*spin(seed),time*spin(seed+1),time*spin(seed+2));
        Vec3 x=turned(q,axis,PETAL_LENGTH), y=turned(q,radial,PETAL_WIDTH), z=turned(q,tangential,PETAL_DEPTH);
        metal(center,x,y,z,opacity);
        metal(center,y,z,x,opacity);
        metal(center,z,x,y,opacity);
    }
    private static Vec3 turned(Quaterniond q,Vec3 v,double size) {
        Vector3d r=q.transform(new Vector3d(v.x,v.y,v.z));
        return new Vec3(r.x,r.y,r.z).scale(size*.5);
    }
    private void metal(Vec3 center,Vec3 x,Vec3 y,Vec3 z,double opacity) {
        Vec3 face=z.dot(center)>0?z.scale(-1):z;
        int color=tint(0x808a95,0xe8edf1,.5+face.normalize().y*.5);
        panel(METAL,center.add(face),x,y,color,opacity);
    }
}
