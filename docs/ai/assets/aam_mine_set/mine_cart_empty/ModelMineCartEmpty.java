package com.yourname.radaraddon.bread.client.model;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
/** Visual candidate only. No registry, damage, trigger, or deployment behavior. */
public class ModelMineCartEmpty<T extends Entity> extends EntityModel<T> {
 public static final ModelLayerLocation LAYER_LOCATION=new ModelLayerLocation(new ResourceLocation("radaraddon","mine_cart_empty"),"main");
 private final ModelPart root;
 public ModelMineCartEmpty(ModelPart baked) {root=baked.getChild("mine_cart_empty");}
 public static LayerDefinition createBodyLayer() {
  MeshDefinition mesh=new MeshDefinition();
  PartDefinition root=mesh.getRoot().addOrReplaceChild("mine_cart_empty",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition cart=root.addOrReplaceChild("cart",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition wheels=root.addOrReplaceChild("wheels",CubeListBuilder.create(),PartPose.ZERO);
  cart.addOrReplaceChild("cart_floor",CubeListBuilder.create().texOffs(2,2).addBox(-7.040000F,-8.640000F,-8.320000F,14.080000F,1.760000F,16.640000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_-0.36_cross_y",CubeListBuilder.create().texOffs(67,2).addBox(-8.320000F,-8.320000F,-6.555290F,1.600000F,3.840000F,1.590580F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_-0.36_cross_z",CubeListBuilder.create().texOffs(77,2).addBox(-8.320000F,-7.195290F,-7.680000F,1.600000F,1.590580F,3.840000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_-0.36_corner_0",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-2.715290F,-4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_-0.36_corner_1",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-2.715290F,-6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_-0.36_corner_2",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-1.124710F,-4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_-0.36_corner_3",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-1.124710F,-6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_-0.36_hub",CubeListBuilder.create().texOffs(101,2).addBox(-8.448000F,-6.944000F,-6.304000F,1.856000F,1.088000F,1.088000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_0.36_cross_y",CubeListBuilder.create().texOffs(67,2).addBox(-8.320000F,-8.320000F,4.964710F,1.600000F,3.840000F,1.590580F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_0.36_cross_z",CubeListBuilder.create().texOffs(77,2).addBox(-8.320000F,-7.195290F,3.840000F,1.600000F,1.590580F,3.840000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_0.36_corner_0",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-2.715290F,6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_0.36_corner_1",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-2.715290F,4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_0.36_corner_2",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-1.124710F,6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_0.36_corner_3",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(-7.520000F,-1.124710F,4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_-0.47_0.36_hub",CubeListBuilder.create().texOffs(101,2).addBox(-8.448000F,-6.944000F,5.216000F,1.856000F,1.088000F,1.088000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_-0.36_cross_y",CubeListBuilder.create().texOffs(67,2).addBox(6.720000F,-8.320000F,-6.555290F,1.600000F,3.840000F,1.590580F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_-0.36_cross_z",CubeListBuilder.create().texOffs(77,2).addBox(6.720000F,-7.195290F,-7.680000F,1.600000F,1.590580F,3.840000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_-0.36_corner_0",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-2.715290F,-4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_-0.36_corner_1",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-2.715290F,-6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_-0.36_corner_2",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-1.124710F,-4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_-0.36_corner_3",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-1.124710F,-6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_-0.36_hub",CubeListBuilder.create().texOffs(101,2).addBox(6.592000F,-6.944000F,-6.304000F,1.856000F,1.088000F,1.088000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_0.36_cross_y",CubeListBuilder.create().texOffs(67,2).addBox(6.720000F,-8.320000F,4.964710F,1.600000F,3.840000F,1.590580F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_0.36_cross_z",CubeListBuilder.create().texOffs(77,2).addBox(6.720000F,-7.195290F,3.840000F,1.600000F,1.590580F,3.840000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_0.36_corner_0",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-2.715290F,6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_0.36_corner_1",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-2.715290F,4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_0.36_corner_2",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-1.124710F,6.555290F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_0.36_corner_3",CubeListBuilder.create().texOffs(91,2).addBox(-0.800000F,-0.795290F,-0.795290F,1.600000F,1.590580F,1.590580F),PartPose.offsetAndRotation(7.520000F,-1.124710F,4.964710F,-0.785398F,0.000000F,-0.000000F));
  wheels.addOrReplaceChild("wheel_0.47_0.36_hub",CubeListBuilder.create().texOffs(101,2).addBox(6.592000F,-6.944000F,5.216000F,1.856000F,1.088000F,1.088000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  cart.addOrReplaceChild("axle_-0.36",CubeListBuilder.create().texOffs(110,2).addBox(-8.160000F,-6.800000F,-6.128000F,16.320000F,0.800000F,0.736000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  cart.addOrReplaceChild("axle_0.36",CubeListBuilder.create().texOffs(110,2).addBox(-8.160000F,-6.800000F,5.392000F,16.320000F,0.800000F,0.736000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  cart.addOrReplaceChild("cart_side_-0.4",CubeListBuilder.create().texOffs(148,2).addBox(-6.800000F,-9.760000F,-8.000000F,0.800000F,1.120000F,16.000000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  cart.addOrReplaceChild("cart_side_0.4",CubeListBuilder.create().texOffs(148,2).addBox(6.000000F,-9.760000F,-8.000000F,0.800000F,1.120000F,16.000000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  cart.addOrReplaceChild("cart_end_-0.5",CubeListBuilder.create().texOffs(185,2).addBox(-6.720000F,-9.760000F,-8.400000F,13.440000F,1.120000F,0.800000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  cart.addOrReplaceChild("cart_end_0.5",CubeListBuilder.create().texOffs(185,2).addBox(-6.720000F,-9.760000F,7.600000F,13.440000F,1.120000F,0.800000F),PartPose.offsetAndRotation(0.000000F,4.480000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  return LayerDefinition.create(mesh,512,512);
 }
 @Override public void setupAnim(T e,float a,float b,float c,float yaw,float pitch) {}
 @Override public void renderToBuffer(PoseStack p,VertexConsumer v,int l,int o,float r,float g,float b,float a) {root.render(p,v,l,o,r,g,b,a);}
}
