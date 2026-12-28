package com.yourname.radaraddon.farshell.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/** Single transient draw for all ground shadows, road dust and disabled engines. No world particles. */
final class ShellTrails {
    private static final BufferBuilder quads=new BufferBuilder(8192);
    private static VertexBuffer vbo;
    private static int count;
    private ShellTrails(){}
    static void begin(){count=0;}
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
