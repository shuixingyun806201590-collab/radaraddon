package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Transparent pressure front and orange fragment streaks. */
public final class ConventionalShockwaveMesh {
    private static final double TAU=Math.PI*2;
    private ConventionalShockwaveMesh(){}
    public static void refract(BufferBuilder out,Matrix4f mat,ConventionalShockwaveBurst b,Vec3 camera,
            Vec3 right,Vec3 up,double age,int steps,float range){
        double t=ConventionalShockwaveBurst.clamp(age/b.frontLife());
        double envelope=ConventionalShockwaveBurst.smooth(age/.8)*Math.pow(1-t,.8);
        if(envelope<.003)return;
        boolean ground=b.medium()==ConventionalShockwaveBurst.GROUND;
        Vec3 center=new Vec3(b.origin().x,ground?b.surfaceY():b.origin().y,b.origin().z).subtract(camera);
        double radius=b.front(age),vertical=ground?.88:1;
        double pixels=(14+90*b.strength())*Math.min(1.5,Math.max(.15,70/Math.max(1,center.length())));
        int rows=12;double start=ground?0:-Math.PI/2;
        for(int y=0;y<rows;y++)for(int i=0;i<steps;i++){
            double p0=start+(Math.PI/2-start)*y/rows,p1=start+(Math.PI/2-start)*(y+1)/rows;
            double a=TAU*i/steps,c=TAU*(i+1)/steps;
            refractVertex(out,mat,center,radius,vertical,a,p0,envelope,range,pixels,right,up);
            refractVertex(out,mat,center,radius,vertical,c,p0,envelope,range,pixels,right,up);
            refractVertex(out,mat,center,radius,vertical,c,p1,envelope,range,pixels,right,up);
            refractVertex(out,mat,center,radius,vertical,a,p0,envelope,range,pixels,right,up);
            refractVertex(out,mat,center,radius,vertical,c,p1,envelope,range,pixels,right,up);
            refractVertex(out,mat,center,radius,vertical,a,p1,envelope,range,pixels,right,up);
        }
    }
    private static void refractVertex(BufferBuilder out,Matrix4f mat,Vec3 center,double r,double vertical,
            double a,double p,double envelope,float range,double pixels,Vec3 right,Vec3 up){
        // Scalar math in this hot loop avoids four temporary vectors for every shell vertex.
        double nx=Math.cos(a)*Math.cos(p),ny=Math.sin(p)/vertical,nz=Math.sin(a)*Math.cos(p);
        double invNormal=1/Math.sqrt(nx*nx+ny*ny+nz*nz);
        double px=center.x+nx*r,py=center.y+Math.sin(p)*r*vertical,pz=center.z+nz*r;
        double facing=(nx*px+ny*py+nz*pz)*invNormal/Math.max(1e-6,Math.sqrt(px*px+py*py+pz*pz));
        // Only the camera-facing surface: rear triangles must not undo previous distortion.
        double rim=facing>0?0:Math.pow(1-Math.abs(facing),3.4);
        double irregular=.7+.18*Math.sin(a*7+p*11)+.12*Math.sin(a*17-p*9);
        pixels*=irregular;
        float alpha=(float)(envelope*rim*.92*range);
        out.vertex(mat,(float)px,(float)py,(float)pz)
                .uv((float)((nx*right.x+ny*right.y+nz*right.z)*invNormal*pixels*envelope),
                    (float)((nx*up.x+ny*up.y+nz*up.z)*invNormal*pixels*envelope))
                .color(.85f,.9f,.93f,alpha).endVertex();
    }
    public static void stripe(BufferBuilder out,Matrix4f m,Vec3 a,Vec3 b,Vec3 side,float r,float g,float bl,float alpha){
        color(out,m,a.add(side),r,g,bl,alpha);color(out,m,b.add(side),r,g,bl,0);color(out,m,b.subtract(side),r,g,bl,0);
        color(out,m,a.add(side),r,g,bl,alpha);color(out,m,b.subtract(side),r,g,bl,0);color(out,m,a.subtract(side),r,g,bl,alpha);
    }
    private static void color(BufferBuilder out,Matrix4f m,Vec3 v,float r,float g,float b,float a){
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).color(r,g,b,a).endVertex();
    }
}
