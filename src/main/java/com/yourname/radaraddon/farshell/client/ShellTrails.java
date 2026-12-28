package com.yourname.radaraddon.farshell.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import com.yourname.radaraddon.farshell.GroundImage;

/** Single transient draw for all ground shadows, road dust and disabled engines. No world particles. */
final class ShellTrails {
    private static final BufferBuilder quads=new BufferBuilder(8192);
    private static VertexBuffer vbo;
    private static int count;
    private static final Matrix4f hub=new Matrix4f();
    private static int rotorCount;
    private ShellTrails(){}
    static void begin(){count=0;rotorCount=0;}
    /** Blade pivots relative to the geometric centre of default:ch53-lift. The alternate
     * X-axis schematic is the same airframe quarter-turned. The rotor cells themselves
     * belong to the normal shell and may have been removed by a hit. */
    static void rotor(ShellInstance s,float x,float y,float z,double now,double dist,boolean nativeBody){
        if((s.visual!=GroundImage.CH53_X&&s.visual!=GroundImage.CH53_Z)||rotorCount>=64)return;
        if(nativeBody&&dist<108*108)return;
        var shape=s.model.shape;
        if(shape==null)return;
        boolean alongX=s.visual==GroundImage.CH53_X;
        int main=java.util.Arrays.binarySearch(shape.xyz,com.yourname.radaraddon.farshell.ShellMesh.key(alongX?20:4,5,alongX?4:20));
        int tail=java.util.Arrays.binarySearch(shape.xyz,com.yourname.radaraddon.farshell.ShellMesh.key(alongX?1:5,6,alongX?3:1));
        boolean a=main>=0&&!s.lost.get(main),b=tail>=0&&!s.lost.get(tail);
        if(!a&&!b)return;
        rotorCount++;
        if(count++==0)quads.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        float spin=(s.latest.flags()>>>4)/15f;
        float strength=nativeBody?(float)Math.min(1,(Math.sqrt(dist)-108)/20):1;
        float angle=(float)s.angle(now);
        if(a){
            hub.translation(x,y,z).rotate(s.orientation(now));
            if(alongX)hub.rotateY((float)Math.PI*.5f);
            hub.translate(0,3.375f,4.5f).rotateY(angle);
            disc(13.81f,6,.48f,strength,spin);
        }
        if(b){
            hub.translation(x,y,z).rotate(s.orientation(now));
            if(alongX)hub.rotateY((float)Math.PI*.5f);
            hub.translate(1.75f,2.5f,-14.5f).rotateZ((float)Math.PI*.5f).rotateY(-angle*1.6f);
            disc(3,2,.34f,strength,spin);
        }
    }
    private static void disc(float r,int blades,float half,float strength,float spin){
        int alpha=Math.round(50*spin*strength);
        if(alpha>0){
            float step=(float)(Math.PI/12);
            for(int i=0;i<24;i++){
                float dx=(float)Math.cos(i*step),dz=(float)Math.sin(i*step);
                float u=(float)Math.cos((i+1)*step),v=(float)Math.sin((i+1)*step);
                blade(0,0,0,0x465055,alpha);blade(dx*r,0,dz*r,0x303a3e,alpha);
                blade(u*r,0,v*r,0x303a3e,alpha);blade(0,0,0,0x465055,alpha);
            }
        }
        alpha=Math.round((250-42*spin)*strength);
        for(int i=0;i<blades;i++){
            hub.rotateY((float)(2*Math.PI/blades));
            strip(0,r*.91f,half,0x212828,alpha);
            strip(r*.91f,r,half,0xd5b971,alpha);
        }
    }
    private static void strip(float a,float b,float w,int color,int alpha){
        // Crossed strips keep an edge-on rotor visible from ground level.
        blade(a,0,-w,color,alpha);blade(a,0,w,color,alpha);
        blade(b,0,w,color,alpha);blade(b,0,-w,color,alpha);
        blade(a,-w*.42f,0,color,alpha);blade(a,w*.42f,0,color,alpha);
        blade(b,w*.42f,0,color,alpha);blade(b,-w*.42f,0,color,alpha);
    }
    private static void blade(float x,float y,float z,int c,int a){
        quads.vertex(hub,x,y,z).color(c>>16,c>>8&255,c&255,a).endVertex();
    }
    static void add(ShellInstance s,ShellGpu model,float x,float y,float z,double now){
        if(count>=512)return;
        if(count++==0)quads.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        var v=s.latest.velocity();
        float floor=y-model.sy*.5f+.075f;
        if(!"SHIP".equals(s.kind)&&!"ship".equals(s.kind)){
            float r=.46f*Math.min(model.sx,model.sz);
            flat(x,floor,z,r,0x171717,72);
            if(v.horizontalDistanceSqr()>.001){
                float t=(float)((now+s.token)%13);
                flat(x-(float)v.x*t*2,floor+.12f,z-(float)v.z*t*2,r*.65f+t*.07f,0xa69477,(int)(58-4*t));
            }
        }
        if((s.latest.flags()&10)!=0)smoke(x,y+.15f*model.sy,z,now+s.token);
    }
    static void smoke(float x,float y,float z,double t){
        if(count>=512)return;
        if(count++==0)quads.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<6;i++){
            float age=(float)((t+i*10)%60),r=.55f+age*.026f;
            float X=x+age*.032f+(float)Math.sin(t*.08+i)*.32f,Y=y+age*.115f;
            int a=(int)(166*(1-age/60)),c=0x252525;
            float dx=(i&1)==0?r:0,dz=(i&1)==0?0:r;
            pt(X-dx,Y-r,z-dz,c,a);pt(X+dx,Y-r,z+dz,c,a);
            pt(X+dx*.7f,Y+r,z+dz*.7f,c,0);pt(X-dx*.7f,Y+r,z-dz*.7f,c,0);
        }
    }
    private static void flat(float x,float y,float z,float r,int c,int a){
        pt(x-r,y,z-r,c,a);pt(x-r,y,z+r,c,a);pt(x+r,y,z+r,c,a);pt(x+r,y,z-r,c,a);
    }
    private static void pt(float x,float y,float z,int c,int a){
        quads.vertex(x,y,z).color(c>>16,c>>8&255,c&255,a).endVertex();
    }
    static void finish(ShaderInstance shader,Matrix4f view,Matrix4f projection){
        if(count==0)return;
        if(vbo==null)vbo=new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        vbo.bind();vbo.upload(quads.end());vbo.drawWithShader(view,projection,shader);
    }
    static void close(){if(vbo!=null){vbo.close();vbo=null;}}
}
