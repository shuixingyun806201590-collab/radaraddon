package com.yourname.radaraddon.fleet.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;

/** A single authored bone; immutable meshes and tracks, no per-frame JSON work. */
public final class SamNode {
 private final String name;
 private final int cell;
 private final boolean missile,seal;
 private final float[] pivot,rotation;
 private final List<float[]> quads=new ArrayList<>();
 /** Quads an inventory icon still shows (see lod); null until lod ran: draw the full list. */
 private List<float[]> iconQuads;
 private final List<SamNode> children=new ArrayList<>();
 private final SamTrack[] ready,launch;
 public SamNode(JsonObject j){
  name=j.get("name").getAsString();cell=j.get("cell").getAsInt();missile=name.matches("missile_\\d+");seal=name.matches("(?:cap|cover|rear_cover)_.*");pivot=vector(j.getAsJsonArray("p"));rotation=vector(j.getAsJsonArray("r"));
  ready=tracks(j.getAsJsonObject("ready"));launch=tracks(j.getAsJsonObject("launch"));
  for(JsonElement e:j.getAsJsonArray("q")){JsonArray a=e.getAsJsonArray();float[] q=new float[a.size()];for(int i=0;i<q.length;i++)q[i]=a.get(i).getAsFloat();quads.add(q);}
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
  for(SamNode child:children)child.lod(minEdge);
 }
 public void draw(PoseStack p,VertexConsumer out,int light,int overlay,int mask,float[] ages){draw(p,out,light,overlay,mask,ages,false);}
 public void draw(PoseStack p,VertexConsumer out,int light,int overlay,int mask,float[] ages,boolean icon){
  if(cell>=0&&missile&&(mask&(1<<cell))==0)return;
  float age=cell>=0&&ages!=null?ages[cell]:-1;
  SamTrack[] a=age>=0?launch:ready;float t=Math.max(0,age)/20;
  // Once fired, ruptured front/rear seals stay gone until reloaded.
  if(cell>=0&&(mask&(1<<cell))==0&&age<0&&seal)return;
  float sx=a[2].sample(t,0,1),sy=a[2].sample(t,1,1),sz=a[2].sample(t,2,1);
  if(Math.min(sx,Math.min(sy,sz))<.001)return;
  p.pushPose();p.translate(pivot[0]+a[0].sample(t,0,0),pivot[1]+a[0].sample(t,1,0),pivot[2]+a[0].sample(t,2,0));
  p.mulPose(Axis.ZP.rotationDegrees(rotation[2]+a[1].sample(t,2,0)));
  p.mulPose(Axis.YP.rotationDegrees(rotation[1]+a[1].sample(t,1,0)));
  p.mulPose(Axis.XP.rotationDegrees(rotation[0]+a[1].sample(t,0,0)));
  p.scale(sx,sy,sz);p.translate(-pivot[0],-pivot[1],-pivot[2]);
  var pose=p.last();
  for(float[] q:icon&&iconQuads!=null?iconQuads:quads)for(int i=0;i<32;i+=8)out.vertex(pose.pose(),q[i],q[i+1],q[i+2]).color(1f,1f,1f,1f).uv(q[i+3],q[i+4]).overlayCoords(overlay).uv2(light).normal(pose.normal(),q[i+5],q[i+6],q[i+7]).endVertex();
  for(SamNode child:children)child.draw(p,out,light,overlay,mask,ages,icon);
  p.popPose();
 }
}
