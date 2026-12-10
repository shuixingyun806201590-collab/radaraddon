package flightperf;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.yourname.radaraddon.client.perf.GpuProbe;
import com.yourname.radaraddon.fleet.client.FleetIconCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;

/** Disposable render-thread validation. Call tick after normal render-tick START, before flight begins.
 * First call queues through genuine GuiGraphics/FleetIconCache; subsequent normal START bakes it.
 * Then raw AB-icons-off versus cached AB-icons-on render into separate 64-GUI FBO images.
 * No mocked mesh/cache/texture path; retain both PNGs and require nonempty exact RGBA matches.
 */
public final class FlightIconValidation {
 private static final String[] IDS={"zhuk_me","n011m_bars","n035_irbis","n036_byelka"};
 private static final int GUI=64,AT=24;
 private static int attempts;
 private static boolean queued,done;
 private static Field field(Class<?> c,String name)throws Exception{Field f=c.getDeclaredField(name);f.setAccessible(true);return f;}
 private static void log(Path out,String text)throws Exception{Files.writeString(out.resolve("icon-validation.txt"),text+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}

 /** Returns true only when the validation has completed successfully; throws on mismatch/unsupported/timeout. */
 public static boolean tick(Path out)throws Exception {
  RenderSystem.assertOnRenderThread();if(done)return true;attempts++;
  Minecraft mc=Minecraft.m_91087_();double guiScale=mc.m_91268_().m_85449_();int scale=(int)guiScale;
  if(scale<1||scale!=guiScale)throw new IllegalStateException("Pixel validation requires actual integral GUI scale, got "+guiScale);
  Item[] items=new Item[IDS.length];for(int i=0;i<IDS.length;i++){items[i]=ForgeRegistries.ITEMS.getValue(new ResourceLocation("radaraddon",IDS[i]));if(items[i]==null)throw new IllegalStateException("Missing item "+IDS[i]);}
  if(!queued){
   // With caching enabled this genuine render either queues a miss or draws a prior ready cell.
   for(Item item:items)try(NativeImage ignored=capture(mc,item,scale,false)){}
   queued=true;log(out,"QUEUED four actual icons scale="+scale+" via GuiGraphics; wait for normal FleetIconCache.onRenderTick");return false;
  }
  if(field(FleetIconCache.class,"failed").getBoolean(null))throw new IllegalStateException("Production icon atlas failed");
  Map<?,?> cells=(Map<?,?>)field(FleetIconCache.class,"CELL").get(null);
  boolean ready=!field(FleetIconCache.class,"dirty").getBoolean(null)&&field(FleetIconCache.class,"atlasScale").getInt(null)==scale;
  for(Item item:items)ready&=cells.get(item) instanceof Integer i&&i>=0;
  if(!ready){if(attempts>120)throw new IllegalStateException("Actual cache not ready after 120 validation frames: "+cells);return false;}
  for(int i=0;i<items.length;i++)try(NativeImage raw=capture(mc,items[i],scale,true);NativeImage cached=capture(mc,items[i],scale,false)){
   int pixels=GUI*scale,different=0,rawNonempty=0,cacheNonempty=0,outsideCell=0;int minX=pixels,minY=pixels,maxX=-1,maxY=-1;
   for(int y=0;y<pixels;y++)for(int x=0;x<pixels;x++){
    int a=raw.m_84985_(x,y),b=cached.m_84985_(x,y);if(a!=b)different++;
    if((a>>>24)!=0){rawNonempty++;minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
     // NativeImage readback is bottom-up. Convert only for checking the original 24-GUI atlas footprint.
     int guiY=pixels-1-y;if(x<(AT-4)*scale||x>=(AT+20)*scale||guiY<(AT-4)*scale||guiY>=(AT+20)*scale)outsideCell++;
    }
    if((b>>>24)!=0)cacheNonempty++;
   }
   raw.m_85066_(out.resolve("icon-"+IDS[i]+"-raw-bottom-up.png"));cached.m_85066_(out.resolve("icon-"+IDS[i]+"-cached-bottom-up.png"));
   log(out,"ICON "+IDS[i]+" scale="+scale+" differentRGBA="+different+" rawNonempty="+rawNonempty+" cachedNonempty="+cacheNonempty+" rawOutsideAtlasCell="+outsideCell+" rawBounds="+minX+","+minY+","+maxX+","+maxY);
   if(rawNonempty==0||cacheNonempty==0||different!=0||outsideCell!=0)throw new AssertionError("Icon pixel equivalence failed: "+IDS[i]+" see icon-validation.txt/PNGs");
  }
  done=true;log(out,"PASS four actual raw/cache icons, exact RGBA nonempty, wide-FBO clipping guard; GUI scale="+scale);return true;
 }

 private static NativeImage capture(Minecraft mc,Item item,int scale,boolean raw)throws Exception {
  Field abFeature=field(GpuProbe.class,"abFeature"),abOff=field(GpuProbe.class,"abOff");int oldFeature=abFeature.getInt(null);boolean oldOff=abOff.getBoolean(null);
  Matrix4f projection=new Matrix4f(RenderSystem.getProjectionMatrix());VertexSorting sorting=RenderSystem.getVertexSorting();
  float[] color=RenderSystem.getShaderColor().clone();var shader=RenderSystem.getShader();int shaderTexture=RenderSystem.getShaderTexture(0);
  Vector3f[] lights=(Vector3f[])field(RenderSystem.class,"shaderLightDirections").get(null);Vector3f light0=new Vector3f(lights[0]),light1=new Vector3f(lights[1]);
  int[] viewport=new int[4],scissorBox=new int[4];float[] clearColor=new float[4];GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX,scissorBox);GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE,clearColor);int fbo=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),readFbo=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
  boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),scissor=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),depthMask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
  int depthFunc=GL11.glGetInteger(GL11.GL_DEPTH_FUNC),srcRgb=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),dstRgb=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),srcA=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),dstA=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
  var mv=RenderSystem.getModelViewStack();TextureTarget target=null;NativeImage image=null;boolean pushed=false,success=false;
  GuiGraphics graphics=new GuiGraphics(mc,mc.m_91269_().m_110104_());graphics.m_280262_();
  try{
   abFeature.setInt(null,GpuProbe.AB_ICONS);abOff.setBoolean(null,raw);
   target=new TextureTarget(GUI*scale,GUI*scale,true,false);target.m_83931_(0,0,0,0);RenderSystem.disableScissor();target.m_83954_(false);target.m_83947_(true);
   mv.m_85836_();pushed=true;mv.m_166856_();float far=ForgeHooksClient.getGuiFarPlane();mv.m_85837_(0,0,1000F-far);RenderSystem.applyModelViewMatrix();
   RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,GUI,GUI,0,1000F,far),VertexSorting.f_276633_);Lighting.m_84931_();RenderSystem.setShaderColor(1,1,1,1);
   graphics.m_280480_(new ItemStack(item),AT,AT);graphics.m_280262_();
   image=new NativeImage(GUI*scale,GUI*scale,false);RenderSystem.bindTexture(target.m_83975_());image.m_85045_(0,false);success=true;return image;
  }finally{
   abFeature.setInt(null,oldFeature);abOff.setBoolean(null,oldOff);
   if(pushed){mv.m_85849_();RenderSystem.applyModelViewMatrix();}RenderSystem.setProjectionMatrix(projection,sorting);
   if(target!=null)target.m_83930_();GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,fbo);GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,readFbo);RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
   RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);RenderSystem.setShader(()->shader);RenderSystem.setShaderTexture(0,shaderTexture);RenderSystem.setShaderLights(light0,light1);
   if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
   RenderSystem.depthMask(depthMask);RenderSystem.depthFunc(depthFunc);RenderSystem.blendFuncSeparate(srcRgb,dstRgb,srcA,dstA);
   if(scissor)RenderSystem.enableScissor(scissorBox[0],scissorBox[1],scissorBox[2],scissorBox[3]);else RenderSystem.disableScissor();RenderSystem.clearColor(clearColor[0],clearColor[1],clearColor[2],clearColor[3]);if(!success&&image!=null)image.close();
  }
 }
}
