package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.world.entity.Entity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.function.Consumer;
public final class FleetModels {
 private static final EnumMap<FleetVisual,FleetBakedModel> MODELS=new EnumMap<>(FleetVisual.class);
 public static void reset(){MODELS.clear();FleetPayloadMesh.reset();SamModels.reset();}
 public static void draw(FleetVisual v,PoseStack p,MultiBufferSource b,int light,int overlay,Consumer<ModelPart> pose){
  FleetBakedModel baked=prepare(v);
  if(pose!=null)pose.accept(baked.root());
  baked.model().renderToBuffer(p,b.getBuffer(RenderType.entityCutoutNoCull(v.texture)),light,overlay,1,1,1,1);
 }
 static FleetBakedModel prepare(FleetVisual v){
  FleetBakedModel baked=MODELS.computeIfAbsent(v,k->{
   EntityModel<Entity> m=k.factory.apply(Minecraft.getInstance().getEntityModels().bakeLayer(k.layer));
   ModelPart root=((FleetGeometry)m).fleetRoot();return new FleetBakedModel(m,root,root.getAllParts().toList());
  });
  ModelPart root=baked.root();
  for(ModelPart part:baked.parts()){part.resetPose();part.xScale=part.yScale=part.zScale=1;part.visible=true;}
  FleetSuspensionPose.apply(v,root);
  FleetHousingPose.apply(v,root);
  return baked;
 }
 private static void hinge(ModelPart part,org.joml.Quaternionf q,org.joml.Vector3f pivot){
  FleetHingePose a=FleetHingePose.around(q,pivot);part.x=a.x();part.y=a.y();part.z=a.z();part.xRot=a.xRot();part.yRot=a.yRot();part.zRot=a.zRot();
 }
 private static void spikeCap(ModelPart root,String name,float open){
  if(root.hasChild(name))hinge(root.getChild(name),new org.joml.Quaternionf().rotationX((float)Math.toRadians(110)*open),new org.joml.Vector3f(0,-26.8f,-4.27f));
 }
 public static FleetVisual missile(FleetRound r){return switch(r){case HARPOON->FleetVisual.HARPOON;case SPIKE->FleetVisual.SPIKE;case ONIKS->FleetVisual.ONIKS;case TERMIT->FleetVisual.TERMIT;case ESSM->FleetVisual.ESSM;case SM6->FleetVisual.SM6;case MK62->FleetVisual.MK62;case KH38MT->FleetVisual.KH38MT;case LD10->FleetVisual.LD10;case KH58->FleetVisual.KH58;case KH31P->FleetVisual.KH31P;case AIM54->FleetVisual.AIM54;case AIM260->FleetVisual.AIM260;case R37M->FleetVisual.R37M;default->throw new IllegalArgumentException("Use SAM mesh renderer: "+r);};}
 public static void missile(FleetRound r,float age,PoseStack p,MultiBufferSource b,int light,int overlay){
  missile(r,age,0,p,b,light,overlay);
 }
 /** Only the campaign renderer supplies its own immediate source here. */
 public static void campaignRound(FleetRound r,float age,PoseStack p,MultiBufferSource.BufferSource owned,int light,int overlay){
  if(r.sam()){
   p.pushPose();
   try{
    p.mulPose(Axis.XP.rotationDegrees(180));p.translate(0,-r.halfLength(),0);
    SamModels.rigid(SamCatalog.model(r),p,owned,light,overlay,true);
   }finally{p.popPose();}
  }else missile(r,age,p,owned,light,overlay);
 }
 public static void missile(FleetRound r,float age,int detached,PoseStack p,MultiBufferSource b,int light,int overlay){
  if(r.sam()){SamModels.missile(r,p,b,light,overlay);return;}
  if(r==FleetRound.S25O){SamModels.raw(r.id,1,new float[]{age},p,b,light,overlay);return;}
  if(r==FleetRound.SEA_SPARROW){SamModels.raw(r.id,-1,null,p,b,light,overlay);return;} // ART-INT-1 RIM-7 art mesh
  if(r.meshModel()){SamModels.raw(r.id,-1,null,p,b,light,overlay);return;}
  draw(missile(r),p,b,light,overlay,root->{
   if(r==FleetRound.SM6)root.getChild("booster").visible=(detached&FleetStageRules.BOOSTER)==0;
   if(r==FleetRound.TERMIT){
    for(String n:new String[]{"booster","booster_outlet","booster_mounts"})if(root.hasChild(n))root.getChild(n).visible=(detached&FleetStageRules.BOOSTER)==0;
   }
   if(r==FleetRound.ONIKS&&root.hasChild("launch_head"))root.getChild("launch_head").visible=(detached&FleetStageRules.HEAD)==0;
   if(r==FleetRound.HARPOON){
    float drop=Math.max(0,age-r.boost);for(String n:new String[]{"booster","booster_outlet","booster_mounts"})if(root.hasChild(n)){
     var part=root.getChild(n);part.visible=drop<20;part.y+=drop*1.8f;part.z-=drop*drop*.035f;
    }
   }
   if(r==FleetRound.SPIKE||r==FleetRound.ONIKS){
    float open=Math.max(0,Math.min(1,(age-(r==FleetRound.SPIKE?2:8))/12f));
    for(int i=1;i<=4;i++)for(String prefix:new String[]{"main_wing_","tail_fin_"})if(root.hasChild(prefix+i)){
     var wing=root.getChild(prefix+i);
     // Art deployment: fold each radial wing towards the missile axis, with its own quadrant.
     double angle=Math.toRadians((r==FleetRound.SPIKE?45:0)+(i-1)*90);
     org.joml.Quaternionf roll=new org.joml.Quaternionf().rotationY((float)angle);
     org.joml.Quaternionf fold;
     if(r==FleetRound.SPIKE){
      fold=new org.joml.Quaternionf().rotationAxis((1-open)*(float)Math.toRadians(120),new org.joml.Vector3f(-1,1,-1).normalize());
      boolean tail=prefix.startsWith("tail");
      var t=new org.joml.Vector3f(tail?2.95f:3.28f,tail?22.7f:9.35f,tail?20f:6.225f).rotate(roll).mul(1-open);
      wing.x=t.x;wing.y=t.y;wing.z=t.z;
     }else {
      fold=new org.joml.Quaternionf().rotationY((1-open)*(float)Math.toRadians(90));
      var pivot=new org.joml.Vector3f(3.35f,0,0).rotate(roll);
      var q=new org.joml.Quaternionf(roll).mul(fold).mul(new org.joml.Quaternionf(roll).conjugate());
      hinge(wing,q,pivot);continue;
     }
     var q=new org.joml.Quaternionf(roll).mul(fold).mul(new org.joml.Quaternionf(roll).conjugate());
     var e=q.getEulerAnglesZYX(new org.joml.Vector3f());wing.xRot=e.x;wing.yRot=e.y;wing.zRot=e.z;
    }
   }
  });
 }
 public static void launcher(FleetLauncherKind k,int mask,float[] hatch,int capGone,PoseStack p,MultiBufferSource b,int light,int overlay){
  launcher(k,mask,hatch,capGone,p,b,light,overlay,false);
 }
 static void launcher(FleetLauncherKind k,int mask,float[] hatch,int capGone,PoseStack p,MultiBufferSource b,int light,int overlay,boolean world){
  if(k.sam()){SamModels.launcher(k,mask,null,p,b,light,overlay);return;}
  FleetVisualFit fit=FleetVisualFit.of(k);
  p.pushPose();p.translate(fit.tx(),fit.ty(),fit.tz());p.scale(fit.x(),fit.y(),fit.z());
  authoredLauncher(k,mask,hatch,capGone,p,b,light,overlay,world);p.popPose();
 }
 /** Keep ammunition at its flight scale while the housing and cell spacing fill the footprint. */
 public static void payload(FleetLauncherKind k,FleetVisual v,PoseStack p,MultiBufferSource b,int light,int overlay){
  FleetVisualFit fit=FleetVisualFit.of(k);float axis=k.vertical()?fit.y():fit.z();
  p.pushPose();p.translate(0,-k.round.halfLength()*(1-1/axis),0);
  p.scale(1/fit.x(),1/axis,1/(k.vertical()?fit.z():fit.y()));
  draw(v,p,b,light,overlay,null);p.popPose();
 }
 /**
  * Free-mesh racks (art/kh35u, art/kh32, art/vikhr): the ordinary rack block, then the mesh in the contract frame
  * (0.5-oz, y, 0.5+ox) = translate * YP(180) * XP(-90) applied to the runtime frame (nose -Y, dorsal +Z).
  * APU-6 tubes hang from the rack origin (y-.5); fired cells hide their missile and both tube covers (ages=null).
  */
 private static void meshRack(FleetLauncherKind k,int mask,PoseStack p,MultiBufferSource b,int light,int overlay,boolean world){
  Minecraft.getInstance().getBlockRenderer().renderSingleBlock(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState(),p,b,light,overlay);
  boolean apu6=k==FleetLauncherKind.VIKHR_APU6;
  if(k==FleetLauncherKind.O25){
   p.pushPose();p.translate(.5,.29,.5);p.mulPose(Axis.YP.rotationDegrees(180));p.mulPose(Axis.XP.rotationDegrees(-90));
   SamModels.raw("o25_tube",-1,null,p,b,light,overlay);
   if(mask!=0)SamModels.raw("s25o_folded",-1,null,p,b,light,overlay);p.popPose();return;
  }
  if(!apu6&&mask==0)return;
  p.pushPose();p.translate(.5,apu6?-.5:FleetMountPose.center(k.round),.5);
  p.mulPose(Axis.YP.rotationDegrees(180));p.mulPose(Axis.XP.rotationDegrees(-90));
  if(world&&!apu6)SamModels.rigid(k.round.id,p,b,light,overlay,false);
  else SamModels.raw(apu6?k.id:k.round.id,apu6?mask:-1,null,p,b,light,overlay);
  p.popPose();
 }
 private static void authoredLauncher(FleetLauncherKind k,int mask,float[] hatch,int capGone,PoseStack p,MultiBufferSource b,int light,int overlay,boolean world){
  if(k.mk41()||k==FleetLauncherKind.SM6_TUBE){NavalLauncherVisual.draw(k,mask,hatch,p,b,light,overlay);return;}
  if(k==FleetLauncherKind.SEA_SPARROW_QUAD){
   // Art mesh already in this frame; lid track runs t 0..1 = hatch 0..1 (ages are seconds * 20).
   float[] ages=new float[k.cells];for(int i=0;i<ages.length;i++)ages[i]=hatch==null?0:hatch[i]*20;
   SamModels.raw(k.id,mask,ages,p,b,light,overlay);return;
  }
  if(k.round.meshModel()){meshRack(k,mask,p,b,light,overlay,world);return;}
  if(k.standardRack()){
   Minecraft.getInstance().getBlockRenderer().renderSingleBlock(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState(),p,b,light,overlay);
   if(mask!=0){p.pushPose();p.translate(.5,FleetMountPose.center(k.round),.5);p.mulPose(Axis.XP.rotationDegrees(-90));if(k.round.authoredModel())p.mulPose(Axis.ZP.rotationDegrees(Kh38Mount.MODEL_Z_ROTATION));else if(k.round!=FleetRound.MK62)p.scale(1,-1,1);if(k.round==FleetRound.MK62)p.scale(1.25f,1.25f,1.25f);
    FleetVisual mounted=missile(k.round);
    if(!world || (!k.round.authoredModel() && k.round!=FleetRound.MK62) || !FleetPayloadMesh.draw(mounted,p,b,light,overlay))draw(mounted,p,b,light,overlay,null);
    p.popPose();}return;
  }
  p.pushPose();
  double height=switch(k){case SPIKE_BOX->.1794114;case SPIKE_TWIN->.3314839;case ONIKS_TUBE->4.51;case ONIKS_TWIN->4.9;case TERMIT_RACK,TERMIT_BOX->0;default->.5;};
  p.translate(k==FleetLauncherKind.VLS?0:.5,height,k==FleetLauncherKind.VLS?0:.5);
  if(!k.vertical())p.mulPose(Axis.XP.rotationDegrees(-90));
  p.scale(1,-1,1);
  FleetVisual visual=switch(k){case SPIKE_BOX->FleetVisual.SPIKE_BOX;case SPIKE_TWIN->FleetVisual.SPIKE_TWIN;case ONIKS_TUBE->FleetVisual.ONIKS_TUBE;case ONIKS_TWIN->FleetVisual.ONIKS_TWIN;case VLS->FleetVisual.VLS;case TERMIT_RACK->mask==0?FleetVisual.TERMIT_RACK:FleetVisual.TERMIT_LOADED;case TERMIT_BOX->FleetVisual.TERMIT_BOX;default->FleetVisual.HARPOON;};
  draw(visual,p,b,light,overlay,root->{
   if(k==FleetLauncherKind.VLS){for(int i=0;i<8;i++)root.getChild("hatch_"+(i+1)).xRot=(i<4?1:-1)*(float)Math.toRadians(100)*hatch[i];}
   else if(k==FleetLauncherKind.TERMIT_BOX){root.getChild("front_door").xRot-=hatch[0]*(float)Math.toRadians(105);root.getChild("rear_door").xRot+=hatch[0]*(float)Math.toRadians(85);}
   else if(k==FleetLauncherKind.SPIKE_BOX)spikeCap(root,"front_cap",hatch[0]);
   else if(k==FleetLauncherKind.SPIKE_TWIN){spikeCap(root,"left_front_cap",hatch[0]);spikeCap(root,"right_front_cap",hatch[1]);}
   else if(k==FleetLauncherKind.ONIKS_TWIN){root.getChild("left_front_cap").visible=(capGone&1)==0;root.getChild("right_front_cap").visible=(capGone&2)==0;}
   else if(k==FleetLauncherKind.ONIKS_TUBE)root.getChild("front_cap").visible=(capGone&1)==0;
  });
  if(k==FleetLauncherKind.ONIKS_TUBE||k==FleetLauncherKind.ONIKS_TWIN){for(int i=0;i<k.cells;i++)if((mask&(1<<i))!=0){
   p.pushPose();if(k.cells==2)p.translate(i==0?-.65:.65,0,0);payload(k,FleetVisual.ONIKS_STOWED,p,b,light,overlay);p.popPose();
  }}
  if(k==FleetLauncherKind.VLS){for(int i=0;i<8;i++)if((mask&(1<<i))!=0&&hatch[i]>0){
   var fit=FleetVisualFit.of(k);p.pushPose();
   p.translate(FleetOniksGeometry.cellX(i),FleetOniksGeometry.stowedDrop(),FleetOniksGeometry.cellZ(i));
   p.scale(1/fit.x(),1/fit.y(),1/fit.z());
   draw(FleetVisual.ONIKS_STOWED,p,b,light,overlay,null);p.popPose();
  }}
  if(k==FleetLauncherKind.SPIKE_BOX||k==FleetLauncherKind.SPIKE_TWIN){for(int i=0;i<k.cells;i++)if((mask&(1<<i))!=0&&hatch[i]>0){p.pushPose();if(k.cells==2)p.translate(i==0?-.192:.192,0,0);payload(k,FleetVisual.SPIKE_STOWED,p,b,light,overlay);p.popPose();}}
  if(k==FleetLauncherKind.TERMIT_BOX&&mask!=0){p.pushPose();p.translate(0,0,2);p.mulPose(Axis.XP.rotationDegrees(-11.5f));draw(FleetVisual.TERMIT,p,b,light,overlay,null);p.popPose();}
  p.popPose();
 }
}
