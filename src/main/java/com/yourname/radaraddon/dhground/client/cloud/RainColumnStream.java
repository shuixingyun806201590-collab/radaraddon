package com.yourname.radaraddon.dhground.client.cloud;
import java.nio.FloatBuffer;
import static org.lwjgl.opengl.GL33C.*;
/** Fixed 4 KiB stream; replace storage instead of overwriting a texture still used by queued draws. */
final class RainColumnStream implements AutoCloseable {
 static final int FLOATS=16*16*4;
 private int buffer,texture;
 void upload(FloatBuffer data){
  if(data.remaining()!=FLOATS)throw new IllegalArgumentException("Expected exactly 256 rain columns");
  int oldArray=glGetInteger(GL_ARRAY_BUFFER_BINDING),oldTexture=glGetInteger(GL_TEXTURE_BINDING_BUFFER);
  try{
   if(buffer==0)buffer=glGenBuffers();
   glBindBuffer(GL_ARRAY_BUFFER,buffer);
   glBufferData(GL_ARRAY_BUFFER,(long)FLOATS*Float.BYTES,GL_STREAM_DRAW);
   glBufferSubData(GL_ARRAY_BUFFER,0,data);
   if(texture==0){texture=glGenTextures();glBindTexture(GL_TEXTURE_BUFFER,texture);glTexBuffer(GL_TEXTURE_BUFFER,GL_RGBA32F,buffer);}
  }finally{glBindTexture(GL_TEXTURE_BUFFER,oldTexture);glBindBuffer(GL_ARRAY_BUFFER,oldArray);}
 }
 int bind(){int old=glGetInteger(GL_TEXTURE_BINDING_BUFFER);glBindTexture(GL_TEXTURE_BUFFER,texture);return old;}
 static void restore(int previous){glBindTexture(GL_TEXTURE_BUFFER,previous);}
 @Override public void close(){if(texture!=0)glDeleteTextures(texture);if(buffer!=0)glDeleteBuffers(buffer);texture=buffer=0;}
}
