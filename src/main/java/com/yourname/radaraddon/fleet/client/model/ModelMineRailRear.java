package com.yourname.radaraddon.fleet.client.model;
import com.yourname.radaraddon.fleet.client.FleetGeometry;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
/** Visual candidate only. No registry, damage, trigger, or deployment behavior. */
public class ModelMineRailRear<T extends Entity> extends EntityModel<T> implements FleetGeometry {
 public static final ModelLayerLocation LAYER_LOCATION=new ModelLayerLocation(new ResourceLocation("radaraddon", "fleet/mine_rail_rear"),"main");
 private final ModelPart root;
    @Override public ModelPart fleetRoot() { return root; }
 public ModelMineRailRear(ModelPart baked) {root=baked.getChild("mine_rail_rear");}
 public static LayerDefinition createBodyLayer() {
  MeshDefinition mesh=new MeshDefinition();
  PartDefinition root=mesh.getRoot().addOrReplaceChild("mine_rail_rear",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition feet=root.addOrReplaceChild("feet",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition rail=root.addOrReplaceChild("rail",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition connectors=root.addOrReplaceChild("connectors",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition rear_stop=root.addOrReplaceChild("rear_stop",CubeListBuilder.create(),PartPose.ZERO);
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
  rear_stop.addOrReplaceChild("rear_stop",CubeListBuilder.create().texOffs(270,2).addBox(-9.280000F,-6.560000F,-11.840000F,18.560000F,2.080000F,1.280000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  return LayerDefinition.create(mesh,512,512);
 }
 @Override public void setupAnim(T e,float a,float b,float c,float yaw,float pitch) {}
 @Override public void renderToBuffer(PoseStack p,VertexConsumer v,int l,int o,float r,float g,float b,float a) {root.render(p,v,l,o,r,g,b,a);}
}
