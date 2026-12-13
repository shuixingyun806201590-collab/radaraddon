import java.nio.*;
import java.util.Arrays;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.system.*;
import me.jellysquid.mods.sodium.client.render.immediate.model.BakedModelEncoder;
import me.jellysquid.mods.sodium.client.model.quad.ModelQuadView;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatDescription;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import com.yourname.radaraddon.client.perf.FrozenVertices;
class Bench implements VertexBufferWriter {
 static final int size=Integer.getInteger("quads",2048);
 static ByteBuffer direct(){return ByteBuffer.allocateDirect(144*size).order(ByteOrder.nativeOrder());}
 ByteBuffer out=direct(),scratch=direct();int pos;
 public void push(MemoryStack stack,long p,int n,VertexFormatDescription f){
  MemoryUtil.memCopy(p,MemoryUtil.memAddress(out)+pos,36*n);pos+=36*n;
 }
 record Quad(int id) implements ModelQuadView{
  public float getX(int i){return id%31+(i==0||i==3?0:1);}
  public float getY(int i){return id/31+i/2;}
  public float getZ(int i){return (id%7)*.5f;}
  public int getColor(int i){return -1;}
  public float getTexU(int i){return i*.2f;}
  public float getTexV(int i){return i*.1f;}
  public int getLight(int i){return (id%2)*0x00a000e0;}
  public int getFlags(){return 0;}
  public int getColorIndex(){return -1;}
  public TextureAtlasSprite getSprite(){return null;}
  public Direction getLightFace(){return Direction.SOUTH;}
  public int getForgeNormal(int i){return 0;}
  public int getComputedFaceNormal(){return 127<<16;}
 }
 Quad[] quads=new Quad[size];
 Bench(){for(int i=0;i<size;i++)quads[i]=new Quad(i);}
 float[] brightness={1,1,1,1}; int[] lights=new int[4];
 void old(PoseStack.Pose p,int light){
  pos=0; Arrays.fill(lights,light);
  for(var q:quads)BakedModelEncoder.writeQuadVertices(this,p,q,1f,1f,1f,1f,brightness,true,lights,655360);
 }
 FrozenVertices cache;
 void fast(PoseStack.Pose p,int light){
  pos=0;
  for(int i=0;i<size*4;i+=1024){
   cache.transform(p.m_252922_(),p.m_252943_(),light,i,1024,scratch);
   try(var stack=MemoryStack.stackPush()){push(stack,MemoryUtil.memAddress(scratch),1024,null);}
  }
 }
 void test(){
  var p=new PoseStack.Pose(new Matrix4f(),new Matrix3f());
  old(p,0);cache=new FrozenVertices(out);
  ByteBuffer ref=direct();float maxErr=0;int norm=0;
  for(int j=0;j<40;j++){
   p.m_252922_().translation(2,-3,5).rotateXYZ(j*.31f,.9f,j*.4f);
   p.m_252943_().set(p.m_252922_());
   int light=(j%16)*16+((j*3)%16)*1048576;
   old(p,light);ref.clear().put(out.duplicate());fast(p,light);
   for(int k=0;k<size*144;k+=36){
    for(int l=0;l<12;l+=4)maxErr=Math.max(maxErr,Math.abs(out.getFloat(k+l)-ref.getFloat(k+l)));
    for(int l=12;l<32;l+=4)if(out.getInt(k+l)!=ref.getInt(k+l))throw new AssertionError("attr "+l+" "+out.getInt(k+l)+" "+ref.getInt(k+l));
    for(int l=32;l<35;l++)norm=Math.max(norm,Math.abs(out.get(k+l)-ref.get(k+l)));
   }
  }
  System.out.println("positions "+maxErr+" normal "+norm);
  if(maxErr>.0001||norm>1)throw new AssertionError();
  long[][] samples=new long[2][21];
  for(int j=-10;j<21;j++)for(int k=0;k<2;k++){
   int m=(j+k+10)%2;long start=System.nanoTime();
   for(int i=0;i<100;i++){
    p.m_252922_().m30(i*.5f);
    if(m==0)old(p,i%16*16);else fast(p,i%16*16);
   }
   if(j>=0)samples[m][j]=(System.nanoTime()-start)/100;
  }
  for(long[] a:samples)Arrays.sort(a);
  System.out.println("ns per mesh "+samples[0][10]+" "+samples[1][10]+" speedup "+(double)samples[0][10]/samples[1][10]);
 }
 public static void main(String[] args){new Bench().test();}
}
