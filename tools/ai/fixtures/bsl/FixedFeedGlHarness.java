package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Exercise the production blit using genuine Minecraft FBOs and the local OpenGL driver. */
public class FixedFeedGlHarness {
    private static byte[] pixels(TextureTarget t) {
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,t.frameBufferId);
        try (MemoryStack stack=MemoryStack.stackPush()) {
            ByteBuffer buf=stack.malloc(t.viewWidth*t.viewHeight*4);
            GL11.glReadPixels(0,0,t.viewWidth,t.viewHeight,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buf);
            byte[] data=new byte[buf.remaining()];buf.get(data);return data;
        }
    }
    private static void paint(TextureTarget target,int left,int right) {
        target.bindWrite(true);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glClearColor(left,0,0,1);GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glEnable(GL11.GL_SCISSOR_TEST); GL11.glScissor(target.viewWidth/2,0,target.viewWidth/2,target.viewHeight);
        GL11.glClearColor(0,right,0,1);GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
    }
    public static void main(String[] args) {
        if (!GLFW.glfwInit()) throw new AssertionError("GLFW init");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
        long window=GLFW.glfwCreateWindow(96,64,"FixedFeedHarness",0,0);
        if(window==0)throw new AssertionError("hidden context");
        GLFW.glfwMakeContextCurrent(window);GL.createCapabilities();RenderSystem.initRenderThread();
        try {
            TextureTarget main=new TextureTarget(96,64,true,false),background=new TextureTarget(96,64,false,false);
            TextureTarget feed=new TextureTarget(16,16,false,false);
            paint(main,1,0);
            byte[] before=pixels(main);
            FixedFeedBuffer.blit(main,background,0,0,96,64,GL11.GL_NEAREST);
            if(!Arrays.equals(before,pixels(background)))throw new AssertionError("player backup");
            paint(main,0,1);byte[] atLens=pixels(main);
            FixedFeedBuffer.blit(main,feed,16,0,80,64,GL11.GL_LINEAR);
            byte[] panel=pixels(feed);
            if(panel[0]!=0||panel[1]!=0||Byte.toUnsignedInt(panel[(16*16-1)*4+1])!=255)
                throw new AssertionError("sensor colour/crop");
            if(!Arrays.equals(atLens,pixels(main)))throw new AssertionError("feed changed source");
            FixedFeedBuffer.blit(background,main,0,0,96,64,GL11.GL_NEAREST);
            if(!Arrays.equals(before,pixels(main)))throw new AssertionError("world not restored");
            if(GL11.glGetError()!=GL11.GL_NO_ERROR)throw new AssertionError("GL error");
            System.out.println("PASS actual "+GL11.glGetString(GL11.GL_RENDERER)+" FBOs: feed crop, player colour restoration");
            feed.destroyBuffers();background.destroyBuffers();main.destroyBuffers();
        } finally {GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate();}
    }
}
