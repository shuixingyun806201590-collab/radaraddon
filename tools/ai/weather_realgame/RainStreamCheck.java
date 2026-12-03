package com.yourname.radaraddon.dhground.client.cloud;
import org.lwjgl.glfw.GLFW;import org.lwjgl.opengl.GL;import org.lwjgl.BufferUtils;import static org.lwjgl.opengl.GL33C.*;
public final class RainStreamCheck {
 static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 static int shader(int kind,String src){int s=glCreateShader(kind);glShaderSource(s,src);glCompileShader(s);ok(glGetShaderi(s,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(s));return s;}
 public static void main(String[] args){
  if(!GLFW.glfwInit())throw new IllegalStateException("GLFW init");GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE,GLFW.GLFW_FALSE);GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR,3);
  long window=GLFW.glfwCreateWindow(32,32,"Rain buffer check",0,0);if(window==0)throw new IllegalStateException("window");
  try{GLFW.glfwMakeContextCurrent(window);GL.createCapabilities();
   int out=glGenTextures();glBindTexture(GL_TEXTURE_2D,out);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,16,64,0,GL_RGBA,GL_FLOAT,(java.nio.ByteBuffer)null);
   int fbo=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,out,0);ok(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"float target");glViewport(0,0,16,16);
   int v=shader(GL_VERTEX_SHADER,"#version 330 core\nvoid main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2-1,0,1);}");
   int f=shader(GL_FRAGMENT_SHADER,"#version 330 core\nuniform samplerBuffer Surface;out vec4 result;void main(){ivec2 p=ivec2(gl_FragCoord.xy);result=texelFetch(Surface,p.x+(p.y&15)*16);}");
   int program=glCreateProgram();glAttachShader(program,v);glAttachShader(program,f);glLinkProgram(program);ok(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));glUseProgram(program);glUniform1i(glGetUniformLocation(program,"Surface"),2);int vao=glGenVertexArrays();glBindVertexArray(vao);
   int sentinelArray=glGenBuffers(),sentinelTexture=glGenTextures(),pbo=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,sentinelArray);glBufferData(GL_ARRAY_BUFFER,4096L,GL_STATIC_DRAW);
   glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_BUFFER,sentinelTexture);glTexBuffer(GL_TEXTURE_BUFFER,GL_RGBA32F,sentinelArray);
   int[] keys={GL_UNPACK_ALIGNMENT,GL_UNPACK_ROW_LENGTH,GL_UNPACK_IMAGE_HEIGHT,GL_UNPACK_SKIP_PIXELS,GL_UNPACK_SKIP_ROWS,GL_UNPACK_SKIP_IMAGES,GL_UNPACK_SWAP_BYTES,GL_UNPACK_LSB_FIRST};int[] poison={8,4096,6000,21,78,3,1,1};
   for(int i=0;i<keys.length;i++)glPixelStorei(keys[i],poison[i]);glBindBuffer(GL_PIXEL_UNPACK_BUFFER,pbo);glBufferData(GL_PIXEL_UNPACK_BUFFER,16384L,GL_STATIC_DRAW);
   var input=BufferUtils.createFloatBuffer(1024);var read=BufferUtils.createFloatBuffer(1024);var stream=new RainColumnStream();
   for(int round=0;round<64;round++){
    input.clear();for(int i=0;i<1024;i++)input.put((i-round)/1024f);input.flip();stream.upload(input);
    ok(glGetInteger(GL_ARRAY_BUFFER_BINDING)==sentinelArray,"array buffer restored");ok(glGetInteger(GL_TEXTURE_BINDING_BUFFER)==sentinelTexture,"texture buffer restored after upload");
    for(int i=0;i<keys.length;i++)ok(glGetInteger(keys[i])==poison[i],"UNPACK untouched");ok(glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)==pbo,"PBO untouched");
    int previous=stream.bind();try{glDrawArrays(GL_TRIANGLES,0,3);}finally{RainColumnStream.restore(previous);}
    ok(glGetInteger(GL_TEXTURE_BINDING_BUFFER)==sentinelTexture,"texture buffer restored after draw");glReadPixels(0,0,16,16,GL_RGBA,GL_FLOAT,read);
    for(int i=0;i<1024;i++)ok(read.get(i)==input.get(i),"shader sees current orphaned storage round="+round+" value="+i);ok(glGetError()==0,"GL clean");
   }
   // Queue four different stores before any readback; earlier draws must retain their own data.
   for(int round=0;round<4;round++){input.clear();for(int i=0;i<1024;i++)input.put(round+i/1024f);input.flip();stream.upload(input);glViewport(0,round*16,16,16);int previous=stream.bind();try{glDrawArrays(GL_TRIANGLES,0,3);}finally{RainColumnStream.restore(previous);}}
   var queued=BufferUtils.createFloatBuffer(4096);glReadPixels(0,0,16,64,GL_RGBA,GL_FLOAT,queued);for(int round=0;round<4;round++)for(int i=0;i<1024;i++)ok(queued.get(round*1024+i)==round+i/1024f,"queued draw keeps original storage");glViewport(0,0,16,16);
   boolean rejected=false;try{input.limit(8);stream.upload(input);}catch(IllegalArgumentException expected){rejected=true;}ok(rejected,"reject incomplete input");ok(glGetInteger(GL_ARRAY_BUFFER_BINDING)==sentinelArray&&glGetInteger(GL_TEXTURE_BINDING_BUFFER)==sentinelTexture,"invalid upload leaves bindings intact");
   stream.close();stream.close();ok(glGetError()==0,"idempotent release");input.clear();for(int i=0;i<1024;i++)input.put(0);input.flip();stream.upload(input);int previous=stream.bind();try{glDrawArrays(GL_TRIANGLES,0,3);}finally{RainColumnStream.restore(previous);}glReadPixels(0,0,16,16,GL_RGBA,GL_FLOAT,read);for(int i=0;i<1024;i++)ok(read.get(i)==0,"recreate does not retain old columns");stream.close();
   System.out.println("PASS "+n+" real GPU rain stream checks; "+glGetString(GL_RENDERER)+" / "+glGetString(GL_VERSION));
  }finally{GLFW.glfwDestroyWindow(window);GLFW.glfwTerminate();}
 }
}
