package com.yourname.radaraddon.dhground.client;
import com.mojang.blaze3d.platform.NativeImage;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL44C.*;
import java.util.Arrays;
import org.lwjgl.opengl.GL;
public class StreamProbe {
    static void check(boolean v){if(!v)throw new AssertionError();}
    static void verify(int id) {
        check(glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)==id && glGetInteger(GL_UNPACK_ALIGNMENT)==8
             && glGetInteger(GL_UNPACK_ROW_LENGTH)==137 && glGetInteger(GL_UNPACK_SKIP_PIXELS)==7
             && glGetInteger(GL_UNPACK_SKIP_ROWS)==3 && glGetError()==0);
    }
    public static void main(String[] args) {
        check(glfwInit());
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long handle=glfwCreateWindow(80,80,"Atlas",0,0);
        check(handle!=0);
        glfwMakeContextCurrent(handle);
        GL.createCapabilities();
        System.out.println(glGetString(GL_VERSION)+" "+glGetString(GL_RENDERER));
        int id=glGenTextures();glBindTexture(GL_TEXTURE_2D,id);
        int[] cpu=new int[160*160],gpu=new int[cpu.length];
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,160,160,0,GL_RGBA,GL_UNSIGNED_BYTE,cpu);
        int pbo=glGenBuffers();glBindBuffer(GL_PIXEL_UNPACK_BUFFER,pbo);glBufferData(GL_PIXEL_UNPACK_BUFFER,32L,GL_STATIC_DRAW);
        glPixelStorei(GL_UNPACK_ROW_LENGTH,137);glPixelStorei(GL_UNPACK_SKIP_ROWS,3);glPixelStorei(GL_UNPACK_ALIGNMENT,8);glPixelStorei(GL_UNPACK_SKIP_PIXELS,7);
        int detached=DhGroundColourStream.detachUnpack();
        check(glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)==0);
        DhGroundColourStream.restoreUnpack(detached);
        verify(pbo);
        boolean direct=Boolean.getBoolean("radaraddon.dh.directAtlas");
        NativeImage img=new NativeImage();
        int copies=0,overflow=0;
        for(int frame=0;frame<100;frame++) {
            int count=0;
            try{
                DhGroundColourStream.begin();
                for(int i=0;i<(frame%7==0?50:6);i++) {
                    img.phase=frame*901+i;
                    int x=img.phase%73,y=(frame*11+i)%92;
                    int w=i%3==0?2:i%3==1?74:36,h=i%3==0?2:34;
                    if(!DhGroundColourStream.put(img,x,y,w,h)) {
                        check(glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)==0);
                        glPixelStorei(GL_UNPACK_SKIP_ROWS,0);
                        glPixelStorei(GL_UNPACK_ROW_LENGTH,0);
                        glPixelStorei(GL_UNPACK_SKIP_PIXELS,0);
                        glPixelStorei(GL_UNPACK_ALIGNMENT,4);
                        int[] sub=new int[w*h];
                        for(int j=0;j<h;j++)for(int k=0;k<w;k++)sub[j*w+k]=img.getPixelRGBA(x+k,y+j);
                        glTexSubImage2D(GL_TEXTURE_2D,0,x,y,w,h,GL_RGBA,GL_UNSIGNED_BYTE,sub);
                        overflow++;
                    }
                    count++;copies++;
                    for(int j=y;j<y+h;j++)for(int k=x;k<x+w;k++) cpu[160*j+k]=img.getPixelRGBA(k,j);
                }
            } finally {DhGroundColourStream.finish();}
            check(count>0);verify(pbo);
            glGetTexImage(GL_TEXTURE_2D,0,GL_RGBA,GL_UNSIGNED_BYTE,gpu);
            check(Arrays.equals(cpu,gpu));verify(pbo);
            if(frame%19==0) DhGroundColourStream.clear();
        }
        check(copies==1260 && overflow==(direct ? copies : 360));
        DhGroundColourStream.clear();verify(pbo);
        glDeleteBuffers(pbo);glDeleteTextures(id);glfwDestroyWindow(handle);glfwTerminate();
        System.out.println("PASS 100 frames. uploads="+copies+" capacity fallback="+overflow+" foreign state restored");
    }
}
