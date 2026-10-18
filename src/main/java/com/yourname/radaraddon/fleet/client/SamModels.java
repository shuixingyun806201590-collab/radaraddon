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
 private static final Map<String,List<SamNode>> MODELS=new HashMap<>();
 private SamModels(){}
 public static void reset(){MODELS.clear();}
 public static ResourceLocation texture(String id){return new ResourceLocation("radaraddon","textures/sam/"+id+".png");}
 private static List<SamNode> load(String id){
  var location=new ResourceLocation("radaraddon","sam_models/"+id+".json");
  try(Reader reader=Minecraft.getInstance().getResourceManager().openAsReader(location)){
   List<SamNode> nodes=new ArrayList<>();for(JsonElement e:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("nodes"))nodes.add(new SamNode(e.getAsJsonObject()));return nodes;
  }catch(IOException ex){throw new IllegalStateException("Cannot load "+location,ex);}
 }
 public static void raw(String id,int mask,float[] ages,PoseStack p,MultiBufferSource b,int light,int overlay){
  var out=b.getBuffer(RenderType.entityCutoutNoCull(texture(id)));
  for(SamNode node:MODELS.computeIfAbsent(id,SamModels::load))node.draw(p,out,light,overlay,mask,ages);
 }
 public static void launcher(FleetLauncherKind kind,int mask,float[] ages,PoseStack p,MultiBufferSource b,int light,int overlay){
  p.pushPose();p.translate(.5,0,.5);p.mulPose(Axis.YP.rotationDegrees(180));raw(kind.id,mask,ages,p,b,light,overlay);p.popPose();
 }
 public static void missile(FleetRound round,PoseStack p,MultiBufferSource b,int light,int overlay){
  p.pushPose();p.mulPose(Axis.XP.rotationDegrees(180));p.translate(0,-round.halfLength(),0);raw(SamCatalog.model(round),-1,null,p,b,light,overlay);p.popPose();
 }
}
