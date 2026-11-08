package com.yourname.radaraddon.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import com.yourname.radaraddon.RadarAddonMod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** One reusable color copy per active view, never sampling the framebuffer being drawn. */
public final class ConventionalShockwaveScene {
    private static final int SIZE=2048;
    private static TextureTarget copy;
    private static final int[] VIEWPORT=new int[4];
    private static float copyX,copyY;
    private static boolean failed;
    private ConventionalShockwaveScene(){}
    public static boolean capture(){
        RenderSystem.assertOnRenderThread();
        if(failed)return false;
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,VIEWPORT);
        int w=VIEWPORT[2],h=VIEWPORT[3];
        if(w<1||h<1||w>8192||h>8192)return false;
        // Fixed allocation avoids reallocating every time an auxiliary camera changes viewport.
        // MSAA resolve also constrains color formats/scaling; keep the visible dust fallback.
        if(GL11.glGetInteger(GL13.GL_SAMPLES)>0)return false;
        double scale=Math.min(1,(double)SIZE/Math.max(w,h));
        int cw=Math.max(1,(int)(w*scale)),ch=Math.max(1,(int)(h*scale));
        copyX=(float)cw/SIZE;copyY=(float)ch/SIZE;
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int active=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int texture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int drawBuffer=GL11.glGetInteger(GL20.GL_DRAW_BUFFER0),sourceRead=-1;
        if(drawBuffer==GL11.GL_NONE)return false;
        boolean scissor=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try{
            if(copy==null){
                copy=new TextureTarget(SIZE,SIZE,false,Minecraft.ON_OSX);
                RenderSystem.bindTexture(copy.getColorTextureId());
                // Keep HDR color values when the current target belongs to a shader pack.
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL30.GL_RGBA16F,SIZE,SIZE,0,
                        GL11.GL_RGBA,GL11.GL_FLOAT,(java.nio.ByteBuffer)null);
                copy.setFilterMode(GL11.GL_LINEAR);
            }
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,draw);
            sourceRead=GL11.glGetInteger(GL11.GL_READ_BUFFER);
            GL11.glReadBuffer(drawBuffer);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,copy.frameBufferId);
            GL30.glBlitFramebuffer(VIEWPORT[0],VIEWPORT[1],VIEWPORT[0]+w,VIEWPORT[1]+h,
                    0,0,cw,ch,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
            return true;
        }catch(RuntimeException ex){
            failed=true;
            RadarAddonMod.LOGGER.warn("Shockwave scene capture unavailable in this world; dust and debris retained",ex);
            return false;
        }finally{
            // Read-buffer selection belongs to its FBO; restore before switching away.
            if(sourceRead!=-1){GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,draw);GL11.glReadBuffer(sourceRead);}
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            RenderSystem.viewport(VIEWPORT[0],VIEWPORT[1],w,h);
            if(scissor)GL11.glEnable(GL11.GL_SCISSOR_TEST);
            RenderSystem.activeTexture(active);RenderSystem.bindTexture(texture);
        }
    }
    public static void bind(){
        var shader=ConventionalShockwaveShaders.refraction();
        RenderSystem.setShader(ConventionalShockwaveShaders::refraction);
        RenderSystem.setShaderTexture(0,copy.getColorTextureId());
        shader.safeGetUniform("Viewport").set((float)VIEWPORT[0],(float)VIEWPORT[1],(float)VIEWPORT[2],(float)VIEWPORT[3]);
        shader.safeGetUniform("CopyScale").set(copyX,copyY);
    }
    public static void release(){
        if(copy!=null){
            // An old vanilla copy may outlive a pack toggle; destroying it unbinds both targets.
            int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int discarded=copy.frameBufferId;
            try{
                copy.destroyBuffers();
            }finally{
                copy=null;
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw==discarded?0:draw);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read==discarded?0:read);
            }
        }
        failed=false;
    }
}
