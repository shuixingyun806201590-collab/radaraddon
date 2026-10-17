package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.List;

/** Transparent pressure front, displaced water and asynchronous pixel dust plumes. */
public final class ConventionalShockwaveMesh {
    private static final double TAU=Math.PI*2;
    private static final int[][] FACES={{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}};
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
    /** Water displacement only. Land uses refraction and independently moving dust, never a painted ring. */
    public static void front(BufferBuilder out,Matrix4f mat,ConventionalShockwaveBurst b,Vec3 camera,
            double age,int steps,float range){
        if(b.medium()!=ConventionalShockwaveBurst.WATER||!Double.isFinite(b.surfaceY()))return;
        double seconds=(age-b.surfaceDelay())/20;if(seconds<=0)return;
        double transmission=Math.exp(-Math.max(0,b.surfaceY()-b.origin().y)/18);
        Vec3 base=new Vec3(b.origin().x,b.surfaceY(),b.origin().z).subtract(camera);
        for(int wave=0;wave<2;wave++){
            double t=seconds-wave*.38;if(t<=0)continue;
            double fade=ConventionalShockwaveBurst.smooth(t/.15)*ConventionalShockwaveBurst.smooth((5.5-t)/2);
            double radius=(2+Math.sqrt(t)*(8+b.power()*.45))*transmission,width=1.2+radius*.055;
            for(int i=0;i<steps;i++)for(int lane=0;lane<6;lane++){
                double a=TAU*i/steps,c=TAU*(i+1)/steps,l0=(lane-3)/3.0,l1=(lane-2)/3.0;
                waterVertex(out,mat,base,a,l0,radius,width,t,fade,transmission,b,range);
                waterVertex(out,mat,base,c,l0,radius,width,t,fade,transmission,b,range);
                waterVertex(out,mat,base,c,l1,radius,width,t,fade,transmission,b,range);
                waterVertex(out,mat,base,a,l0,radius,width,t,fade,transmission,b,range);
                waterVertex(out,mat,base,c,l1,radius,width,t,fade,transmission,b,range);
                waterVertex(out,mat,base,a,l1,radius,width,t,fade,transmission,b,range);
            }
        }
        // Uneven lobes of rising water; droplets continue the ballistic motion independently.
        int jets=steps==24?9:17;
        for(int i=0;i<jets;i++){
            double n=noise(i,b.seed()),n2=noise(i+91,b.seed()),a=n*TAU;
            double t=seconds-n2*.12;if(t<=0)continue;
            double life=1.3+n*.6,fade=ConventionalShockwaveBurst.smooth(t/.1)*ConventionalShockwaveBurst.smooth((life-t)/.7);
            if(fade<=0)continue;
            double speed=(3+b.power()*.14)*(.5+n)*transmission;
            double vertical=(12+b.power()*.52)*(.6+n2)*transmission;
            Vec3 side=new Vec3(-Math.sin(a),0,Math.cos(a));
            // Tapered curved sheet follows a ballistic centreline; no broad rectangular tip.
            for(int segment=0;segment<8;segment++){
                double u0=segment/8.0,u1=(segment+1)/8.0;
                double t0=t*(.18+.82*u0),t1=t*(.18+.82*u1);
                Vec3 p0=base.add(Math.cos(a)*speed*t0,Math.max(.03,vertical*t0-9*t0*t0),Math.sin(a)*speed*t0);
                Vec3 p1=base.add(Math.cos(a)*speed*t1,Math.max(.03,vertical*t1-9*t1*t1),Math.sin(a)*speed*t1);
                double width=(.25+b.power()*.035)*(1-t/life);
                Vec3 s0=side.scale(width*(1-u0*.9)),s1=side.scale(width*(1-u1*.9));
                float a0=(float)(fade*Math.sin(Math.PI*u0)*.7*range),a1=(float)(fade*Math.sin(Math.PI*u1)*.7*range);
                color(out,mat,p0.add(s0),.56f,.79f,.89f,a0);color(out,mat,p1.add(s1),.81f,.93f,1,a1);color(out,mat,p1.subtract(s1),.65f,.85f,.94f,a1);
                color(out,mat,p0.add(s0),.56f,.79f,.89f,a0);color(out,mat,p1.subtract(s1),.65f,.85f,.94f,a1);color(out,mat,p0.subtract(s0),.42f,.7f,.84f,a0);
            }
        }
    }
    private static void waterVertex(BufferBuilder out,Matrix4f mat,Vec3 base,double a,double lane,double radius,
            double width,double time,double fade,double transmission,ConventionalShockwaveBurst b,float range){
        double phase=(b.seed()&255)*.024;
        double rough=.45*Math.sin(a*7+phase)+.28*Math.sin(a*13-phase)+.18*Math.sin(a*23);
        double r=radius*(1+.045*rough)+lane*width;
        double crest=Math.pow(Math.max(0,1-Math.abs(lane)),2);
        double height=crest*(.3+b.power()*.045)*Math.exp(-time*.7)*transmission*(.7+.3*rough);
        double foam=ConventionalShockwaveBurst.clamp((rough+.15)*2)*crest;
        float alpha=(float)(fade*range*ConventionalShockwaveBurst.smooth(1-Math.abs(lane))*(.08+foam*.58));
        out.vertex(mat,(float)(base.x+Math.cos(a)*r),(float)(base.y+.02+height),(float)(base.z+Math.sin(a)*r))
                .color((float)(.22+foam*.64),(float)(.52+foam*.39),(float)(.68+foam*.28),alpha).endVertex();
    }
    /** Random plume families with independently delayed lobes; no angular rows or latitude smoke. */
    public static void puffs(List<ConventionalShockwavePuff> out,ConventionalShockwaveBurst b,
            Vec3 camera,double age,int steps,float range){
        if(b.medium()==ConventionalShockwaveBurst.WATER)return;
        double seconds=age/20,strength=b.strength();
        int count=steps==24?10:18+(int)(strength*12);
        boolean ground=b.medium()==ConventionalShockwaveBurst.GROUND;
        for(int i=0;i<count;i++){
            double n=noise(i,b.seed()),n2=noise(i+197,b.seed()),n3=noise(i+317,b.seed());
            double delay=.03+n3*.35,t=seconds-delay,life=4+n2*3+strength*3;
            if(t<=0||t>=life)continue;
            double fade=ConventionalShockwaveBurst.smooth(t/(.18+n2*.2))
                    *ConventionalShockwaveBurst.smooth((life-t)/(2+n*2))*Math.pow(1-t/life,.65);
            double angle=n*TAU,velocity=(3+b.power()*.27)*(.25+n2*.9);
            double distance=velocity*(1-Math.exp(-t*.85))/.85;
            double size=(1.05+b.power()*.13)*(.7+n3)*(.35+Math.sqrt(Math.min(t,4))*1.05);
            double y=ground?b.surfaceY():b.origin().y;
            double rise=ground?size*.6+t*(.35+n3*1.1):t*(.8+n3);
            boolean column=i%5==0;
            if(column){distance*=.28;rise+=t*(.6+strength*2.4);}
            double shade=b.light()*(.7+n3*.2);
            Vec3 at=new Vec3(b.origin().x+Math.cos(angle)*distance+t*.45,y+rise,
                    b.origin().z+Math.sin(angle)*distance).subtract(camera);
            out.add(new ConventionalShockwavePuff(at,size*1.35,size*(column?1.6:ground?.8:1),n2*.6-.3,
                    (float)(.7*shade),(float)(.65*shade),(float)(.55*shade),(float)(fade*.62*range),i%16));
        }
    }
    public static void stripe(BufferBuilder out,Matrix4f m,Vec3 a,Vec3 b,Vec3 side,float r,float g,float bl,float alpha){
        color(out,m,a.add(side),r,g,bl,alpha);color(out,m,b.add(side),r,g,bl,0);color(out,m,b.subtract(side),r,g,bl,0);
        color(out,m,a.add(side),r,g,bl,alpha);color(out,m,b.subtract(side),r,g,bl,0);color(out,m,a.subtract(side),r,g,bl,alpha);
    }
    public static void cube(BufferBuilder out,Matrix4f m,Vec3 center,double x,double y,double z,double yaw,double pitch,
            float r,float g,float b,float alpha){
        Vec3[] corners=new Vec3[8];
        for(int i=0;i<8;i++){
            double dx=(i%2==0?-x:x),dy=((i&2)==0?-y:y),dz=((i&4)==0?-z:z);
            double py=dy*Math.cos(pitch)-dz*Math.sin(pitch),pz=dy*Math.sin(pitch)+dz*Math.cos(pitch);
            corners[i]=center.add(dx*Math.cos(yaw)+pz*Math.sin(yaw),py,-dx*Math.sin(yaw)+pz*Math.cos(yaw));
        }
        for(int f=0;f<6;f++){
            int[] q=FACES[f];float shade=.62f+f*.065f;
            color(out,m,corners[q[0]],r*shade,g*shade,b*shade,alpha);color(out,m,corners[q[1]],r*shade,g*shade,b*shade,alpha);
            color(out,m,corners[q[2]],r*shade,g*shade,b*shade,alpha);color(out,m,corners[q[0]],r*shade,g*shade,b*shade,alpha);
            color(out,m,corners[q[2]],r*shade,g*shade,b*shade,alpha);color(out,m,corners[q[3]],r*shade,g*shade,b*shade,alpha);
        }
    }
    private static double noise(int i,long seed){
        double n=Math.sin(i*127.1+(seed&65535)*.013)*43758.5453;return n-Math.floor(n);
    }
    public static void puff(BufferBuilder out,Matrix4f m,ConventionalShockwavePuff p,Vec3 right,Vec3 up){
        Vec3 r=right.scale(Math.cos(p.roll())).add(up.scale(Math.sin(p.roll()))).scale(p.width());
        Vec3 u=up.scale(Math.cos(p.roll())).subtract(right.scale(Math.sin(p.roll()))).scale(p.height());
        texture(out,m,p.at().subtract(r).subtract(u),0,1,p);texture(out,m,p.at().add(r).subtract(u),1,1,p);
        texture(out,m,p.at().add(r).add(u),1,0,p);texture(out,m,p.at().subtract(r).add(u),0,0,p);
    }
    private static void texture(BufferBuilder out,Matrix4f m,Vec3 v,float u,float w,ConventionalShockwavePuff p){
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).uv(u+p.variant()*2,w).color(p.red(),p.green(),p.blue(),p.alpha()).endVertex();
    }
    private static void color(BufferBuilder out,Matrix4f m,Vec3 v,float r,float g,float b,float a){
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).color(r,g,b,a).endVertex();
    }
}
