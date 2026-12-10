import com.yourname.radaraddon.client.bb.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import org.joml.*;
import java.util.*;
import java.util.Random;
import java.nio.*;
import java.lang.management.ManagementFactory;
import net.caffeinemc.mods.sodium.api.math.MatrixHelper;

/** Actual BB renderFaces, actual vanilla packed BufferBuilder, actual Embeddium matrix helper. */
public class BBVerticesCheck {
 static int checks;static long sink;static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 record Faces(List<BBFace> list,boolean cull) implements BBFaceContainer {public String getName(){return "fixture";}public int getColor(){return 0;}public Iterable<BBFace> getFaces(){return list;}public boolean enableCulling(){return cull;}}
 static class Capture implements VertexConsumer {
  List<String> values=new ArrayList<>();int complete,ends;
  public VertexConsumer vertex(double x,double y,double z){values.add("p"+x+","+y+","+z);return this;}public VertexConsumer color(int r,int g,int b,int a){values.add("c"+r+","+g+","+b+","+a);return this;}public VertexConsumer uv(float u,float v){values.add("uv"+u+","+v);return this;}public VertexConsumer overlayCoords(int a,int b){values.add("o"+a+","+b);return this;}public VertexConsumer uv2(int a,int b){values.add("l"+a+","+b);return this;}public VertexConsumer normal(float x,float y,float z){values.add("n"+x+","+y+","+z);return this;}public void endVertex(){values.add("end");ends++;}public void defaultColor(int a,int b,int c,int d){throw new AssertionError();}public void unsetDefaultColor(){throw new AssertionError();}
  public void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int o,int l,float nx,float ny,float nz){complete++;VertexConsumer.super.vertex(x,y,z,r,g,b,a,u,v,o,l,nx,ny,nz);}
 }
 static class EmbeddiumMatrices extends Capture {
  @Override public VertexConsumer vertex(Matrix4f m,float x,float y,float z){return vertex(MatrixHelper.transformPositionX(m,x,y,z),MatrixHelper.transformPositionY(m,x,y,z),MatrixHelper.transformPositionZ(m,x,y,z));}
  @Override public VertexConsumer normal(Matrix3f m,float x,float y,float z){return normal(MatrixHelper.transformNormalX(m,x,y,z),MatrixHelper.transformNormalY(m,x,y,z),MatrixHelper.transformNormalZ(m,x,y,z));}
 }
 static class Source implements MultiBufferSource {VertexConsumer out;List<RenderType> types=new ArrayList<>();Source(VertexConsumer o){out=o;}public VertexConsumer getBuffer(RenderType type){types.add(type);return out;}}
 static void draw(boolean old,Faces faces,PoseStack pose,MultiBufferSource out,int light,float[] color){if(old)BBModelRendererBefore.renderFaces(faces,pose,out,light,color[0],color[1],color[2],color[3]);else BBModelRenderer.renderFaces(faces,pose,out,light,color[0],color[1],color[2],color[3]);}
 static Faces faces(Random r,int count,boolean cull){List<BBFace> faces=new ArrayList<>();for(int q=0;q<count;q++){var vertices=new BBFace.BBVertex[4];for(int i=0;i<4;i++){var v=new BBFace.BBVertex();v.x=r.nextFloat()*20-10;v.y=r.nextFloat()*20-10;v.z=r.nextFloat()*20-10;v.nx=r.nextFloat()*6-3;v.ny=r.nextFloat()*6-3;v.nz=r.nextFloat()*6-3;v.u=r.nextFloat()*2;v.v=r.nextFloat()*2;vertices[i]=v;}var face=new BBFace(vertices);if(q%5!=4)face.texture=BBTexture.MISSING;faces.add(face);}return new Faces(faces,cull);}
 static byte[] packed(boolean old,Faces faces,PoseStack pose,int light,float[] color){var b=new BufferBuilder(4096);b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);draw(old,faces,pose,t->b,light,color);var rendered=b.end();ByteBuffer data=rendered.vertexBuffer();byte[] out=new byte[data.remaining()];data.get(out);rendered.release();return out;}
 static void exact(){Random r=new Random(63011);int matrixDifferent=0;for(int n=0;n<250;n++){
  var pose=new PoseStack();pose.translate(r.nextDouble()*60000-30000,r.nextDouble()*400-100,r.nextDouble()*60000-30000);pose.mulPose(new Quaternionf().rotationXYZ(r.nextFloat()*6,r.nextFloat()*6,r.nextFloat()*6));pose.scale(n%2==0?-1:1,.02f+r.nextFloat()*4,.02f+r.nextFloat()*4);
  if(n%17==0)pose.last().pose().m03(.03f).m13(.01f); // actual default matrix API also supports nonaffine positions
  var f=faces(r,n%13,n%2==0);float[] color={r.nextFloat()*1.4f-.2f,r.nextFloat(),r.nextFloat(),n%11==0?0:r.nextFloat()};int light=r.nextInt();
  var a=new Capture();var b=new Capture();var sa=new Source(a);var sb=new Source(b);draw(true,f,pose,sa,light,color);draw(false,f,pose,sb,light,color);
  check(a.values.equals(b.values),"default MC every attribute/order exact sample "+n);check(sa.types.equals(sb.types),"texture/cull source request order exact");check(b.complete==a.ends&&b.ends==a.ends,"full consumer calls preserve one endVertex each");
  check(Arrays.equals(packed(true,f,pose,light,color),packed(false,f,pose,light,color)),"actual BufferBuilder packed NEW_ENTITY bytes exact including nonunit normal/alpha "+n);
  var oldEmb=new EmbeddiumMatrices();draw(true,f,pose,new Source(oldEmb),light,color);if(!oldEmb.values.equals(b.values))matrixDifferent++;
  var c1=new Capture();var c2=new Capture();draw(false,f,pose,new Source(VertexMultiConsumer.create(c1,c2)),light,color);check(c1.values.equals(a.values)&&c2.values.equals(a.values),"actual multiplexer wrapper preserves both consumers and endVertex");
 }
 check(matrixDifferent==0,"actual installed Embeddium matrix helper output differs in "+matrixDifferent+" samples");System.out.println("BB_EXACT 250 random matrices + colors + light, null-texture/empty/cull/order, actual packed BufferBuilder and actual VertexMultiConsumer; EmbeddiumMatrixDifferences="+matrixDifferent);
 }
 static final com.sun.management.ThreadMXBean MX=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
 static long[] measure(boolean old,Faces faces,PoseStack pose,int repeats){BufferBuilder buffer=new BufferBuilder(2*1024*1024);MultiBufferSource source=t->buffer;float[] color={.37f,.65f,.9f,.71f};long tid=Thread.currentThread().getId(),cpu=MX.getCurrentThreadCpuTime(),allocated=MX.getThreadAllocatedBytes(tid),hash=0;for(int i=0;i<repeats;i++){buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);draw(old,faces,pose,source,15728880,color);var rendered=buffer.end();ByteBuffer bytes=rendered.vertexBuffer();hash+=bytes.remaining();for(int p=0;p<bytes.remaining();p+=128)hash=hash*31+bytes.get(p);rendered.release();}sink=hash;return new long[]{MX.getCurrentThreadCpuTime()-cpu,MX.getThreadAllocatedBytes(tid)-allocated,hash};}
 static void bench(){MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);var faces=faces(new Random(22),2000,false);var pose=new PoseStack();pose.mulPose(new Quaternionf().rotationXYZ(.7f,1.2f,.2f));pose.scale(-1,.7f,1.3f);for(int i=0;i<3;i++){measure(true,faces,pose,100);measure(false,faces,pose,100);}for(int i=0;i<3;i++){long[] a,b;if(i%2==0){a=measure(true,faces,pose,300);b=measure(false,faces,pose,300);}else{b=measure(false,faces,pose,300);a=measure(true,faces,pose,300);}check(a[2]==b[2],"real packed buffer benchmark checksum");System.out.printf(Locale.ROOT,"BB_BENCH actualVanillaBufferBuilder round=%d faces=1600 repeats=300 oldCPUms=%.3f newCPUms=%.3f oldBytes=%d newBytes=%d%n",i,a[0]/1e6,b[0]/1e6,a[1],b[1]);}}
 public static void main(String[] args){net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();exact();bench();System.out.println("PASS BB checks="+checks+"; standalone real MC buffer serialization; no full-pack render/FPS claim");}
}
