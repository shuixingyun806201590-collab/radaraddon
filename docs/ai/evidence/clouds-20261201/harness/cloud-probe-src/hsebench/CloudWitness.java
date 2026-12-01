package hsebench;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import org.lwjgl.opengl.GL11;
import static org.lwjgl.opengl.GL33C.*;
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class CloudWitness {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static final double[] STATIONS={1000,1800,2600,3100,3600,4200,4700,5200,5800,6500,7100,7800};
 static int station,frames;static boolean written;
 @SubscribeEvent(priority=EventPriority.LOWEST) public static void frame(TickEvent.RenderTickEvent e){
  if(e.phase!=TickEvent.Phase.END)return;
  var mc=Minecraft.m_91087_();var t=TransitionFlight.latest;
  if(t==null||mc.f_91074_==null)return;
  if(Boolean.getBoolean("cloud.photos"))mc.f_91066_.f_92062_=true;
  try{
   if(!written&&TransitionFlight.done){
    written=true;
    var cl=Class.forName("com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer");
    Files.writeString(OUT.resolve("cloud-state.txt"),"active="+cl.getMethod("active").invoke(null)+" frames="+cl.getMethod("renderedFrames").invoke(null)+" width="+mc.m_91385_().f_83915_+" height="+mc.m_91385_().f_83916_+" glError="+GL11.glGetError()+"\n");
   }
   if(!Boolean.getBoolean("cloud.photos")||station>=STATIONS.length||t.north()<STATIONS[station])return;
   if(++frames<5)return;
   Path dir=OUT.resolve("cloud-photos");Files.createDirectories(dir);
   try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(dir.resolve("s"+station+"-"+frames+".png"));}
   Files.writeString(dir.resolve("positions.txt"),station+","+frames+","+t.north()+","+t.y()+","+t.actual()+",glError="+GL11.glGetError()+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
   diagnose(dir);
   if(station==7&&frames==7)pixelProof(dir);
   if(frames>=7){station++;frames=0;}
  }catch(Exception ex){throw new RuntimeException(ex);}
 }
 static Object field(String n)throws Exception{var f=Class.forName("com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer").getDeclaredField(n);f.setAccessible(true);return f.get(null);}
 static void dumpTexture(Path file,int texture,int components)throws Exception {
  int old=glGetInteger(GL_TEXTURE_BINDING_2D);glBindTexture(GL_TEXTURE_2D,texture);
  try {
   int w=glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_WIDTH),h=glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_HEIGHT);
   var bytes=org.lwjgl.BufferUtils.createByteBuffer(w*h*components*4);
   glGetTexImage(GL_TEXTURE_2D,0,components==1?GL_DEPTH_COMPONENT:components==2?GL_RG:GL_RGBA,GL_FLOAT,bytes);
   byte[] data=new byte[bytes.capacity()];bytes.get(data);Files.write(file,data);
  }finally{glBindTexture(GL_TEXTURE_2D,old);}
 }
 static void pixelProof(Path dir)throws Exception {
  int last=1-(int)field("write");
  dumpTexture(dir.resolve("cloud.f32"),((int[])field("COLORS"))[last],4);
  dumpTexture(dir.resolve("meta.f32"),((int[])field("META"))[last],2);
  dumpTexture(dir.resolve("scene.f32"),(int)field("sceneDepth"),1);
  Class<?> far=Class.forName("com.yourname.radaraddon.dhground.client.FarFxDepth");int id=(int)far.getMethod("texture").invoke(null);
  if(id!=0)dumpTexture(dir.resolve("far.f32"),id,1);
  float[] inverse=new float[16];((org.joml.Matrix4f)field("INVERSE_PROJECTION")).get(inverse);
  Files.writeString(dir.resolve("pixel-proof.json"),"{\"width\":"+field("width")+",\"height\":"+field("height")+",\"near\":"+far.getMethod("nearPlane").invoke(null)+",\"far\":"+far.getMethod("farPlane").invoke(null)+",\"inverse\":"+Arrays.toString(inverse)+"}");
 }
 static void diagnose(Path dir)throws Exception{
  int old=glGetInteger(GL_READ_FRAMEBUFFER_BINDING),fbo=((int[])field("TARGETS"))[1-(int)field("write")];
  int w=(int)field("halfWidth"),h=(int)field("halfHeight");
  StringBuilder s=new StringBuilder(station+","+frames+" drawn="+field("drawn")+" inverseP="+field("INVERSE_PROJECTION")+" inverseV="+field("INVERSE_VIEW"));
  glBindFramebuffer(GL_READ_FRAMEBUFFER,fbo);
  try{for(int x:new int[]{w/4,w/2,w*3/4})for(int y:new int[]{h/4,h/2,h*3/4}){
   float[] rgba=new float[4],meta=new float[2];glReadBuffer(GL_COLOR_ATTACHMENT0);glReadPixels(x,y,1,1,GL_RGBA,GL_FLOAT,rgba);
   glReadBuffer(GL_COLOR_ATTACHMENT1);glReadPixels(x,y,1,1,GL_RG,GL_FLOAT,meta);
   s.append("\n").append(x).append(',').append(y).append(" rgba=").append(Arrays.toString(rgba)).append(" meta=").append(Arrays.toString(meta));
  }}finally{glReadBuffer(GL_COLOR_ATTACHMENT0);glBindFramebuffer(GL_READ_FRAMEBUFFER,old);}
  glBindFramebuffer(GL_READ_FRAMEBUFFER,(int)field("depthTarget"));
  try {for(int x:new int[]{w/4,w/2,w*3/4})for(int y:new int[]{h/4,h/2,h*3/4}){float[] z=new float[1];glReadPixels(x*2,y*2,1,1,GL_DEPTH_COMPONENT,GL_FLOAT,z);s.append("\nrawSceneDepth ").append(x).append(',').append(y).append('=').append(z[0]);}}
  finally{glBindFramebuffer(GL_READ_FRAMEBUFFER,old);}
  int au=glGetInteger(GL_ACTIVE_TEXTURE);for(int i=0;i<5;i++){glActiveTexture(GL_TEXTURE0+i);s.append(" sampler").append(i).append('=').append(glGetInteger(GL_SAMPLER_BINDING));}glActiveTexture(au);
  s.append(" glError=").append(glGetError());
  Files.writeString(dir.resolve("gpu.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
 }
}
