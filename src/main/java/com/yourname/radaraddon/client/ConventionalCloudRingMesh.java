package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** One continuous rolling cloud band, not a row of camera-facing smoke stamps. */
public final class ConventionalCloudRingMesh {
    private ConventionalCloudRingMesh(){}
    public static void draw(BufferBuilder out,Matrix4f mat,ConventionalShockwaveBurst b,Vec3 camera,
            double ticks,int detail,float range){
        if(b.power()<10||b.medium()==ConventionalShockwaveBurst.WATER)return;
        double time=ticks/20-.08,life=3.8+b.strength()*2.8;
        if(time<=0||time>=life)return;
        double fade=ConventionalShockwaveBurst.smooth(time/.16)*ConventionalShockwaveBurst.smooth((life-time)/2)
                *Math.pow(1-time/life,.65);
        double radius=(3+b.power()*.26)+(6+b.power()*.32)*(1-Math.exp(-time*.85));
        double width=(.8+b.power()*.065)*( .45+Math.sqrt(time));
        double y=b.medium()==ConventionalShockwaveBurst.GROUND?b.surfaceY():b.origin().y;
        Vec3 center=new Vec3(b.origin().x,y,b.origin().z).subtract(camera);
        int steps=detail*2;
        for(int i=0;i<steps;i++)for(int j=0;j<16;j++){
            double a=(double)i/steps,c=(double)(i+1)/steps,v0=j/16.0,v1=(j+1)/16.0;
            vertex(out,mat,b,center,a,v0,radius,width,time,fade,range);
            vertex(out,mat,b,center,c,v0,radius,width,time,fade,range);
            vertex(out,mat,b,center,c,v1,radius,width,time,fade,range);
            vertex(out,mat,b,center,a,v0,radius,width,time,fade,range);
            vertex(out,mat,b,center,c,v1,radius,width,time,fade,range);
            vertex(out,mat,b,center,a,v1,radius,width,time,fade,range);
        }
    }
    private static void vertex(BufferBuilder out,Matrix4f mat,ConventionalShockwaveBurst b,Vec3 center,
            double u,double v,double radius,double width,double time,double fade,float range){
        double a=u*Math.PI*2,p=v*Math.PI*2,phase=(b.seed()&1023)*.006;
        double rolling=.22*Math.sin(a*5+phase+time*.6)+.13*Math.sin(a*11-phase-time*.35);
        double thickness=width*(.85+rolling+.12*Math.sin(a*19));
        double r=radius*(1+.045*Math.sin(a*3+phase)+.022*Math.sin(a*7-phase))+Math.cos(p)*thickness;
        double h=thickness*(.9+Math.sin(p)*.76)+time*.3;
        float light=b.light(),shade=(float)(.78+.12*Math.sin(p));
        double px=center.x+Math.cos(a)*r,py=center.y+h,pz=center.z+Math.sin(a)*r;
        double nx=Math.cos(a)*Math.cos(p),ny=Math.sin(p)/.76,nz=Math.sin(a)*Math.cos(p);
        double facing=(nx*px+ny*py+nz*pz)/Math.max(1e-6,Math.sqrt((nx*nx+ny*ny+nz*nz)*(px*px+py*py+pz*pz)));
        double silhouette=ConventionalShockwaveBurst.smooth(Math.abs(facing)/.55);
        // Negative UV selects the continuous cloud material; positive UV remains individual dust.
        out.vertex(mat,(float)px,(float)py,(float)pz)
                .uv((float)(-1-u*12),(float)(v+time*.035))
                .color(.75f*light*shade,.72f*light*shade,.65f*light*shade,(float)(fade*.44*range*silhouette)).endVertex();
    }
}
