package com.yourname.radaraddon.fleet.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/** A single authored bone; immutable meshes and tracks, no per-frame JSON work. */
public final class SamNode {
 private final String name;
 private final int cell;
 private final boolean missile,seal;
 private final float[] pivot,rotation;
 private final List<float[]> quads=new ArrayList<>();
 private final boolean[] quadsFlat;
 /** Quads an inventory icon still shows (see lod); null until lod ran: draw the full list. */
 private List<float[]> iconQuads;
 private boolean[] iconQuadsFlat;
 private final List<SamNode> children=new ArrayList<>();
 private final SamTrack[] ready,launch;
 // One weapon layer per parsed soldier root. Released with the model on resource reload.
 int suitHat=-1;
 public SamNode(JsonObject j){
  name=j.get("name").getAsString();cell=j.get("cell").getAsInt();missile=name.matches("missile_\\d+");seal=name.matches("(?:cap|cover|rear_cover)_.*");pivot=vector(j.getAsJsonArray("p"));rotation=vector(j.getAsJsonArray("r"));
  ready=tracks(j.getAsJsonObject("ready"));launch=tracks(j.getAsJsonObject("launch"));
  for(JsonElement e:j.getAsJsonArray("q")){JsonArray a=e.getAsJsonArray();float[] q=new float[a.size()];for(int i=0;i<q.length;i++)q[i]=a.get(i).getAsFloat();quads.add(q);}
  quadsFlat=SamMeshVertices.precomputeFlat(quads);
  for(JsonElement e:j.getAsJsonArray("children"))children.add(new SamNode(e.getAsJsonObject()));
 }
 private static float[] vector(JsonArray a){return new float[]{a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat()};}
 private static SamTrack[] tracks(JsonObject j){return new SamTrack[]{new SamTrack(j.getAsJsonArray("p")),new SamTrack(j.getAsJsonArray("r")),new SamTrack(j.getAsJsonArray("s"))};}
 /** Largest x/y/z span of the quads below this node (model space, before animation). */
 void extent(float[] box){
  for(float[] q:quads)for(int i=0;i<32;i+=8)for(int a=0;a<3;a++){box[a]=Math.min(box[a],q[i+a]);box[a+3]=Math.max(box[a+3],q[i+a]);}
  for(SamNode child:children)child.extent(box);
 }
 /**
  * Icon level of detail (hitch 10-23: creative tab at 14-31 FPS, the PAC-3 launcher icon is 19 230 quads): an icon is ~32-48 px
  * across the model, so a quad whose longest edge is under minEdge (1/64 of the model, under a pixel) cannot show; drop it there.
  */
 void lod(float minEdge){
  List<float[]> keep=new ArrayList<>();
  for(float[] q:quads){float e=0;for(int a=0;a<4;a++){int b=(a+1)%4;float dx=q[a*8]-q[b*8],dy=q[a*8+1]-q[b*8+1],dz=q[a*8+2]-q[b*8+2];e=Math.max(e,dx*dx+dy*dy+dz*dz);}if(e>=minEdge*minEdge)keep.add(q);}
  iconQuads=keep;
  iconQuadsFlat=SamMeshVertices.precomputeFlat(keep);
  for(SamNode child:children)child.lod(minEdge);
 }
 public void draw(PoseStack p,VertexConsumer out,int light,int overlay,int mask,float[] ages){draw(p,out,light,overlay,mask,ages,false);}
 public void draw(PoseStack p,VertexConsumer out,int light,int overlay,int mask,float[] ages,boolean icon){
  draw(p,out,light,overlay,mask,ages,icon,null);
 }
 void draw(PoseStack p,VertexConsumer out,int light,int overlay,int mask,float[] ages,boolean icon,SamWorldMesh batch){
  boolean useIcon=icon&&iconQuads!=null;
  List<float[]> visible=useIcon?iconQuads:quads;
  boolean[] visibleFlat=useIcon?iconQuadsFlat:quadsFlat;
  if(visible.isEmpty()&&children.isEmpty())return;
  if(cell>=0&&missile&&(mask&(1<<cell))==0)return;
  float age=cell>=0&&ages!=null?ages[cell]:-1;
  SamTrack[] a=age>=0?launch:ready;float t=Math.max(0,age)/20;
  // Once fired, ruptured front/rear seals stay gone until reloaded.
  if(cell>=0&&(mask&(1<<cell))==0&&age<0&&seal)return;
  float sx=a[2].sample(t,0,1),sy=a[2].sample(t,1,1),sz=a[2].sample(t,2,1);
  if(Math.min(sx,Math.min(sy,sz))<.001)return;
  p.pushPose();p.translate(pivot[0]+a[0].sample(t,0,0),pivot[1]+a[0].sample(t,1,0),pivot[2]+a[0].sample(t,2,0));
  float rz=rotation[2]+a[1].sample(t,2,0),ry=rotation[1]+a[1].sample(t,1,0),rx=rotation[0]+a[1].sample(t,0,0);
  if(rz!=0)p.mulPose(Axis.ZP.rotationDegrees(rz));
  if(ry!=0)p.mulPose(Axis.YP.rotationDegrees(ry));
  if(rx!=0)p.mulPose(Axis.XP.rotationDegrees(rx));
  if(sx!=1||sy!=1||sz!=1)p.scale(sx,sy,sz);
  p.translate(-pivot[0],-pivot[1],-pivot[2]);
  var pose=p.last();
  if(batch==null || !batch.draw(visible,visibleFlat,pose,light))
   SamMeshVertices.draw(visible,visibleFlat,pose,out,light,overlay);
  for(SamNode child:children)child.draw(p,out,light,overlay,mask,ages,icon,batch);
  p.popPose();
 }
 /** SOLDIER-4A-S: this node's slot in a soldier blend array (pre-order over the model), -1 until numbered. */
 int soldierIndex=-1;
 /** Exclusive end of this subtree's pre-order range; assigned with soldierIndex. */
 private int soldierEnd=-1;
 /** SOLDIER-4A-S: numbers this node and its subtree in pre-order from next; returns the next free number. */
 int indexSoldier(int next){
  soldierIndex=next++;
  for(SamNode child:children)next=child.indexSoldier(next);
  soldierEnd=next;
  return next;
 }
 /** SOLDIER-4A-S: nodes in this subtree (this one included). */
 int soldierCount(){
  if(soldierIndex>=0 && soldierEnd>soldierIndex)return soldierEnd-soldierIndex;
  int n=1;for(SamNode child:children)n+=child.soldierCount();return n;
 }
 private static float wrapDeg(float a){float r=(a+180f)%360f;if(r<0)r+=360f;return r-180f;}
 // Axis.rotationDegrees uses a half-angle quaternion. Matrix.rotateX/Y/Z would round
 // differently. Consume each rotation in both matrices before reusing the scratch.
 private static final ThreadLocal<Quaternionf> SOLDIER_ROTATION=ThreadLocal.withInitial(Quaternionf::new);
 private static void rotateSoldier(PoseStack.Pose pose,float az,float ay,float ax){
  if(az==0&&ay==0&&ax==0)return;
  Quaternionf q=SOLDIER_ROTATION.get();
  var position=pose.pose();
  var normal=pose.normal();
  if(az!=0){q.rotationZ(az*Mth.DEG_TO_RAD);position.rotate(q);normal.rotate(q);}
  if(ay!=0){q.rotationY(ay*Mth.DEG_TO_RAD);position.rotate(q);normal.rotate(q);}
  if(ax!=0){q.rotationX(ax*Mth.DEG_TO_RAD);position.rotate(q);normal.rotate(q);}
 }
 /**
  * SOLDIER-4A-S soldier draw with a blend: the same clip sample as drawSoldier, each component taken w of the way from the
  * snapshot in from (9 floats a node at soldierIndex: position, rotation, scale; rotations by the short way) when from is given
  * and w is under 1; what is drawn goes into last. A node scaled away (blended scale under .001) is not drawn and neither is its
  * subtree, but every node's transform still goes into last. Same LOD lists as drawSoldier.
  */
 void drawSoldierBlend(PoseStack p,VertexConsumer out,int light,int overlay,float t,int level,float[] s,float[] from,float w,float[] last,boolean draw,boolean masked){
  float px=0,py=0,pz=0,rx=0,ry=0,rz=0,sx=1,sy=1,sz=1;
  if(!launch[0].empty()||!launch[1].empty()||!launch[2].empty()){
   launch[0].sample3(t,0,s);px=s[0];py=s[1];pz=s[2];
   launch[1].sample3(t,0,s);rx=s[0];ry=s[1];rz=s[2];
   launch[2].sample3(t,1,s);sx=s[0];sy=s[1];sz=s[2];
  }
  int o=soldierIndex*9;
  if(from!=null&&w<1&&o>=0&&o+9<=from.length){
   px=from[o]+(px-from[o])*w;py=from[o+1]+(py-from[o+1])*w;pz=from[o+2]+(pz-from[o+2])*w;
   rx=from[o+3]+wrapDeg(rx-from[o+3])*w;ry=from[o+4]+wrapDeg(ry-from[o+4])*w;rz=from[o+5]+wrapDeg(rz-from[o+5])*w;
   sx=from[o+6]+(sx-from[o+6])*w;sy=from[o+7]+(sy-from[o+7])*w;sz=from[o+8]+(sz-from[o+8])*w;
  }
  if(last!=null&&o>=0&&o+9<=last.length){last[o]=px;last[o+1]=py;last[o+2]=pz;last[o+3]=rx;last[o+4]=ry;last[o+5]=rz;last[o+6]=sx;last[o+7]=sy;last[o+8]=sz;}
  boolean shown=draw&&Math.min(sx,Math.min(sy,sz))>=.001;
  if(!shown){for(SamNode child:children)child.drawSoldierBlend(p,out,light,overlay,t,level,s,from,w,last,false,masked);return;}
  float az=rotation[2]+rz,ay=rotation[1]+ry,ax=rotation[0]+rx;
  boolean still=px==0&&py==0&&pz==0&&az==0&&ay==0&&ax==0&&sx==1&&sy==1&&sz==1;
  if(!still){
   p.pushPose();p.translate(pivot[0]+px,pivot[1]+py,pivot[2]+pz);
   rotateSoldier(p.last(),az,ay,ax);
   if(sx!=1||sy!=1||sz!=1)p.scale(sx,sy,sz);
   p.translate(-pivot[0],-pivot[1],-pivot[2]);
  }
  drawPart(level,masked,p.last(),out,light,overlay);
  for(SamNode child:children)child.drawSoldierBlend(p,out,light,overlay,t,level,s,from,w,last,true,masked);
  if(!still)p.popPose();
 }
 /** Soldier LOD lists (PL-016 S8): level i keeps quads whose longest edge is at least edges[i]; built once per model load. */
 private List<float[]>[] soldierQuads,maskedHat;
 private boolean[][] soldierFlat;
 private SamNode matchedBody;
 private void drawPart(int level,boolean masked,PoseStack.Pose pose,VertexConsumer out,int light,int overlay){
  var list=soldierFaces(level,masked);
  if(list.isEmpty())return;
  boolean[] flat=list==quads?quadsFlat:soldierQuads!=null&&level>=0&&level<soldierQuads.length&&list==soldierQuads[level]
          ?soldierFlat[level]:null;
  SamMeshVertices.draw(list,flat,pose,out,light,overlay);
 }
 void soldierLod(float[] edges){soldierLod(edges,null);}
 void soldierLod(float[] edges,java.util.function.UnaryOperator<List<float[]>> fit){
  soldierQuads=lods(quads,edges);
  soldierFlat=new boolean[edges.length][];
  for(int i=0;i<edges.length;i++)soldierFlat[i]=soldierQuads[i]==quads?quadsFlat:SamMeshVertices.precomputeFlat(soldierQuads[i]);
  maskedHat=fit!=null&&"hat".equals(name)?lods(fit.apply(quads),edges):null;
  for(SamNode child:children)child.soldierLod(edges,fit);
 }
 private List<float[]> soldierFaces(int level,boolean masked){
  if(masked&&"nose".equals(name))return List.of();
  var levels=masked&&maskedHat!=null?maskedHat:soldierQuads;
  return levels!=null&&level>=0&&level<levels.length?levels[level]:quads;
 }
 @SuppressWarnings("unchecked")
 private static List<float[]>[] lods(List<float[]> quads,float[] edges){
  List<float[]>[] levels=new List[edges.length];
  for(int l=0;l<edges.length;l++){
   if(edges[l]<=0){levels[l]=quads;continue;}
   List<float[]> keep=new ArrayList<>();float m2=edges[l]*edges[l];
   for(float[] q:quads){float e=0;for(int a=0;a<4;a++){int b=(a+1)%4;float dx=q[a*8]-q[b*8],dy=q[a*8+1]-q[b*8+1],dz=q[a*8+2]-q[b*8+2];e=Math.max(e,dx*dx+dy*dy+dz*dz);}if(e>=m2)keep.add(q);}
   levels[l]=keep;
  }
  return levels;
 }
 /**
  * Soldier draw (PL-016 S8 render cost; the fleet draw() above is unchanged): the launch clip at t seconds, each track sampled
  * once with a binary search, no matrix work for a node with no rotation and no animation, and the LOD level's quads. Same pose
  * as draw() with mask -1 and ages {t*20} for soldier models (no missile / seal nodes). s: scratch float[3].
  */
 void drawSoldier(PoseStack p,VertexConsumer out,int light,int overlay,float t,int level,float[] s){
  boolean anim=!launch[0].empty()||!launch[1].empty()||!launch[2].empty();
  boolean still=!anim&&rotation[0]==0&&rotation[1]==0&&rotation[2]==0;
  if(!still){
   float px=0,py=0,pz=0,rx=0,ry=0,rz=0,sx=1,sy=1,sz=1;
   if(anim){
    launch[0].sample3(t,0,s);px=s[0];py=s[1];pz=s[2];
    launch[1].sample3(t,0,s);rx=s[0];ry=s[1];rz=s[2];
    launch[2].sample3(t,1,s);sx=s[0];sy=s[1];sz=s[2];
    if(Math.min(sx,Math.min(sy,sz))<.001)return;
   }
   p.pushPose();p.translate(pivot[0]+px,pivot[1]+py,pivot[2]+pz);
   float az=rotation[2]+rz,ay=rotation[1]+ry,ax=rotation[0]+rx;
   rotateSoldier(p.last(),az,ay,ax);
   if(sx!=1||sy!=1||sz!=1)p.scale(sx,sy,sz);
   p.translate(-pivot[0],-pivot[1],-pivot[2]);
  }
  drawPart(level,false,p.last(),out,light,overlay);
  for(SamNode child:children)child.drawSoldier(p,out,light,overlay,t,level,s);
  if(!still)p.popPose();
 }

