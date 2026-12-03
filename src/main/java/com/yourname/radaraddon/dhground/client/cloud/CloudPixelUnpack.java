package com.yourname.radaraddon.dhground.client.cloud;
import static org.lwjgl.opengl.GL33C.*;
/** Scoped client-memory uploads. Minecraft atlas uploads leave non-default row/skip state. Render thread only. */
final class CloudPixelUnpack {
 private static final int[] KEYS={GL_UNPACK_ALIGNMENT,GL_UNPACK_ROW_LENGTH,GL_UNPACK_IMAGE_HEIGHT,
   GL_UNPACK_SKIP_PIXELS,GL_UNPACK_SKIP_ROWS,GL_UNPACK_SKIP_IMAGES,GL_UNPACK_SWAP_BYTES,GL_UNPACK_LSB_FIRST};
 private final int[] values=new int[KEYS.length];private int buffer;private boolean open;
 void begin(){
  if(open)throw new IllegalStateException("Nested cloud pixel upload");
  buffer=glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
  for(int i=0;i<KEYS.length;i++)values[i]=glGetInteger(KEYS[i]);
  open=true;glBindBuffer(GL_PIXEL_UNPACK_BUFFER,0);
  for(int i=0;i<KEYS.length;i++)glPixelStorei(KEYS[i],i==0?1:0);
 }
 void restore(){
  if(!open)throw new IllegalStateException("No cloud pixel upload");
  for(int i=0;i<KEYS.length;i++)glPixelStorei(KEYS[i],values[i]);
  glBindBuffer(GL_PIXEL_UNPACK_BUFFER,buffer);open=false;
 }
}
