package com.yourname.radaraddon.fleet.client.model;
import com.yourname.radaraddon.fleet.client.FleetGeometry;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
/** Visual candidate only. No registry, damage, trigger, or deployment behavior. */
public class ModelMineRailRelease<T extends Entity> extends EntityModel<T> implements FleetGeometry {
 public static final ModelLayerLocation LAYER_LOCATION=new ModelLayerLocation(new ResourceLocation("radaraddon", "fleet/mine_rail_release"),"main");
 private final ModelPart root;
    @Override public ModelPart fleetRoot() { return root; }
 public ModelMineRailRelease(ModelPart baked) {root=baked.getChild("mine_rail_release");}
 public static LayerDefinition createBodyLayer() {
  MeshDefinition mesh=new MeshDefinition();
  PartDefinition root=mesh.getRoot().addOrReplaceChild("mine_rail_release",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition feet=root.addOrReplaceChild("feet",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition rail=root.addOrReplaceChild("rail",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition connectors=root.addOrReplaceChild("connectors",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition gate_mount=root.addOrReplaceChild("gate_mount",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition stop_gate=root.addOrReplaceChild("stop_gate",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition control_box=root.addOrReplaceChild("control_box",CubeListBuilder.create(),PartPose.ZERO);
  feet.addOrReplaceChild("foot_-0.55",CubeListBuilder.create().texOffs(2,2).addBox(-10.240000F,-1.120000F,-9.920000F,20.480000F,1.120000F,2.240000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("sleeper_-0.55",CubeListBuilder.create().texOffs(51,2).addBox(-9.760000F,-2.240000F,-9.600000F,19.520000F,1.120000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("foot_0.55",CubeListBuilder.create().texOffs(2,2).addBox(-10.240000F,-1.120000F,7.680000F,20.480000F,1.120000F,2.240000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  feet.addOrReplaceChild("sleeper_0.55",CubeListBuilder.create().texOffs(51,2).addBox(-9.760000F,-2.240000F,8.000000F,19.520000F,1.120000F,1.600000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_bottom_-0.47",CubeListBuilder.create().texOffs(97,2).addBox(-8.720000F,-2.880000F,-12.000000F,2.400000F,0.640000F,24.000000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_web_-0.47",CubeListBuilder.create().texOffs(153,2).addBox(-7.856000F,-3.840000F,-12.000000F,0.672000F,0.960000F,24.000000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_top_-0.47",CubeListBuilder.create().texOffs(206,2).addBox(-8.432000F,-4.480000F,-12.000000F,1.824000F,0.640000F,24.000000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  connectors.addOrReplaceChild("joint_plate_-0.47_-0.66",CubeListBuilder.create().texOffs(261,2).addBox(-7.168000F,-3.840000F,-11.840000F,0.208000F,0.960000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  connectors.addOrReplaceChild("joint_plate_-0.47_0.66",CubeListBuilder.create().texOffs(261,2).addBox(-7.168000F,-3.840000F,9.280000F,0.208000F,0.960000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_bottom_0.47",CubeListBuilder.create().texOffs(97,2).addBox(6.320000F,-2.880000F,-12.000000F,2.400000F,0.640000F,24.000000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_web_0.47",CubeListBuilder.create().texOffs(153,2).addBox(7.184000F,-3.840000F,-12.000000F,0.672000F,0.960000F,24.000000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  rail.addOrReplaceChild("rail_top_0.47",CubeListBuilder.create().texOffs(206,2).addBox(6.608000F,-4.480000F,-12.000000F,1.824000F,0.640000F,24.000000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  connectors.addOrReplaceChild("joint_plate_0.47_-0.66",CubeListBuilder.create().texOffs(261,2).addBox(7.872000F,-3.840000F,-11.840000F,0.208000F,0.960000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  connectors.addOrReplaceChild("joint_plate_0.47_0.66",CubeListBuilder.create().texOffs(261,2).addBox(7.872000F,-3.840000F,9.280000F,0.208000F,0.960000F,2.560000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("gate_post_-0.58",CubeListBuilder.create().texOffs(270,2).addBox(-9.840000F,-8.000000F,8.800000F,1.120000F,5.760000F,1.440000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("hinge_-0.58",CubeListBuilder.create().texOffs(279,2).addBox(-10.080000F,-7.680000F,9.200000F,1.600000F,0.960000F,1.120000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("gate_post_0.58",CubeListBuilder.create().texOffs(270,2).addBox(8.720000F,-8.000000F,8.800000F,1.120000F,5.760000F,1.440000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  gate_mount.addOrReplaceChild("hinge_0.58",CubeListBuilder.create().texOffs(279,2).addBox(8.480000F,-7.680000F,9.200000F,1.600000F,0.960000F,1.120000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  stop_gate.addOrReplaceChild("stop_gate",CubeListBuilder.create().texOffs(288,2).addBox(-9.280000F,-7.840000F,9.200000F,18.560000F,1.120000F,1.120000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  control_box.addOrReplaceChild("side_box",CubeListBuilder.create().texOffs(331,2).addBox(-12.160000F,-6.720000F,1.440000F,2.880000F,4.480000F,6.080000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  control_box.addOrReplaceChild("box_lid",CubeListBuilder.create().texOffs(352,2).addBox(-12.320000F,-7.200000F,1.280000F,3.200000F,0.480000F,6.400000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  return LayerDefinition.create(mesh,512,512);
 }
 @Override public void setupAnim(T e,float a,float b,float c,float yaw,float pitch) {}
 @Override public void renderToBuffer(PoseStack p,VertexConsumer v,int l,int o,float r,float g,float b,float a) {root.render(p,v,l,o,r,g,b,a);}
}
