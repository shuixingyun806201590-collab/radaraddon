package com.yourname.radaraddon.fleet.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import java.io.*;
import java.util.*;

public final class SamModels {
 private static final Map<String,List<SamNode>> MODELS=new java.util.concurrent.ConcurrentHashMap<>();
 /** Models being parsed off the render thread (21 MB of JSON; hitch 10-23: a 780 ms frame on the first creative-tab open). */
 private static final Map<String,java.util.concurrent.CompletableFuture<List<SamNode>>> LOADING=new java.util.concurrent.ConcurrentHashMap<>();
 /** Set by FleetItemRenderer while it draws an inventory icon (render thread only). */
 static boolean icon;
 /** Set when an icon draw skipped a model still parsing: the icon cache does not keep that blank cell. */
 static boolean missed;
 private SamModels(){}
 /**
  * True when the pose's origin is farther than dist blocks from the camera (the render pose is camera-relative, ship transforms
  * included). Far away the icon mesh (quads under 1/64 of the model dropped) is drawn instead of every authored quad.
  */
 static boolean far(PoseStack p,double dist){
  int pressure = com.yourname.radaraddon.world.FlightFramePressure.local();
  dist *= pressure == 2 ? .5 : pressure == 1 ? .75 : 1;
  var pose = p.last().pose();
  float x = pose.m30(), y = pose.m31(), z = pose.m32();
  return x*x + y*y + z*z > dist*dist;
 }
 /** Distance LOD check with hysteresis and no per-frame pressure jitter to prevent popping at handoff edges. */
 static boolean farHysteresis(PoseStack p,boolean wasFar,double nearDist,double farDist){
  var pose = p.last().pose();
  float x = pose.m30(), y = pose.m31(), z = pose.m32();
  double limit = wasFar ? nearDist : farDist;
  return x*x + y*y + z*z > limit*limit;
 }
 /** Draw with the icon mesh while set (render thread only); FleetLauncherRenderer / FleetMissileRenderer set it by distance. */
 static void lod(boolean on){icon=on;}
 public static void reset(){MODELS.clear();LOADING.clear();SOLDIER_LOD.clear();SamRigidMesh.reset();SamWorldMesh.reset();}
 /** Soldier models whose LOD lists are built (render thread). */
 private static final java.util.Set<String> SOLDIER_LOD=new java.util.HashSet<>();
 // sample3 writes all three axes, and each track is copied out before drawing or recursion.
 private static final ThreadLocal<float[]> SOLDIER_SAMPLE=ThreadLocal.withInitial(()->new float[3]);
 private static void prepareSoldier(String id,List<SamNode> model,float[] edges){
  if(!SOLDIER_LOD.add(id))return;
  boolean helmet=id.startsWith("dress_")||id.startsWith("soldier_para_uniform");
  for(SamNode node:model)node.soldierLod(edges,helmet?SamMaskedHelmet::fit:null);
 }
 /**
  * PL-016 S8 soldiers only (the fleet raw() path is unchanged): draws a parsed model at clip tick `tick` with LOD level `level`
  * (quads whose longest edge is under edges[level] dropped; edges fixed per caller, level 0 = every quad). False when the model
  * is still parsing (its parse is started).
  */
 public static boolean rawSoldier(String id,float tick,int level,float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay){
  List<SamNode> model=MODELS.get(id);
  if(model==null){ready(id);return false;}
  prepareSoldier(id,model,edges);
  var out=b.getBuffer(RenderType.entityCutoutNoCull(texture(id)));
  float t=Math.max(0,tick)/20;float[] s=SOLDIER_SAMPLE.get();
  for(int i=0;i<model.size();i++)model.get(i).drawSoldier(p,out,light,overlay,t,level,s);
  return true;
 }
 /**
  * SOLDIER-4A-S: nodes of a parsed soldier model (numbering them for blends on first use), or -1 while it is not parsed yet
  * (starts its parse, as rawSoldier does).
  */
 public static int soldierNodes(String id){
  List<SamNode> model=MODELS.get(id);
  if(model==null){ready(id);return -1;}
  if(model.isEmpty())return 0;
  if(model.get(0).soldierIndex<0){int next=0;for(SamNode n:model)next=n.indexSoldier(next);}
  int n=0;for(int i=0;i<model.size();i++)n+=model.get(i).soldierCount();
  return n;
 }
 /**
  * SOLDIER-4A-S: rawSoldier with a blend - each node w of the way from the snapshot from (9 floats a node; null or w >= 1: the
  * clip as it is); the transforms drawn go into last (sized soldierNodes(id) * 9). False while the model is still parsing.
  * The model's LOD lists and node numbers are built on first use whichever soldier path comes first.
  */
 public static boolean rawSoldierBlend(String id,float tick,float[] from,float w,float[] last,int level,float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay){
  return rawSoldierBlend(id,tick,from,w,last,level,edges,p,b,light,overlay,false);
 }
 public static boolean rawSoldierBlend(String id,float tick,float[] from,float w,float[] last,int level,float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay,boolean masked){
  List<SamNode> model=MODELS.get(id);
  if(model==null){ready(id);return false;}
  prepareSoldier(id,model,edges);
  if(!model.isEmpty()&&model.get(0).soldierIndex<0){int next=0;for(SamNode n:model)next=n.indexSoldier(next);}
  var out=b.getBuffer(RenderType.entityCutoutNoCull(texture(id)));
  float t=Math.max(0,tick)/20;float[] s=SOLDIER_SAMPLE.get();
  for(int i=0;i<model.size();i++)model.get(i).drawSoldierBlend(p,out,light,overlay,t,level,s,from,w,last,true,masked);
  return true;
 }
 /** SOLDIER-ANIM: the parsed model's launch tracks at clip tick `tick` into out (soldierNodes(id) * 9); false while parsing. */
 public static boolean sampleSoldier(String id,float tick,float[] out){
  List<SamNode> model=MODELS.get(id);
  if(model==null){ready(id);return false;}
  if(soldierNodes(id)*9>out.length)return false;
  float t=Math.max(0,tick)/20;float[] s=SOLDIER_SAMPLE.get();
  for(int i=0;i<model.size();i++)model.get(i).sampleSoldier(t,s,out);
  return true;
 }
 /** SOLDIER-ANIM: draws the model with the given track values (soldierNodes(id) * 9); false while parsing. */
 public static boolean drawSoldierRig(String id,float[] values,int level,float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay){
  return drawSoldierRig(id,values,level,edges,p,b,light,overlay,false);
 }
 public static boolean drawSoldierRig(String id,float[] values,int level,float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay,boolean masked){
  return drawSoldierRig(id,values,level,edges,p,b,light,overlay,texture(id),masked);
 }
 public static boolean drawSoldierRig(String id,float[] values,int level,float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay,ResourceLocation skin){
  return drawSoldierRig(id,values,level,edges,p,b,light,overlay,skin,false);
 }
 public static boolean drawSoldierRig(String id,float[] values,int level,float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay,ResourceLocation skin,boolean masked){
  List<SamNode> model=MODELS.get(id);
  if(model==null){ready(id);return false;}
  prepareSoldier(id,model,edges);
  if(soldierNodes(id)*9>values.length)return false;
  var out=b.getBuffer(RenderType.entityCutoutNoCull(skin));
  for(int i=0;i<model.size();i++){
   SamNode n=model.get(i);
   n.drawSoldierArray(p,out,light,overlay,level,values,n,0,masked);
  }
  return true;
 }
 private static final ThreadLocal<SamNode.Attachments> ITEMS=ThreadLocal.withInitial(SamNode.Attachments::new);
 private static void dressed(SamNode root,SamNode body,PoseStack pose,MultiBufferSource source,RenderType cloth,String id,
                             int itemRoot,int light,int overlay,int level,float[] frame,boolean masked,SamSoldierSuit suit,boolean specialist){
  var items=ITEMS.get();
  if(items.root!=0)items=new SamNode.Attachments();
  items.root=itemRoot;
  try{
   root.drawSoldierArray(pose,source.getBuffer(cloth),light,overlay,level,frame,body,0,masked,suit,specialist,items);
   items.draw(level,masked,source.getBuffer(RenderType.entityCutoutNoCull(texture(id))),light,overlay);
  }finally{items.clear();}
 }
 /** Outfit only. Use the regular drawDressed face, nose, weapon and atlas beneath the headgear. */
 public static boolean drawSuit(String id,SamSoldierSuit suit,boolean specialist,int itemRoot,float[] values,int level,
                                 float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay,boolean masked){
  List<SamNode> rig=MODELS.get(id);
  if(rig==null||rig.size()!=1||itemRoot<=0||values==null||soldierNodes(id)*9!=values.length)return false;
  prepareSoldier(id,rig,edges);
  SamNode root=rig.get(0);
  if(root.suitHat<0)root.suitHat=root.findSoldier("hat");
  if(root.suitHat<0)return false;
  dressed(root,root,p,b,suit.layer,id,itemRoot,light,overlay,level,values,masked,suit,specialist);
  if(masked||suit.visorLayer==null)return true;
  p.pushPose();
  try{
   if(root.attachSoldier(root.suitHat,values,p))
    suit.draw("visor",false,false,false,level,p.last(),b.getBuffer(suit.visorLayer),light,overlay);
  }finally{p.popPose();}
  return true;
 }
 /** Original pivots, animation tracks and held-item subtree with a replacement body mesh. */
 public static boolean drawDressed(String id,String dress,ResourceLocation skin,int itemRoot,float[] values,int level,
                                   float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay){
  return drawDressed(id,dress,skin,itemRoot,values,level,edges,p,b,light,overlay,false);
 }
 public static boolean drawDressed(String id,String dress,ResourceLocation skin,int itemRoot,float[] values,int level,
                                   float[] edges,PoseStack p,MultiBufferSource b,int light,int overlay,boolean masked){
  List<SamNode> rig=MODELS.get(id), mesh=MODELS.get(dress);
  if(mesh==null){ready(dress);return false;}
  if(rig==null||rig.size()!=1||mesh.size()!=1||itemRoot<=0||soldierNodes(id)*9>values.length)return false;
  SamNode root=rig.get(0),body=mesh.get(0);
  if(!root.sameSkeleton(body))return false;
  prepareSoldier(id,rig,edges);
  prepareSoldier(dress,mesh,edges);
  dressed(root,body,p,b,RenderType.entityCutoutNoCull(skin),id,itemRoot,light,overlay,level,values,masked,null,false);
  return true;
 }
 /** SOLDIER-ANIM: per node, whether it is under the named node (the upper layer: "spine"); null while parsing. */
 public static boolean[] soldierLayer(String id,String top){
  List<SamNode> model=MODELS.get(id);
  int n=soldierNodes(id);
  if(model==null||n<=0)return null;
  boolean[] upper=new boolean[n];
  for(SamNode node:model)node.markSoldier(top,false,upper);
  return upper;
 }
 /** SOLDIER-ANIM2: each node's rest rotation (3 floats a node, by soldierIndex); null while parsing. */
 public static float[] soldierRests(String id){
  List<SamNode> model=MODELS.get(id);
  int n=soldierNodes(id);
  if(model==null||n<=0)return null;
  float[] out=new float[n*3];
  for(SamNode node:model)node.restSoldier(out);
  return out;
 }
 /** SOLDIER-ANIM: soldierIndex of a named node, or -1 (also while parsing). */
 public static int soldierNode(String id,String name){
  List<SamNode> model=MODELS.get(id);
  if(model==null||soldierNodes(id)<=0)return -1;
  for(SamNode node:model){int f=node.findSoldier(name);if(f>=0)return f;}
  return -1;
 }
 /** Attach to the final drawn soldier skeleton. Caller must surround this call and its item draw with pushPose/popPose. */
 public static boolean attachSoldier(String id,String name,float[] values,PoseStack p){
  if(values==null)return false;
  int target=soldierNode(id,name);
  List<SamNode> model=MODELS.get(id);
  if(target<0||model==null||soldierNodes(id)*9!=values.length)return false;
  for(SamNode node:model)if(node.attachSoldier(target,values,p))return true;
  return false;
 }
 public static ResourceLocation texture(String id){return new ResourceLocation("radaraddon","textures/sam/"+id+".png");}
 private static List<SamNode> load(String id){
  var location=new ResourceLocation("radaraddon","sam_models/"+id+".json");
  try(Reader reader=Minecraft.getInstance().getResourceManager().openAsReader(location)){
   List<SamNode> nodes=new ArrayList<>();for(JsonElement e:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("nodes"))nodes.add(new SamNode(e.getAsJsonObject()));
   float[] box={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE};for(SamNode n:nodes)n.extent(box);
   float size=Math.max(box[3]-box[0],Math.max(box[4]-box[1],box[5]-box[2]));if(size>0)for(SamNode n:nodes)n.lod(size/64f);
   return nodes;
  }catch(IOException ex){throw new IllegalStateException("Cannot load "+location,ex);}
 }
 /**
  * PL-016 S8 soldiers: true once the model is parsed; otherwise starts its parse on the background executor (as icons do) and
  * returns false, so an entity renderer can skip a frame instead of parsing 1-2 MB of JSON on the render thread.
  */
 public static boolean ready(String id){
  if(MODELS.containsKey(id))return true;
  LOADING.computeIfAbsent(id,k->java.util.concurrent.CompletableFuture.supplyAsync(()->load(k),net.minecraft.Util.backgroundExecutor()).whenComplete((m,ex)->{if(m!=null)MODELS.putIfAbsent(k,m);else com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("SAM model {} failed to load: {}",k,String.valueOf(ex));}));
  return false;
 }
 public static void raw(String id,int mask,float[] ages,PoseStack p,MultiBufferSource b,int light,int overlay){
  raw(id,mask,ages,p,b,light,overlay,false);
 }
 private static void raw(String id,int mask,float[] ages,PoseStack p,MultiBufferSource b,int light,int overlay,boolean world){
  List<SamNode> model=MODELS.get(id);
  if(model==null){
   // Icons (and the icon cache's bake) wait for the background parse (blank for a moment); the world still loads on demand, as before.
   if(!icon&&!FleetIconCache.baking()){model=MODELS.computeIfAbsent(id,SamModels::load);}
   else{missed=true;LOADING.computeIfAbsent(id,k->java.util.concurrent.CompletableFuture.supplyAsync(()->load(k),net.minecraft.Util.backgroundExecutor()).whenComplete((m,ex)->{if(m!=null)MODELS.putIfAbsent(k,m);else com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("SAM model {} failed to load: {}",k,String.valueOf(ex));}));return;}
  }
  var layer=RenderType.entityCutoutNoCull(texture(id));
  var out=b.getBuffer(layer);
  var batch=world ? SamWorldMesh.begin(b,out,layer,overlay) : null;
  for(SamNode node:model)node.draw(p,out,light,overlay,mask,ages,icon,batch);
 }
 static void rigid(String id,PoseStack p,MultiBufferSource b,int light,int overlay,boolean owned){
  var model=MODELS.get(id);
  if(model!=null && SamRigidMesh.draw(id,model,p,b,light,overlay,icon,owned))return;
  raw(id,-1,null,p,b,light,overlay);
 }
 /** Same mesh drawn again with a full-bright emissive texture (as CiwsBlockEntityRenderer's glow pass): ART-INT-1 SeaRAM. */
 public static void rawGlow(String id,ResourceLocation glow,int mask,float[] ages,PoseStack p,MultiBufferSource b,int light,int overlay){
  List<SamNode> model=MODELS.get(id);if(model==null)return; // drawn once by raw() first, which loads it
  var out=b.getBuffer(RenderType.eyes(glow));
  for(SamNode node:model)node.draw(p,out,light,overlay,mask,ages,icon);
 }
 /** Bake the parked launcher in its authored local frame. No global icon flag changes. */
 public static void patriotView(String id,com.mojang.blaze3d.vertex.VertexConsumer out,boolean simplified){
  var nodes=MODELS.get(id);
  if(nodes==null)return;
  PoseStack pose=new PoseStack();
  for(SamNode node:nodes)node.draw(pose,out,0,0,-1,null,simplified);
 }
 public static void launcher(FleetLauncherKind kind,int mask,float[] ages,PoseStack p,MultiBufferSource b,int light,int overlay){
  p.pushPose();p.translate(.5,0,.5);p.mulPose(Axis.YP.rotationDegrees(180));raw(kind.id,mask,ages,p,b,light,overlay,ages!=null);p.popPose();
 }
 public static void missile(FleetRound round,PoseStack p,MultiBufferSource b,int light,int overlay){
  missile(round,p,b,light,overlay,false);
 }
 static void missile(FleetRound round,PoseStack p,MultiBufferSource b,int light,int overlay,boolean world){
  p.pushPose();p.mulPose(Axis.XP.rotationDegrees(180));p.translate(0,-round.halfLength(),0);
  raw(SamCatalog.model(round),-1,null,p,b,light,overlay,world);
  p.popPose();
 }
}
