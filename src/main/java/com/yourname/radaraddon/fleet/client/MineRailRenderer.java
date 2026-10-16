package com.yourname.radaraddon.fleet.client;
import com.yourname.radaraddon.fleet.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
/** The 1.5-unit editable module is uniformly fitted to a one-block grid. */
public final class MineRailRenderer implements BlockEntityRenderer<MineRailBlockEntity> {
 public static final float SCALE=2f/3;
 public MineRailRenderer(BlockEntityRendererProvider.Context c){}
 public static FleetVisual visual(MineRailKind k){return switch(k){case REAR->FleetVisual.MINE_RAIL_REAR;case EXTENSION->FleetVisual.MINE_RAIL_EXTENSION;case RELEASE->FleetVisual.MINE_RAIL_RELEASE;};}
 public static void draw(MineRailKind kind,float age,boolean loaded,PoseStack p,MultiBufferSource b,int light,int overlay){
  p.pushPose();p.mulPose(Axis.XP.rotationDegrees(180));p.scale(SCALE,SCALE,SCALE);
  FleetModels.draw(visual(kind),p,b,light,overlay,root->{
   if(kind==MineRailKind.RELEASE&&root.hasChild("stop_gate")){
    var part=root.getChild("stop_gate");var pivot=new org.joml.Vector3f(-.58f*16,-.455f*16,.61f*16);
    var pose=FleetHingePose.around(new org.joml.Quaternionf().rotationZ(-(float)Math.PI/2*MineRailRules.gate(age)),pivot);
    part.x=pose.x();part.y=pose.y();part.z=pose.z();part.xRot=pose.xRot();part.yRot=pose.yRot();part.zRot=pose.zRot();
   }
  });p.popPose();
  if(loaded){
   float advance=age<0?0:kind==MineRailKind.RELEASE?MineRailRules.departure(age):MineRailRules.advance(age);
   cart(advance,p,b,light,overlay);
  }
 }
 private static void cart(float advance,PoseStack p,MultiBufferSource b,int light,int overlay){
  p.pushPose();p.translate(0,.28*SCALE,-advance);p.mulPose(Axis.XP.rotationDegrees(180));p.scale(SCALE,SCALE,SCALE);
  FleetModels.draw(FleetVisual.MINE_CART,p,b,light,overlay,MineVisuals::loadedCart);p.popPose();
 }
 @Override public boolean shouldRender(MineRailBlockEntity be,net.minecraft.world.phys.Vec3 eye){
  var box=be.getRenderBoundingBox();
  double x=Math.max(box.minX,Math.min(eye.x,box.maxX)),y=Math.max(box.minY,Math.min(eye.y,box.maxY)),z=Math.max(box.minZ,Math.min(eye.z,box.maxZ));
  return eye.distanceToSqr(x,y,z)<getViewDistance()*getViewDistance();
 }
 @Override public void render(MineRailBlockEntity be,float partial,PoseStack p,MultiBufferSource b,int light,int overlay){
  MineRailBlockEntity root=be.visualRoot();boolean moving=root!=null&&root.hasVisualQueue(partial);
  if(!moving)be.clearVisualLease();
  p.pushPose();p.translate(.5,0,.5);p.mulPose(Axis.YP.rotationDegrees(180-be.facing().toYRot()));
  draw(be.kind(),moving?root.visualState().age()-root.visualState().feedTicks():-1,!moving&&be.loaded(),p,b,light,overlay);
  // One snapshot owns every moving cart, so segment inventory updates cannot duplicate or teleport it.
  if(moving&&root==be){
   var state=root.visualState();
   for(int rank=0;rank<state.size();rank++)if(state.visible(rank))cart(state.travel(rank),p,b,light,overlay);
  }
  p.popPose();
 }
}
