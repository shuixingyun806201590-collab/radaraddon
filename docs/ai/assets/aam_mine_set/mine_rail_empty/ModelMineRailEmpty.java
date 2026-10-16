package com.yourname.radaraddon.bread.client.model;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
/** Visual candidate only. No registry, damage, trigger, or deployment behavior. */
public class ModelMineRailEmpty<T extends Entity> extends EntityModel<T> {
 public static final ModelLayerLocation LAYER_LOCATION=new ModelLayerLocation(new ResourceLocation("radaraddon","mine_rail_empty"),"main");
 private final ModelPart root;
 public ModelMineRailEmpty(ModelPart baked) {root=baked.getChild("mine_rail_empty");}
 public static LayerDefinition createBodyLayer() {
  MeshDefinition mesh=new MeshDefinition();
  PartDefinition root=mesh.getRoot().addOrReplaceChild("mine_rail_empty",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition feet=root.addOrReplaceChild("feet",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition rail=root.addOrReplaceChild("rail",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition rear_stop=root.addOrReplaceChild("rear_stop",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition gate_mount=root.addOrReplaceChild("gate_mount",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition stop_gate=root.addOrReplaceChild("stop_gate",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition control_box=root.addOrReplaceChild("control_box",CubeListBuilder.create(),PartPose.ZERO);
  feet.addOrReplaceChild("foot_-1.65",CubeListBuilder.create().texOffs(2,2).addBox(-10.240000F,-1.120000F,-27.680000F,20.480000F,1.120000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("sleeper_-1.65",CubeListBuilder.create().texOffs(52,2).addBox(-9.760000F,-2.240000F,-27.200000F,19.520000F,1.120000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_-0.56_-1.65",CubeListBuilder.create().texOffs(98,2).addBox(-9.360000F,-1.600000F,-26.800000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_0.56_-1.65",CubeListBuilder.create().texOffs(98,2).addBox(8.560000F,-1.600000F,-26.800000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_-0.82",CubeListBuilder.create().texOffs(2,2).addBox(-10.240000F,-1.120000F,-14.400000F,20.480000F,1.120000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("sleeper_-0.82",CubeListBuilder.create().texOffs(52,2).addBox(-9.760000F,-2.240000F,-13.920000F,19.520000F,1.120000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_-0.56_-0.82",CubeListBuilder.create().texOffs(98,2).addBox(-9.360000F,-1.600000F,-13.520000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_0.56_-0.82",CubeListBuilder.create().texOffs(98,2).addBox(8.560000F,-1.600000F,-13.520000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_0",CubeListBuilder.create().texOffs(2,2).addBox(-10.240000F,-1.120000F,-1.280000F,20.480000F,1.120000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("sleeper_0",CubeListBuilder.create().texOffs(52,2).addBox(-9.760000F,-2.240000F,-0.800000F,19.520000F,1.120000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_-0.56_0",CubeListBuilder.create().texOffs(98,2).addBox(-9.360000F,-1.600000F,-0.400000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_0.56_0",CubeListBuilder.create().texOffs(98,2).addBox(8.560000F,-1.600000F,-0.400000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_0.82",CubeListBuilder.create().texOffs(2,2).addBox(-10.240000F,-1.120000F,11.840000F,20.480000F,1.120000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("sleeper_0.82",CubeListBuilder.create().texOffs(52,2).addBox(-9.760000F,-2.240000F,12.320000F,19.520000F,1.120000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_-0.56_0.82",CubeListBuilder.create().texOffs(98,2).addBox(-9.360000F,-1.600000F,12.720000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_0.56_0.82",CubeListBuilder.create().texOffs(98,2).addBox(8.560000F,-1.600000F,12.720000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_1.65",CubeListBuilder.create().texOffs(2,2).addBox(-10.240000F,-1.120000F,25.120000F,20.480000F,1.120000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("sleeper_1.65",CubeListBuilder.create().texOffs(52,2).addBox(-9.760000F,-2.240000F,25.600000F,19.520000F,1.120000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_-0.56_1.65",CubeListBuilder.create().texOffs(98,2).addBox(-9.360000F,-1.600000F,26.000000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_bolt_0.56_1.65",CubeListBuilder.create().texOffs(98,2).addBox(8.560000F,-1.600000F,26.000000F,0.800000F,0.480000F,0.800000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_bottom_-0.47",CubeListBuilder.create().texOffs(105,2).addBox(-8.720000F,-2.880000F,-28.800000F,2.400000F,0.640000F,57.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_web_-0.47",CubeListBuilder.create().texOffs(228,2).addBox(-7.856000F,-3.840000F,-28.800000F,0.672000F,0.960000F,57.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_top_-0.47",CubeListBuilder.create().texOffs(348,2).addBox(-8.432000F,-4.480000F,-28.800000F,1.824000F,0.640000F,57.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_bottom_0.47",CubeListBuilder.create().texOffs(105,2).addBox(6.320000F,-2.880000F,-28.800000F,2.400000F,0.640000F,57.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_web_0.47",CubeListBuilder.create().texOffs(228,2).addBox(7.184000F,-3.840000F,-28.800000F,0.672000F,0.960000F,57.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_top_0.47",CubeListBuilder.create().texOffs(348,2).addBox(6.608000F,-4.480000F,-28.800000F,1.824000F,0.640000F,57.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rear_stop.addOrReplaceChild("rear_stop",CubeListBuilder.create().texOffs(2,64).addBox(-9.280000F,-6.560000F,-28.480000F,18.560000F,2.080000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("gate_post_-0.58",CubeListBuilder.create().texOffs(46,64).addBox(-9.840000F,-8.000000F,24.640000F,1.120000F,5.760000F,1.440000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("hinge_pin_-0.58",CubeListBuilder.create().texOffs(55,64).addBox(-10.080000F,-7.680000F,24.800000F,1.600000F,0.960000F,1.120000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("gate_post_0.58",CubeListBuilder.create().texOffs(46,64).addBox(8.720000F,-8.000000F,24.640000F,1.120000F,5.760000F,1.440000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("hinge_pin_0.58",CubeListBuilder.create().texOffs(55,64).addBox(8.480000F,-7.680000F,24.800000F,1.600000F,0.960000F,1.120000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  stop_gate.addOrReplaceChild("stop_gate",CubeListBuilder.create().texOffs(64,64).addBox(-9.120000F,-7.840000F,24.800000F,18.240000F,1.120000F,1.120000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  control_box.addOrReplaceChild("side_box",CubeListBuilder.create().texOffs(106,64).addBox(-12.160000F,-6.720000F,16.320000F,2.880000F,4.480000F,6.080000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  control_box.addOrReplaceChild("side_box_lid",CubeListBuilder.create().texOffs(127,64).addBox(-12.320000F,-7.200000F,16.160000F,3.200000F,0.480000F,6.400000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  control_box.addOrReplaceChild("handle",CubeListBuilder.create().texOffs(150,64).addBox(-12.800000F,-5.120000F,18.720000F,0.640000F,0.640000F,2.080000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  return LayerDefinition.create(mesh,512,512);
 }
 @Override public void setupAnim(T e,float a,float b,float c,float yaw,float pitch) {}
 @Override public void renderToBuffer(PoseStack p,VertexConsumer v,int l,int o,float r,float g,float b,float a) {root.render(p,v,l,o,r,g,b,a);}
}
