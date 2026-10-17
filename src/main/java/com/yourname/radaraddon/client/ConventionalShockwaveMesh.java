package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.List;

/** Continuous wavefront geometry plus original, softly shaded rolling-dust art. */
public final class ConventionalShockwaveMesh {
    private static final double TAU=Math.PI*2;
    private ConventionalShockwaveMesh(){}
    public static void front(BufferBuilder out,Matrix4f mat,ConventionalShockwaveBurst b,Vec3 camera,
            double age,int steps,float range){
        double t=ConventionalShockwaveBurst.clamp(age/b.frontLife());
        double envelope=ConventionalShockwaveBurst.smooth(age/1.4)*Math.pow(1-t,1.65);
        boolean ground=b.medium()==ConventionalShockwaveBurst.GROUND,water=b.medium()==ConventionalShockwaveBurst.WATER;
        Vec3 center=new Vec3(b.origin().x,ground?b.surfaceY():b.origin().y,b.origin().z).subtract(camera);
        double radius=b.front(age),vertical=ground?.65:1;
        float alpha=(float)(envelope*(.045+.065*b.strength())*range);
        // View-dependent rim on an actual curved surface, not a camera-facing expanding disc.
        int rows=8;double start=ground?0:-Math.PI/2;
        for(int y=0;envelope>=.001&&y<rows;y++){
            double p0=start+(Math.PI/2-start)*y/rows,p1=start+(Math.PI/2-start)*(y+1)/rows;
            for(int i=0;i<steps;i++){
                double a=TAU*i/steps,c=TAU*(i+1)/steps;
                shellVertex(out,mat,center,radius,vertical,a,p0,alpha,water);
                shellVertex(out,mat,center,radius,vertical,c,p0,alpha,water);
                shellVertex(out,mat,center,radius,vertical,c,p1,alpha,water);
                shellVertex(out,mat,center,radius,vertical,a,p0,alpha,water);
                shellVertex(out,mat,center,radius,vertical,c,p1,alpha,water);
                shellVertex(out,mat,center,radius,vertical,a,p1,alpha,water);
            }
        }
        if(!Double.isFinite(b.surfaceY()))return;
        double delay=b.surfaceDelay();
        double ringAge=age-delay;if(ringAge<=0)return;
        double ringT=ConventionalShockwaveBurst.clamp(ringAge/b.frontLife());
        float ringAlpha=(float)(ConventionalShockwaveBurst.smooth(ringAge/2)*Math.pow(1-ringT,1.3)*range*(water?.24:.12));
        Vec3 base=new Vec3(b.origin().x,b.surfaceY(),b.origin().z).subtract(camera);
        double r=b.front(ringAge),width=.2+r*.045;
        for(int i=0;i<steps;i++)for(int lane=0;lane<4;lane++){
            double a=TAU*i/steps,c=TAU*(i+1)/steps,v0=(lane-2)/2.0,v1=(lane-1)/2.0;
            ringVertex(out,mat,base,a,r,width,v0,ringAlpha,water);
            ringVertex(out,mat,base,c,r,width,v0,ringAlpha,water);
            ringVertex(out,mat,base,c,r,width,v1,ringAlpha,water);
            ringVertex(out,mat,base,a,r,width,v0,ringAlpha,water);
            ringVertex(out,mat,base,c,r,width,v1,ringAlpha,water);
            ringVertex(out,mat,base,a,r,width,v1,ringAlpha,water);
        }
    }
    private static void shellVertex(BufferBuilder out,Matrix4f mat,Vec3 center,double r,double vertical,
            double a,double p,float alpha,boolean water){
        Vec3 normal=new Vec3(Math.cos(a)*Math.cos(p),Math.sin(p),Math.sin(a)*Math.cos(p));
        Vec3 pos=center.add(normal.x*r,normal.y*r*vertical,normal.z*r);
        double facing=Math.abs(normal.dot(pos.normalize()));
        float rim=(float)(.025+.975*Math.pow(1-facing,2.5));
        float variation=(float)(.76+.24*Math.sin(a*7+p*9));
        color(out,mat,pos,water?.64f:.88f,water?.80f:.9f,water?.86f:.9f,alpha*rim*variation);
    }
    private static void ringVertex(BufferBuilder out,Matrix4f mat,Vec3 center,double a,double r,double w,
            double lane,float alpha,boolean water){
        double irregular=1+.012*Math.sin(a*11)+.007*Math.sin(a*23);
        double radius=r*irregular+w*lane;
        color(out,mat,center.add(Math.cos(a)*radius,.025*Math.sin(a*9),Math.sin(a)*radius),
                water?.79f:.76f,water?.89f:.71f,water?.91f:.62f,(float)(alpha*(1-Math.abs(lane))));
    }
    public static void puffs(List<ConventionalShockwavePuff> out,ConventionalShockwaveBurst b,
            Vec3 camera,double age,int steps,float range){
        boolean water=b.medium()==ConventionalShockwaveBurst.WATER;
        vapor(out,b,camera,age,steps,range);
        if(b.medium()==ConventionalShockwaveBurst.AIR||!Double.isFinite(b.surfaceY()))return;
        double delay=b.surfaceDelay();
        age-=delay;if(age<0)return;
        double t=ConventionalShockwaveBurst.clamp(age/b.dustLife()),fade=ConventionalShockwaveBurst.smooth(age/3)*Math.pow(1-t,1.7);
        if(fade<.002)return;
        double radius=b.dust(age),strength=b.strength(),phase=(b.seed()&65535)*.0003;
        for(int layer=0;layer<2;layer++)for(int i=0;i<steps;i++){
            double angle=TAU*(i+.43*layer)/steps;
            double noise=.5+.5*Math.sin(i*12.989+layer*7.73+phase);
            double swirl=Math.sin(angle*5+phase+age*.04);
            double radial=radius*(1-.16*layer+.06*swirl);
            double size=(.34+radius*.13)*(1+noise*.44)*(1+layer*.15);
            double height=size*(water?1.05:.55+strength*.7)+t*(.5+strength*1.5);
            Vec3 at=new Vec3(b.origin().x+Math.cos(angle)*radial,
                    b.surfaceY()+height*.48+(layer==0?0:size*.32),b.origin().z+Math.sin(angle)*radial).subtract(camera);
            // The center fills in very briefly, then the outward moving skirt opens naturally.
            float alpha=(float)(fade*(layer==0?.28+.32*strength:.15+.16*strength)*(.35+noise*.65)*range);
            float red=water?.79f:.66f,green=water?.88f:.59f,blue=water?.91f:.47f;
            double daylight=b.light();
            out.add(new ConventionalShockwavePuff(at,size*1.45,height,swirl*.14,
                    (float)(red*daylight),(float)(green*daylight),(float)(blue*daylight),alpha));
        }
    }
    private static void vapor(List<ConventionalShockwavePuff> out,ConventionalShockwaveBurst b,
            Vec3 camera,double age,int steps,float range){
        double t=ConventionalShockwaveBurst.clamp(age/b.frontLife());
        double envelope=ConventionalShockwaveBurst.smooth(age/1.4)*Math.pow(1-t,1.4);
        if(envelope<.002)return;
        boolean ground=b.medium()==ConventionalShockwaveBurst.GROUND,water=b.medium()==ConventionalShockwaveBurst.WATER;
        double strength=b.strength(),radius=b.front(age),phase=(b.seed()&65535)*.0003;
        Vec3 center=new Vec3(b.origin().x,ground?b.surfaceY():b.origin().y,b.origin().z).subtract(camera);
        int n=steps/2;
        for(int row=0;row<3;row++)for(int i=0;i<n;i++){
            double p=ground?.18+row*.36:-.65+row*.65,angle=TAU*(i+.37*row)/n;
            Vec3 normal=new Vec3(Math.cos(angle)*Math.cos(p),Math.sin(p),Math.sin(angle)*Math.cos(p));
            Vec3 at=center.add(normal.x*radius,normal.y*radius*(ground?.65:1),normal.z*radius);
            double rim=Math.pow(1-Math.abs(normal.dot(at.normalize())),1.5);
            double noise=.5+.5*Math.sin(i*9.7+row*5.3+phase),size=radius*(.12+.07*noise);
            float alpha=(float)(envelope*(.025+.19*strength)*(.18+.82*rim)*range);
            out.add(new ConventionalShockwavePuff(at,size,size*.72,Math.sin(angle+phase)*.35,
                    water?.76f:.9f,water?.87f:.91f,water?.91f:.9f,alpha));
        }
    }
    public static void puff(BufferBuilder out,Matrix4f m,ConventionalShockwavePuff p,Vec3 right,Vec3 up){
        Vec3 r=right.scale(Math.cos(p.roll())).add(up.scale(Math.sin(p.roll()))).scale(p.width());
        Vec3 u=up.scale(Math.cos(p.roll())).subtract(right.scale(Math.sin(p.roll()))).scale(p.height());
        texture(out,m,p.at().subtract(r).subtract(u),0,1,p);
        texture(out,m,p.at().add(r).subtract(u),1,1,p);
        texture(out,m,p.at().add(r).add(u),1,0,p);
        texture(out,m,p.at().subtract(r).add(u),0,0,p);
    }
    private static void texture(BufferBuilder out,Matrix4f m,Vec3 v,float u,float w,ConventionalShockwavePuff p){
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).uv(u,w).color(p.red(),p.green(),p.blue(),p.alpha()).endVertex();
    }
    private static void color(BufferBuilder out,Matrix4f m,Vec3 v,float r,float g,float b,float a){
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).color(r,g,b,a).endVertex();
    }
}
