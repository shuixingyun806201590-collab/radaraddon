package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.weather.client.SurfaceWeather;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import static org.lwjgl.opengl.GL33C.*;

/** World only. Read main colour/depth from a separate draw target, then blend only the light layer back. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WorldLighting {
    private static final CloudGlState STATE=new CloudGlState();
    private static final CloudPixelUnpack UNPACK=new CloudPixelUnpack();
    private static final Matrix4f INV=new Matrix4f(),VP=new Matrix4f();
    private static final Vector4f SUN=new Vector4f();
    private static CloudProgram film,light,combine,horizon;
    private static int horizonTex,horizonFbo;
    private static int vao,output,outputFbo,glow,glowFbo,grid,width,height,divisor,uploaded=-1;
    private static boolean failed,checked,unknownLoader;
    private static java.lang.reflect.Method optifine;
    private static long last;
    private static float exposure;
    private WorldLighting(){}

    public static boolean external(){
        if(ShaderPipelineCompat.packInUse())return !FrameTarget.active();
        if(!checked){
            checked=true;
            try{optifine=Class.forName("net.optifine.Config",false,WorldLighting.class.getClassLoader()).getMethod("isShaders");}
            catch(ClassNotFoundException ignored){} // Normal Forge install
            catch(ReflectiveOperationException | LinkageError e){unknownLoader=true;}
        }
        if(unknownLoader)return true;
        if(optifine==null)return false;
        try{return Boolean.TRUE.equals(optifine.invoke(null));}
        catch(ReflectiveOperationException | LinkageError e){unknownLoader=true;return true;}
    }
    public static boolean enabled(ClientLevel world){
        return !failed && world!=null && world.dimension()==Level.OVERWORLD
                && DhGroundConfig.builtinLighting() && !external();
    }

    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        var mc=Minecraft.getInstance();
        var world=mc.level;
        if(!enabled(world)){
            if(vao!=0)release();
            return;
        }
        if(ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass() ||
                e.getCamera().getFluidInCamera()!=FogType.NONE)return;
        var main=mc.getMainRenderTarget();
        if(main.frameBufferId<=0 || main.getDepthTextureId()<=0 || main.getColorTextureId()<=0
                || main.width<10 || main.height<10 || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=main.frameBufferId)return;
        STATE.save();
        try{
            int quality=DhGroundConfig.lightingQuality();
            int div=quality==2?5:quality==1?8:10;
            if(width!=main.width || height!=main.height || divisor!=div)prepare(main.width,main.height,div);
            glDisable(GL_SCISSOR_TEST);glDisable(GL_DEPTH_TEST);glDepthMask(false);
            glDisable(GL_CULL_FACE);glDisable(GL_BLEND);glBindVertexArray(vao);
            boolean mapped=SurfaceWeather.mapped(world);
            boolean changed=mapped && uploaded!=SurfaceWeather.revision();
            if(changed){
                UNPACK.begin();
                try{
                    bind(2,grid);
                    glTexSubImage2D(GL_TEXTURE_2D,0,0,0,SurfaceWeather.SIZE,SurfaceWeather.SIZE,
                            GL_RGBA,GL_FLOAT,SurfaceWeather.grid());
                    uploaded=SurfaceWeather.revision();
                }finally{UNPACK.restore();}
            }
            bind(0,main.getColorTextureId());bind(1,main.getDepthTextureId());bind(2,grid);
            float partial=e.getPartialTick();
            var p=e.getCamera().getPosition();
            float day=world.getSkyDarken(partial);
            double angle=world.getSunAngle(partial);
            float sx=(float)-Math.sin(angle),sy=(float)Math.cos(angle),sz=0f;
            VP.set(e.getProjectionMatrix()).mul(e.getPoseStack().last().pose());
            INV.set(VP).invert();
            SUN.set(sx,sy,sz,0).mul(VP);
            float sunW=Math.max(SUN.w,.01f);
            long now=System.nanoTime();
            float ambient=world.getBrightness(LightLayer.SKY,e.getCamera().getBlockPosition())/15f;
            exposure=last==0?ambient:exposure+(ambient-exposure)*Math.min(1f,(now-last)*.000000004f);
            last=now;
            boolean local=SurfaceWeather.local(world);
            float rain=local?SurfaceWeather.rain():world.getRainLevel(partial);
            float mist=local?SurfaceWeather.mist():rain*.5f;
            if(changed){
                glBindFramebuffer(GL_FRAMEBUFFER,horizonFbo);
                glViewport(0,0,SurfaceWeather.SIZE,SurfaceWeather.SIZE);
                horizon.use();
                horizon.integer("Material",2);
                horizon.vector("Sun",sx,sy,sz);
                glDrawArrays(GL_TRIANGLES,0,3);
            }
            bind(4,horizonTex);
            float eyeX=(float)(p.x-1024*Math.floor(p.x/1024)),eyeZ=(float)(p.z-1024*Math.floor(p.z/1024));
            glBindFramebuffer(GL_FRAMEBUFFER,glowFbo);
            glViewport(0,0,width/div,height/div);
            light.use();
            light.integer("Scene",0);light.integer("Depth",1);
            light.vector("Solar",SUN.x*.5f/sunW+.5f,SUN.y*.5f/sunW+.5f,SUN.w);
            light.pair("Pixel",1f/width,1f/height);
            light.integer("Quality",quality);
            light.integer("Mapped",mapped && FrameBridge.terrainShadows?1:0);light.integer("Horizon",4);
            light.matrix("InverseVP",INV);
            light.vector("Eye",eyeX,(float)p.y,eyeZ);
            glDrawArrays(GL_TRIANGLES,0,3);

            glBindFramebuffer(GL_FRAMEBUFFER,outputFbo);
            int scale=layerScale(div);
            glViewport(0,0,width/scale,height/scale);
            bind(3,glow);
            film.use();
            film.integer("Scene",0);film.integer("Depth",1);film.integer("Material",2);film.integer("Light",3);
            film.integer("Mapped",mapped?1:0);film.integer("Quality",quality);
            film.matrix("InverseVP",INV);film.matrix("VP",VP);
            film.vector("Sun",sx,sy,sz);
            // Reduce in double precision before converting. Texture addressing and noise
            // are periodic at 1024 blocks, including the negative world quadrants.
            film.vector("Eye",eyeX,(float)p.y,eyeZ);
            film.integer("Horizon",4);
            film.integer("TerrainShadows",FrameBridge.terrainShadows?1:0);
            film.pair("LayerSize",width/scale,height/scale);
            boolean waves=mapped && quality>0 && SurfaceWeather.water();
            film.integer("WavePass",0);
            film.integer("WaterMesh",waves?1:0);
            film.scalar("Clock",(Math.floorMod(world.getGameTime(),24000)+partial)*.05f);
            film.quartet("Climate",day,rain,mist,exposure);
            film.pair("Surface",local?SurfaceWeather.wetness():0,local?SurfaceWeather.waves():0);
            glDrawArrays(GL_TRIANGLES,0,3);
            if(waves){
                film.integer("WavePass",1);
                glDrawArraysInstanced(GL_TRIANGLES,0,quality==2?24:6,SurfaceWeather.SIZE*SurfaceWeather.SIZE);
            }
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,main.frameBufferId);
            glViewport(0,0,width,height);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
            bind(0,output);
            bind(1,0);
            combine.use();
            combine.integer("Layer",0);
            glDrawArrays(GL_TRIANGLES,0,3);
        }catch(Exception error){
            failed=true;
            release();
            LogUtils.getLogger().error("[WorldLighting] disabled until resource reload",error);
        }finally{STATE.restore();}
    }
    private static void bind(int unit,int id){
        glActiveTexture(GL_TEXTURE0+unit);
        glBindTexture(GL_TEXTURE_2D,id);
    }
    private static int texture(int w,int h,boolean data){
        int id=glGenTextures();
        bind(0,id);
        int filter=data?GL_NEAREST:GL_LINEAR;
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D,0,data?GL_RGBA32F:GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
        return id;
    }
    private static int target(int texture){
        int id=glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER,id);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,texture,0);
        if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE){
            glDeleteFramebuffers(id);
            throw new IllegalStateException("Incomplete lighting framebuffer");
        }
        return id;
    }
    private static int layerScale(int div){return div==5?2:div==8?4:6;}
    private static void prepare(int w,int h,int div)throws java.io.IOException{
        UNPACK.begin();
        try{
            if(vao==0){
                vao=glGenVertexArrays();
                light=new CloudProgram("light_scatter.frag");
                film=new CloudProgram("light_scene.vert","world_lighting.frag");
                horizon=new CloudProgram("light_horizon.frag");
                combine=new CloudProgram("light_blend.frag");
                grid=texture(SurfaceWeather.SIZE,SurfaceWeather.SIZE,true);
                horizonTex=texture(SurfaceWeather.SIZE,SurfaceWeather.SIZE,true);
                horizonFbo=target(horizonTex);
            }
            dropTargets();
            int scale=layerScale(div);
            output=texture(w/scale,h/scale,false);outputFbo=target(output);
            glow=texture(w/div,h/div,false);glowFbo=target(glow);
            width=w;height=h;divisor=div;
        }finally{UNPACK.restore();}
    }
    private static void dropTargets(){
        glDeleteFramebuffers(outputFbo);glDeleteFramebuffers(glowFbo);
        glDeleteTextures(output);glDeleteTextures(glow);
        outputFbo=glowFbo=output=glow=width=height=0;
    }
    private static void release(){
        dropTargets();
        if(light!=null)light.close();
        if(film!=null)film.close();
        if(combine!=null)combine.close();
        if(horizon!=null)horizon.close();
        light=film=combine=horizon=null;
        glDeleteFramebuffers(horizonFbo);glDeleteTextures(horizonTex);
        horizonFbo=horizonTex=0;
        glDeleteTextures(grid);glDeleteVertexArrays(vao);
        grid=vao=0;uploaded=-1;last=0;
    }
    @SubscribeEvent
    public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e){
        com.mojang.blaze3d.systems.RenderSystem.recordRenderCall(WorldLighting::reload);
    }
    static void reload(){release();failed=false;}
}
