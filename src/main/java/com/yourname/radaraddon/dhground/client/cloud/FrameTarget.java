package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import static org.lwjgl.opengl.GL30.*;

/**
 * HaihouFrame keeps colortex0 unswapped until composite. Iris shares vanilla
 * depth but not colour. Feed the far and cloud passes into that same image
 * before SR takes the world snapshot. No texture copies or HUD interception.
 */
public final class FrameTarget {
    private static Method name, manager, pipeline, get, texture;
    private static Field targets;
    private static int fbo, colour, attached;
    private static Object attachment;
    private static boolean warned;
    private FrameTarget(){}

    public static boolean ownPack(){
        if(!ShaderPipelineCompat.packInUse())return false;
        try{
            if(name==null)name=Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPackName");
            return "HaihouFrame".equals(name.invoke(null));
        }catch(ReflectiveOperationException | RuntimeException | LinkageError e){
            warn(e);
            return false;
        }
    }

    private static void warn(Throwable e){
        if(!warned)LogUtils.getLogger().warn("[HaihouFrame] Cannot share the world target, retaining external shader handling",e);
        warned=true;
    }

    static void begin(RenderTarget main){
        colour=0;
        if(!ownPack()){
            release();
            return;
        }
        try{
            if(texture==null){
                manager=name.getDeclaringClass().getMethod("getPipelineManager");
                pipeline=manager.getReturnType().getMethod("getPipelineNullable");
                targets=Class.forName("net.irisshaders.iris.pipeline.IrisRenderingPipeline").getDeclaredField("renderTargets");
                targets.setAccessible(true);
                get=targets.getType().getMethod("get",int.class);
                texture=get.getReturnType().getMethod("getMainTexture");
            }
            Object current=pipeline.invoke(manager.invoke(null));
            if(!targets.getDeclaringClass().isInstance(current)){ release(); return; }
            Object image=get.invoke(targets.get(current),0);
            if(image==null)return;
            int id=(int)texture.invoke(image);
            if(id<=0 || main.getDepthTextureId()<=0)return;
            int draw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            try{
                if(fbo==0)fbo=glGenFramebuffers();
                if(fbo==0)return;
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
                if(attached!=id || attachment!=image){
                    glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,id,0);
                    if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)
                        throw new IllegalStateException("Incomplete world colour attachment");
                    attached=id;
                    attachment=image;
                }
                colour=id;
            }finally{glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);}
        }catch(ReflectiveOperationException | RuntimeException | LinkageError e){warn(e);}
    }

    static void release(){
        if(fbo!=0)glDeleteFramebuffers(fbo);
        attached=fbo=colour=0;
        attachment=null;
    }

    public static boolean active(){return colour!=0;}
    public static int colour(RenderTarget main){return active()?colour:main.getColorTextureId();}
    public static int framebuffer(RenderTarget main){return active()?fbo:main.frameBufferId;}
}
