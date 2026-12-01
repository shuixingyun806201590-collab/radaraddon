package hsebench;
import static org.lwjgl.opengl.GL33C.*;
import net.minecraft.client.Minecraft;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import java.nio.*;
import java.nio.file.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.lwjgl.BufferUtils;
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class CloudVideo {
 static final int W=640,H=360;
 static final Path DIR=Path.of(System.getProperty("transition.out"),"motion");
 static final ArrayBlockingQueue<CloudVideoFrame> QUEUE=new ArrayBlockingQueue<>(8);
 static final ByteBuffer BYTES=BufferUtils.createByteBuffer(W*H*4);
 static int fbo,texture,pbo,index,burst;static long fence,start,last,captured;static double north;
 static void init()throws Exception {
  Files.createDirectories(DIR);
  int oldTex=glGetInteger(GL_TEXTURE_BINDING_2D);
  texture=glGenTextures();glBindTexture(GL_TEXTURE_2D,texture);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,W,H,0,GL_RGBA,GL_UNSIGNED_BYTE,(ByteBuffer)null);
  glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);glBindTexture(GL_TEXTURE_2D,oldTex);
  fbo=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,texture,0);
  if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("video fbo");
  pbo=glGenBuffers();glBindBuffer(GL_PIXEL_PACK_BUFFER,pbo);glBufferData(GL_PIXEL_PACK_BUFFER,W*H*4,GL_STREAM_READ);
  Thread writer=new Thread(CloudVideo::write,"cloud-evidence-png");writer.setDaemon(true);writer.start();
 }
 static void write() {
  try {while(true){
   var f=QUEUE.take();var im=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
   for(int y=0;y<H;y++)for(int x=0;x<W;x++){int a=(y*W+x)*4;im.setRGB(x,H-1-y,((f.bytes[a]&255)<<16)|((f.bytes[a+1]&255)<<8)|(f.bytes[a+2]&255));}
   String name=String.format("%04d.png",f.index);ImageIO.write(im,"png",DIR.resolve(name).toFile());
   Files.writeString(DIR.resolve("frames.csv"),name+","+f.nano+","+f.north+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
  }}catch(Exception ex){ex.printStackTrace();}
 }
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e) {
  if(e.phase!=TickEvent.Phase.END||!Boolean.getBoolean("cloud.photos"))return;
  var t=TransitionFlight.latest;if(t==null||Minecraft.m_91087_().f_91074_==null)return;
  long now=System.nanoTime();boolean record=false;
  if(burst<2&&t.north()>(burst==0?1600:4600)){
   if(start==0)start=now;
   record=now-start<6_000_000_000L;
   if(!record){burst++;start=0;}
  }
  if(!record&&fence==0)return;
  int read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING),draw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING),pack=glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING),row=glGetInteger(GL_PACK_ROW_LENGTH);
  boolean scissor=glIsEnabled(GL_SCISSOR_TEST);
  try {
   if(fbo==0)init();glBindBuffer(GL_PIXEL_PACK_BUFFER,pbo);
   if(fence!=0){
    int status=glClientWaitSync(fence,0,0);
    if(status!=GL_ALREADY_SIGNALED&&status!=GL_CONDITION_SATISFIED)return;
    BYTES.clear();glGetBufferSubData(GL_PIXEL_PACK_BUFFER,0,BYTES);byte[] bytes=new byte[W*H*4];BYTES.get(bytes);
    if(!QUEUE.offer(new CloudVideoFrame(bytes,index++,captured,north)))Files.writeString(DIR.resolve("dropped.txt"),captured+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    glDeleteSync(fence);fence=0;
   }
   if(!record||now-last<41_666_667L)return;
   var main=Minecraft.m_91087_().m_91385_();
   glDisable(GL_SCISSOR_TEST);glBindFramebuffer(GL_READ_FRAMEBUFFER,main.f_83920_);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
   glBlitFramebuffer(0,0,main.f_83915_,main.f_83916_,0,0,W,H,GL_COLOR_BUFFER_BIT,GL_LINEAR);
   glBindFramebuffer(GL_READ_FRAMEBUFFER,fbo);glPixelStorei(GL_PACK_ROW_LENGTH,0);glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,0L);
   fence=glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE,0);captured=now;north=t.north();last=now;
  }catch(Exception ex){throw new RuntimeException(ex);}finally{
   glBindFramebuffer(GL_READ_FRAMEBUFFER,read);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);glBindBuffer(GL_PIXEL_PACK_BUFFER,pack);glPixelStorei(GL_PACK_ROW_LENGTH,row);if(scissor)glEnable(GL_SCISSOR_TEST);
  }
 }
}
