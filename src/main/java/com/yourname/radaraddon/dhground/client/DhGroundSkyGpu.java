package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/** Render-thread sky strips. Only the per-row colours, elevations and pose change each frame. */
final class DhGroundSkyGpu {
    static final boolean ENABLED=!"false".equalsIgnoreCase(System.getProperty("radar.farmesh.opt.skyGpu"));
    private static final int AROUND=48, ROWS=25;
    private static final float[] AZ=new float[49*4], GEOM=new float[ROWS*4], COLOUR=new float[ROWS*4], AZ_COLOUR=new float[49*4], POSE=new float[16];
    private static final float[] GRADE=new float[4];
    private static final Matrix4f SKY_PROJ=new Matrix4f();
    private static VertexBuffer tintVbo,hazeVbo;
    private static ShaderInstance lastShader;
    private static int uAz,uGeom,uColour,uAzColour,uPose,uHaze;
    private static long draws,builds;
    static {
        for(int k=0;k<=AROUND;k++) {
            double a=2*Math.PI*k/AROUND;
            AZ[k*4]=(float)Math.cos(a); AZ[k*4+1]=(float)Math.sin(a);
        }
    }
    private DhGroundSkyGpu() {}
    private static boolean ready(ShaderInstance sh) {
        if (!ENABLED || sh==null || com.yourname.radaraddon.client.ShaderPipelineCompat.packInUse()
                || com.yourname.radaraddon.client.ShaderPipelineCompat.shadowPass()) return false;
        if (sh!=lastShader) {
            int program=sh.getId();
            uAz=GL20.glGetUniformLocation(program,"AirAz[0]");
            uGeom=GL20.glGetUniformLocation(program,"AirGeom[0]");
            uColour=GL20.glGetUniformLocation(program,"AirColour[0]");
            uAzColour=GL20.glGetUniformLocation(program,"AirAzColour[0]");
            uPose=GL20.glGetUniformLocation(program,"AirPose");
            uHaze=GL20.glGetUniformLocation(program,"AirHaze");
            lastShader=sh;
        }
        return uAz>=0 && uGeom>=0 && uColour>=0 && uAzColour>=0 && uPose>=0 && uHaze>=0
                && sh.MODEL_VIEW_MATRIX!=null && sh.PROJECTION_MATRIX!=null && sh.COLOR_MODULATOR!=null;
    }
    private static float byteColour(float f) { return ((int)(f*255f)&255)/255f; }
    private static void row(int i,double e,float r,float red,float green,float blue,float alpha) {
        double a=Math.toRadians(e); int p=4*i;
        GEOM[p]=(float)Math.cos(a); GEOM[p+1]=(float)(Math.sin(a)*r); GEOM[p+2]=r;
        COLOUR[p]=byteColour(red); COLOUR[p+1]=byteColour(green); COLOUR[p+2]=byteColour(blue);
        COLOUR[p+3]=byteColour(Math.max(0,Math.min(1,alpha)));
    }
    static boolean tint(Matrix4f pose,Matrix4f proj,double dip,float lum,float strength,float glow) {
        ShaderInstance sh=DhGroundMeshShader.skyCached();
        if(!Double.isFinite(dip) || !ready(sh)) return false;
        double h=-Math.toDegrees(dip)-3;
        for(int i=0;i<=24;i++) {
            double e=h+(90-h)*i/24;
            DhGroundMeshSky.tintColour(e,lum,glow,strength,GRADE);
            row(i,e,1000f,GRADE[0],GRADE[1],GRADE[2],GRADE[3]);
        }
        float far=4_000_000f,near=1f;
        SKY_PROJ.set(proj).m22((far+near)/(near-far)).m32(2*far*near/(near-far));
        draw(sh,pose,SKY_PROJ,false);
        return true;
    }
    static boolean haze(Matrix4f pose,Matrix4f proj,double dip,float[] sun,float[] away,float sunX,double radius,float strength) {
        ShaderInstance sh=DhGroundMeshShader.skyCached();
        if(!Double.isFinite(dip) || !ready(sh) || !Double.isFinite(radius)) return false;
        double h=-Math.toDegrees(dip); float r=(float)radius;
        for(int i=0;i<=16;i++) {
            double e=i<=4?h-3+3.0*i/4:h+9.0*(i-4)/12;
            float a=i<=4?i/4f:1f-(float)DhGroundMeshSky.smooth(0,1,(i-4)/12.0);
            row(i,e,r,1,1,1,a*strength);
        }
        for(int k=0;k<=AROUND;k++) {
            float w=DhGroundMeshSky.sunSide(2*Math.PI*k/AROUND,sunX);
            for(int c=0;c<3;c++) AZ_COLOUR[4*k+c]=byteColour(away[c]+(sun[c]-away[c])*w);
            AZ_COLOUR[4*k+3]=1;
        }
        draw(sh,pose,proj,true);
        return true;
    }
    private static VertexBuffer topology(int steps) {
        BufferBuilder b=Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        // Match the CPU strip exactly, including degenerate connectors and parity.
        for(int i=0;i<steps;i++) {
            vertex(b,0,i+1);
            for(int k=0;k<=AROUND;k++) {
                vertex(b,k,i+1);
                vertex(b,k,i);
            }
            if(steps==16 || i+1<steps) vertex(b,AROUND,i);
        }
        VertexBuffer v=new VertexBuffer(VertexBuffer.Usage.STATIC);
        v.bind(); v.upload(b.end()); builds++;
        return v;
    }
    private static void vertex(BufferBuilder b,int az,int row) { b.vertex(az,row,0).color(255,255,255,255).endVertex(); }
    private static void draw(ShaderInstance sh,Matrix4f pose,Matrix4f proj,boolean haze) {
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        if(haze) { RenderSystem.enableDepthTest(); RenderSystem.depthMask(false); }
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
        try {
            VertexBuffer v=haze?hazeVbo:tintVbo;
            if(v==null) {
                v=topology(haze?16:24);
                if(haze) hazeVbo=v; else tintVbo=v;
            } else v.bind();
            if(sh.MODEL_VIEW_MATRIX!=null) sh.MODEL_VIEW_MATRIX.set(RenderSystem.getModelViewMatrix());
            if(sh.PROJECTION_MATRIX!=null) sh.PROJECTION_MATRIX.set(proj);
            if(sh.COLOR_MODULATOR!=null) sh.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
            sh.apply();
            GL20.glUniform4fv(uAz,AZ); GL20.glUniform4fv(uGeom,GEOM);
            GL20.glUniform4fv(uColour,COLOUR);
            if(haze) GL20.glUniform4fv(uAzColour,AZ_COLOUR);
            GL20.glUniformMatrix4fv(uPose,false,pose.get(POSE)); GL20.glUniform1i(uHaze,haze?1:0);
            v.draw(); draws++;
        } finally {
            sh.clear(); VertexBuffer.unbind();
            RenderSystem.disableBlend();
            if(haze) { RenderSystem.depthMask(true); if(!depth) RenderSystem.disableDepthTest(); }
        }
    }
    static String status() { return "; sky GPU "+ENABLED+", draws/builds "+draws+"/"+builds; }
    static void release() {
        if(tintVbo!=null) tintVbo.close();
        if(hazeVbo!=null) hazeVbo.close();
        tintVbo=hazeVbo=null; lastShader=null; draws=builds=0;
    }
}
