package com.yourname.radaraddon.dhground.client.cloud;
import org.lwjgl.glfw.GLFW;import org.lwjgl.opengl.GL;import org.lwjgl.BufferUtils;import static org.lwjgl.opengl.GL33C.*;
public final class PixelUnpackCheck {
 static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  if(!GLFW.glfwInit())throw new IllegalStateException("GLFW init");
  GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR,3);
  long window=GLFW.glfwCreateWindow(32,32,"Weather upload check",0,0);if(window==0)throw new IllegalStateException("window");
  try{GLFW.glfwMakeContextCurrent(window);GL.createCapabilities();
   int[] keys={GL_UNPACK_ALIGNMENT,GL_UNPACK_ROW_LENGTH,GL_UNPACK_IMAGE_HEIGHT,GL_UNPACK_SKIP_PIXELS,GL_UNPACK_SKIP_ROWS,GL_UNPACK_SKIP_IMAGES,GL_UNPACK_SWAP_BYTES,GL_UNPACK_LSB_FIRST};
   int[] poison={8,4096,6000,21,78,3,1,1};CloudPixelUnpack state=new CloudPixelUnpack();
   int texture=glGenTextures(),pbo=glGenBuffers();glBindTexture(GL_TEXTURE_2D,texture);
   var input=BufferUtils.createFloatBuffer(1024);for(int i=0;i<1024;i++)input.put(i/1024f);input.flip();
   for(int round=0;round<3;round++){
    for(int k=0;k<keys.length;k++)glPixelStorei(keys[k],poison[k]);glBindBuffer(GL_PIXEL_UNPACK_BUFFER,pbo);glBufferData(GL_PIXEL_UNPACK_BUFFER,16384,GL_STATIC_DRAW);
    state.begin();try{
     ok(glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)==0,"client pointer not PBO offset");
     if(round==0)glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,16,16,0,GL_RGBA,GL_FLOAT,(java.nio.ByteBuffer)null);
     if(round==2)throw new IllegalArgumentException("synthetic failure");
     glTexSubImage2D(GL_TEXTURE_2D,0,0,0,16,16,GL_RGBA,GL_FLOAT,input);
    }catch(IllegalArgumentException expected){ok(round==2,"expected scope failure");}finally{state.restore();}
    for(int k=0;k<keys.length;k++)ok(glGetInteger(keys[k])==poison[k],"state restored "+k);
    ok(glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)==pbo,"PBO restored");ok(glGetError()==0,"GL clean");
    var read=BufferUtils.createFloatBuffer(1024);glGetTexImage(GL_TEXTURE_2D,0,GL_RGBA,GL_FLOAT,read);
    for(int i=0;i<1024;i++)ok(read.get(i)==input.get(i),"pixel "+i);
   }
   glBindBuffer(GL_PIXEL_UNPACK_BUFFER,0);glDeleteBuffers(pbo);glDeleteTextures(texture);
   System.out.println("PASS "+n+" real GPU pixel-unpack checks; "+glGetString(GL_RENDERER)+" / "+glGetString(GL_VERSION));
  }finally{GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate();}
 }
}
