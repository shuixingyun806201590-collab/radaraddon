package com.yourname.radaraddon.client.perf;

import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL33.*;

public final class MapUploadNativeCheck {
    static int checks;
    static void ok(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args) throws Exception {
        ok(GLFW.glfwInit(),"glfw");GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR,3);
        long window=GLFW.glfwCreateWindow(64,64,"Map query test",0,0);ok(window!=0,"hidden context");
        try{
            GLFW.glfwMakeContextCurrent(window);GL.createCapabilities();
            long[] sums=new long[7],results=new long[7];int[] totals=new int[7],goals={4,4,4,4,4,4,4};boolean[] done=new boolean[7];
            Object timer=MapUploadTimer.create(sums,results,totals,goals,done);ok(MapUploadTimer.ready(timer),"real backend");
            int texture=glGenTextures();glBindTexture(GL_TEXTURE_2D,texture);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,16,16,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
            var data=BufferUtils.createByteBuffer(1024);for(int i=0;i<1024;i++)data.put((byte)i);data.flip();
            long deadline=System.nanoTime()+5_000_000_000L;boolean all=false;
            while(!all && System.nanoTime()<deadline){
                MapUploadTimer.ready(timer);
                for(int t=0;t<7;t++)if(!done[t]){ok(MapUploadTimer.pre(timer),"native pre");glTexSubImage2D(GL_TEXTURE_2D,0,0,0,16,16,GL_RGBA,GL_UNSIGNED_BYTE,data);ok(MapUploadTimer.post(timer,t),"native post");}
                glFlush();Thread.sleep(1);all=true;for(boolean d:done)all&=d;
            }
            ok(all,"all type measurements eventually complete");
            for(int i=0;i<7;i++){ok(totals[i]==4,"native exact goal");ok(results[i]>0,"positive ns result");}
            var read=BufferUtils.createByteBuffer(1024);glGetTexImage(GL_TEXTURE_2D,0,GL_RGBA,GL_UNSIGNED_BYTE,read);
            for(int i=0;i<1024;i++)ok(read.get(i)==data.get(i),"actual upload preserved");
            MapUploadTimer.ready(timer);MapUploadTimer.releaseAll();ok(glGetError()==0,"native GL clean after release");
            Object again=MapUploadTimer.create(new long[7],new long[7],new int[7],goals,new boolean[7]);ok(MapUploadTimer.ready(again),"new session allocate");
            MapUploadTimer.pre(again);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,16,16,GL_RGBA,GL_UNSIGNED_BYTE,data);MapUploadTimer.post(again,0);
            MapUploadTimer.releaseAll();ok(glGetError()==0,"delete outstanding timestamps without waiting");
            System.out.println("PASS "+checks+" native map query checks; "+glGetString(GL_RENDERER));
        }finally{GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate();}
    }
}
