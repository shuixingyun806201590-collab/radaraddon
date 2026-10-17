package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.List;

/** Refracting pressure shell, pixel dust rollers and purely cosmetic ballistic fragments. */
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
        double radius=b.front(age),vertical=ground?.72:1;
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
        double rim=facing>0?0:Math.pow(1-Math.abs(facing),2.4);
        float alpha=(float)(envelope*rim*.92*range);
        out.vertex(mat,(float)px,(float)py,(float)pz)
                .uv((float)((nx*right.x+ny*right.y+nz*right.z)*invNormal*pixels*envelope),
                    (float)((nx*up.x+ny*up.y+nz*up.z)*invNormal*pixels*envelope))
                .color(.85f,.9f,.93f,alpha).endVertex();
    }
    public static void front(BufferBuilder out,Matrix4f mat,ConventionalShockwaveBurst b,Vec3 camera,
            double age,int steps,float range){
        if(!Double.isFinite(b.surfaceY()))return;
        age-=b.surfaceDelay();if(age<=0)return;
        boolean water=b.medium()==ConventionalShockwaveBurst.WATER;
        double t=ConventionalShockwaveBurst.clamp(age/b.frontLife());
        float alpha=(float)(ConventionalShockwaveBurst.smooth(age/1.2)*Math.pow(1-t,.9)*range*(water?.82:.68));
        Vec3 base=new Vec3(b.origin().x,b.surfaceY(),b.origin().z).subtract(camera);
        double r=b.front(age),width=.4+r*.04;
        for(int i=0;i<steps;i++)for(int lane=0;lane<4;lane++){
            double a=TAU*i/steps,c=TAU*(i+1)/steps,v0=(lane-2)/2.0,v1=(lane-1)/2.0;
            ring(out,mat,base,a,r,width,v0,alpha,water);ring(out,mat,base,c,r,width,v0,alpha,water);
            ring(out,mat,base,c,r,width,v1,alpha,water);ring(out,mat,base,a,r,width,v0,alpha,water);
            ring(out,mat,base,c,r,width,v1,alpha,water);ring(out,mat,base,a,r,width,v1,alpha,water);
        }
    }
    private static void ring(BufferBuilder out,Matrix4f mat,Vec3 center,double a,double r,double w,
            double lane,float alpha,boolean water){
        double radius=r*(1+.012*Math.sin(a*11)+.007*Math.sin(a*23))+w*lane;
        out.vertex(mat,(float)(center.x+Math.cos(a)*radius),(float)(center.y+.035),(float)(center.z+Math.sin(a)*radius))
                .color(water?.75f:.83f,water?.88f:.79f,water?.94f:.67f,(float)(alpha*(1-Math.abs(lane)))).endVertex();
    }
    public static void puffs(List<ConventionalShockwavePuff> out,ConventionalShockwaveBurst b,
            Vec3 camera,double age,int steps,float range){
        vapor(out,b,camera,age,steps,range);
        if(b.medium()==ConventionalShockwaveBurst.AIR||!Double.isFinite(b.surfaceY()))return;
        boolean water=b.medium()==ConventionalShockwaveBurst.WATER;
        age-=b.surfaceDelay();if(age<0)return;
        double t=ConventionalShockwaveBurst.clamp(age/b.dustLife());
        double fade=ConventionalShockwaveBurst.smooth(age/1.8)*Math.pow(1-t,1.25);
        if(fade<.003)return;
        double radius=b.dust(age),strength=b.strength(),phase=(b.seed()&65535)*.0003;
        int count=steps==24?12:18+(int)(strength*10);
        for(int layer=0;layer<2;layer++)for(int i=0;i<count;i++){
            double angle=TAU*(i+.43*layer)/count,noise=noise(i+layer*79,b.seed());
            double swirl=Math.sin(angle*5+phase+age*.035);
            double radial=radius*(1-.23*layer+.09*swirl);
            double size=(.65+radius*.16)*(1+noise*.42)*(1+layer*.12);
            double height=size*(water?1.25:.7+strength*.85)+t*(.4+strength*2.2);
            Vec3 at=new Vec3(b.origin().x+Math.cos(angle)*radial,
                    b.surfaceY()+height*.62+(layer==0?0:size*.28),b.origin().z+Math.sin(angle)*radial).subtract(camera);
            float alpha=(float)(fade*(layer==0?.64:.42)*(.7+noise*.3)*range);
            float shade=(float)(b.light()*(.8+.2*noise));
            out.add(new ConventionalShockwavePuff(at,size*1.55,height,swirl*.08,
                    (water?.86f:.94f)*shade,(water?.95f:.86f)*shade,(water?1f:.7f)*shade,alpha));
        }
    }
    private static void vapor(List<ConventionalShockwavePuff> out,ConventionalShockwaveBurst b,
            Vec3 camera,double age,int steps,float range){
        double t=ConventionalShockwaveBurst.clamp(age/b.frontLife());
        double envelope=ConventionalShockwaveBurst.smooth(age/.7)*Math.pow(1-t,.9);
        if(envelope<.003)return;
        boolean ground=b.medium()==ConventionalShockwaveBurst.GROUND,water=b.medium()==ConventionalShockwaveBurst.WATER;
        double strength=b.strength(),radius=b.front(age);
        Vec3 center=new Vec3(b.origin().x,ground?b.surfaceY():b.origin().y,b.origin().z).subtract(camera);
        int n=steps/2;
        for(int row=0;row<4;row++)for(int i=0;i<n;i++){
            double p=ground?.06+row*.3:-.9+row*.6,angle=TAU*(i+.37*row)/n;
            Vec3 normal=new Vec3(Math.cos(angle)*Math.cos(p),Math.sin(p),Math.sin(angle)*Math.cos(p));
            Vec3 at=center.add(normal.x*radius,normal.y*radius*(ground?.72:1),normal.z*radius);
            double rim=Math.pow(1-Math.abs(normal.dot(at.normalize())),1.8);
            double noise=noise(i+row*59,b.seed()),size=radius*(.065+.04*noise)+.25;
            float alpha=(float)(envelope*(.4+.4*strength)*(.2+.8*rim)*range);
            out.add(new ConventionalShockwavePuff(at,size,size*.65,0,
                    water?.8f:.94f,water?.93f:.94f,water?1f:.89f,alpha));
        }
    }
    public static void fragments(BufferBuilder out,Matrix4f mat,ConventionalShockwaveBurst b,Vec3 camera,
            Vec3 right,Vec3 up,double age,boolean minimal,float range){
        if(age<0)return;
        double seconds=age/20,life=1.5+b.strength()*2.4;
        if(seconds>life)return;
        int count=24+(int)(b.strength()*112);if(minimal)count/=2;
        boolean surface=b.medium()!=ConventionalShockwaveBurst.AIR&&Double.isFinite(b.surfaceY());
        double y0=surface?Math.max(b.origin().y,b.surfaceY()+.35):b.origin().y;
        for(int i=0;i<count;i++){
            double n=noise(i,b.seed()),n2=noise(i+173,b.seed()),n3=noise(i+431,b.seed());
            double angle=TAU*(i*.61803398875+n*.2),speed=(14+b.power()*1.15)*(.75+n*.85);
            double vy=speed*(surface?.25+n2*.65:n2*1.8-.9),vx=Math.cos(angle)*speed,vz=Math.sin(angle)*speed;
            double t=seconds,groundAge=0,y=y0+vy*t-6*t*t;
            if(surface&&y<b.surfaceY()+.08){
                double hit=(vy+Math.sqrt(vy*vy+24*(y0-b.surfaceY()-.08)))/12;
                groundAge=t-hit;
                if(b.medium()==ConventionalShockwaveBurst.WATER||groundAge>.4)continue;
                y=b.surfaceY()+.08+Math.abs(vy-12*hit)*.18*groundAge-6*groundAge*groundAge;
                y=Math.max(y,b.surfaceY()+.08);
            }
            double travel=(1-Math.exp(-1.15*t))/1.15;
            Vec3 at=new Vec3(b.origin().x+vx*travel,y,b.origin().z+vz*travel).subtract(camera);
            float fade=(float)(Math.min(1,(life-t)*2)*(groundAge>0?1-groundAge/.4:1)*range);
            double hot=Math.max(0,1-t/(.36+n*.6)),size=(.09+.22*n3)*(1+b.strength()*1.8);
            if(hot>0){
                Vec3 velocity=new Vec3(vx*Math.exp(-1.15*t),vy-12*t,vz*Math.exp(-1.15*t));
                Vec3 tail=at.subtract(velocity.scale(.035+.045*hot));
                stripe(out,mat,at,tail,right.scale(size*.4),1f,.64f,.24f,(float)(fade*hot));
                stripe(out,mat,at,tail,up.scale(size*.4),1f,.73f,.38f,(float)(fade*hot));
            }
            float light=b.light(),r=(float)(.23*light+hot*.77),g=(float)(.21*light+hot*.5),bl=(float)(.18*light+hot*.16);
            cube(out,mat,at,size*(.8+n),size*.55,size,angle+t*(4+n*8),t*(3+n2*7),r,g,bl,fade);
        }
    }
    private static void stripe(BufferBuilder out,Matrix4f m,Vec3 a,Vec3 b,Vec3 side,float r,float g,float bl,float alpha){
        color(out,m,a.add(side),r,g,bl,alpha);color(out,m,b.add(side),r,g,bl,0);color(out,m,b.subtract(side),r,g,bl,0);
        color(out,m,a.add(side),r,g,bl,alpha);color(out,m,b.subtract(side),r,g,bl,0);color(out,m,a.subtract(side),r,g,bl,alpha);
    }
    private static void cube(BufferBuilder out,Matrix4f m,Vec3 center,double x,double y,double z,double yaw,double pitch,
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
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).uv(u,w).color(p.red(),p.green(),p.blue(),p.alpha()).endVertex();
    }
    private static void color(BufferBuilder out,Matrix4f m,Vec3 v,float r,float g,float b,float a){
        out.vertex(m,(float)v.x,(float)v.y,(float)v.z).color(r,g,b,a).endVertex();
    }
}