 /** SOLDIER-ANIM: this node's (and its children's) launch tracks at t seconds into out (9 floats a node at soldierIndex). */
 void sampleSoldier(float t,float[] s,float[] out){
  int o=soldierIndex*9;
  if(o>=0&&o+9<=out.length){
   float px=0,py=0,pz=0,rx=0,ry=0,rz=0,sx=1,sy=1,sz=1;
   if(!launch[0].empty()||!launch[1].empty()||!launch[2].empty()){
    launch[0].sample3(t,0,s);px=s[0];py=s[1];pz=s[2];
    launch[1].sample3(t,0,s);rx=s[0];ry=s[1];rz=s[2];
    launch[2].sample3(t,1,s);sx=s[0];sy=s[1];sz=s[2];
   }
   out[o]=px;out[o+1]=py;out[o+2]=pz;out[o+3]=rx;out[o+4]=ry;out[o+5]=rz;out[o+6]=sx;out[o+7]=sy;out[o+8]=sz;
  }
  for(int i=0;i<children.size();i++)children.get(i).sampleSoldier(t,s,out);
 }
 /** SOLDIER-ANIM: draws with the given track values (9 floats a node at soldierIndex) on the rest; same transform as drawSoldier. */
 boolean sameSkeleton(SamNode other){
  if(other==matchedBody)return true;
  if(!name.equals(other.name)||children.size()!=other.children.size())return false;
  for(int i=0;i<children.size();i++)if(!children.get(i).sameSkeleton(other.children.get(i)))return false;
  matchedBody=other;
  return true;
 }
 void drawSoldierArray(PoseStack p,VertexConsumer out,int light,int overlay,int level,float[] v){
  drawSoldierArray(p,out,light,overlay,level,v,this,0);
 }
 // The second material may invalidate the first consumer. Save just its attachment transforms.
 static final class Attachments {
  private static final class Part {
   SamNode node;
   final PoseStack.Pose pose=new PoseStack().last();
  }
  private final List<Part> parts=new ArrayList<>();
  int root,count;
  void keep(SamNode node,PoseStack.Pose pose){
   if(count==parts.size())parts.add(new Part());
   Part part=parts.get(count++);
   part.node=node;
   part.pose.pose().set(pose.pose());
   part.pose.normal().set(pose.normal());
  }
  void draw(int level,boolean masked,VertexConsumer out,int light,int overlay){
   for(int i=0;i<count;i++){
    Part part=parts.get(i);
    part.node.drawPart(level,masked,part.pose,out,light,overlay);
   }
  }
  void clear(){
   for(int i=0;i<count;i++)parts.get(i).node=null;
   root=count=0;
  }
 }
 // Always transform on the source skeleton. The optional second tree supplies only the visible faces.
 void drawSoldierArray(PoseStack p,VertexConsumer out,int light,int overlay,int level,float[] v,SamNode mesh,int from){
  drawSoldierArray(p,out,light,overlay,level,v,mesh,from,false);
 }
 void drawSoldierArray(PoseStack p,VertexConsumer out,int light,int overlay,int level,float[] v,SamNode mesh,int from,boolean masked){
  drawSoldierArray(p,out,light,overlay,level,v,mesh,from,masked,null,false,null);
 }
 void drawSoldierArray(PoseStack p,VertexConsumer out,int light,int overlay,int level,float[] v,SamNode mesh,int from,boolean masked,
                       SamSoldierSuit suit,boolean specialist,Attachments items){
  // The original head and nose keep their own atlas and pivot underneath the new hat.
  boolean originalFace=from>0&&("head".equals(name)||"nose".equals(name));
  if(soldierEnd<=from&&!originalFace&&children.isEmpty())return;
  int o=soldierIndex*9;
  float px=0,py=0,pz=0,rx=0,ry=0,rz=0,sx=1,sy=1,sz=1;
  if(o>=0&&o+9<=v.length){px=v[o];py=v[o+1];pz=v[o+2];rx=v[o+3];ry=v[o+4];rz=v[o+5];sx=v[o+6];sy=v[o+7];sz=v[o+8];}
  if(Math.min(sx,Math.min(sy,sz))<.001)return;
  float az=rotation[2]+rz,ay=rotation[1]+ry,ax=rotation[0]+rx;
  boolean still=px==0&&py==0&&pz==0&&az==0&&ay==0&&ax==0&&sx==1&&sy==1&&sz==1;
  if(!still){
   p.pushPose();p.translate(pivot[0]+px,pivot[1]+py,pivot[2]+pz);
   rotateSoldier(p.last(),az,ay,ax);
   if(sx!=1||sy!=1||sz!=1)p.scale(sx,sy,sz);
   p.translate(-pivot[0],-pivot[1],-pivot[2]);
  }
  if(suit!=null&&from==0){
   suit.draw(name,children.isEmpty(),specialist,masked,level,p.last(),out,light,overlay);
  }else if(soldierIndex>=from||originalFace){
   mesh.drawPart(level,masked,p.last(),out,light,overlay);
  }
  if(items!=null && (soldierIndex>=items.root || "head".equals(name)||"nose".equals(name))
          && !soldierFaces(level,masked).isEmpty())items.keep(this,p.last());
  for(int i=0;i<children.size();i++)children.get(i).drawSoldierArray(p,out,light,overlay,level,v,mesh.children.get(i),from,masked,suit,specialist,items);
  if(!still)p.popPose();
 }
 /** SOLDIER-ANIM: this node and its children are the spine's subtree (the upper layer); marks by soldierIndex. */
 void markSoldier(String top,boolean inside,boolean[] upper){
  boolean in=inside||name.equals(top);
  if(soldierIndex>=0&&soldierIndex<upper.length)upper[soldierIndex]=in;
  for(SamNode child:children)child.markSoldier(top,in,upper);
 }
 /** SOLDIER-ANIM2: this node's (and its children's) rest rotation (degrees x, y, z) into out (3 floats a node at soldierIndex). */
 void restSoldier(float[] out){
  int o=soldierIndex*3;
  if(o>=0&&o+3<=out.length){out[o]=rotation[0];out[o+1]=rotation[1];out[o+2]=rotation[2];}
  for(SamNode child:children)child.restSoldier(out);
 }
 /** SOLDIER-ANIM: soldierIndex of the node with this name, or -1. */
 int findSoldier(String n){
  if(name.equals(n))return soldierIndex;
  for(SamNode child:children){int f=child.findSoldier(n);if(f>=0)return f;}
  return -1;
 }
 /** Apply only the path to one attachment bone, using the very same final values as drawSoldierArray.
  * The caller owns a push/pop pair: a hidden descendant can return false after ancestors were applied.
  * No clip resampling, shared transform mutation or per-frame node/array allocation.
  */
 boolean attachSoldier(int target,float[] v,PoseStack p){
  if(target<soldierIndex||target>=soldierEnd)return false;
  int o=soldierIndex*9;
  if(o<0||o+9>v.length)return false;
  float sx=v[o+6],sy=v[o+7],sz=v[o+8];
  if(Math.min(sx,Math.min(sy,sz))<.001)return false;
  float px=v[o],py=v[o+1],pz=v[o+2];
  float ax=rotation[0]+v[o+3],ay=rotation[1]+v[o+4],az=rotation[2]+v[o+5];
  if(px!=0||py!=0||pz!=0||ax!=0||ay!=0||az!=0||sx!=1||sy!=1||sz!=1){
   p.translate(pivot[0]+px,pivot[1]+py,pivot[2]+pz);
   rotateSoldier(p.last(),az,ay,ax);
   if(sx!=1||sy!=1||sz!=1)p.scale(sx,sy,sz);
   p.translate(-pivot[0],-pivot[1],-pivot[2]);
  }
  if(soldierIndex==target)return true;
  for(SamNode child:children)if(target>=child.soldierIndex&&target<child.soldierEnd)return child.attachSoldier(target,v,p);
  return false;
 }
}
