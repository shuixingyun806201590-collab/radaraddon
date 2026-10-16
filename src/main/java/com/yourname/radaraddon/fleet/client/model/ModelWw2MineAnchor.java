package com.yourname.radaraddon.fleet.client.model;
import com.yourname.radaraddon.fleet.client.FleetGeometry;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
/** Visual candidate only. No registry, damage, trigger, or deployment behavior. */
public class ModelWw2MineAnchor<T extends Entity> extends EntityModel<T> implements FleetGeometry {
 public static final ModelLayerLocation LAYER_LOCATION=new ModelLayerLocation(new ResourceLocation("radaraddon", "fleet/mine_anchor"),"main");
 private final ModelPart root;
    @Override public ModelPart fleetRoot() { return root; }
 public ModelWw2MineAnchor(ModelPart baked) {root=baked.getChild("ww2_mine_anchor");}
 public static LayerDefinition createBodyLayer() {
  MeshDefinition mesh=new MeshDefinition();
  PartDefinition root=mesh.getRoot().addOrReplaceChild("ww2_mine_anchor",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition anchor=root.addOrReplaceChild("anchor",CubeListBuilder.create(),PartPose.ZERO);
  PartDefinition anchor_eye=root.addOrReplaceChild("anchor_eye",CubeListBuilder.create(),PartPose.ZERO);
  anchor.addOrReplaceChild("anchor_base",CubeListBuilder.create().texOffs(2,2).addBox(-7.000000F,-1.400000F,-6.000000F,14.000000F,1.400000F,12.000000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor.addOrReplaceChild("anchor_weight",CubeListBuilder.create().texOffs(57,2).addBox(-6.200000F,-4.100000F,-5.200000F,12.400000F,2.700000F,10.400000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor.addOrReplaceChild("anchor_runner_-5.6",CubeListBuilder.create().texOffs(106,2).addBox(-6.150000F,-1.000000F,-6.600000F,1.100000F,1.000000F,13.200000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor.addOrReplaceChild("anchor_runner_5.6",CubeListBuilder.create().texOffs(106,2).addBox(5.050000F,-1.000000F,-6.600000F,1.100000F,1.000000F,13.200000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor.addOrReplaceChild("anchor_rib_-3.8",CubeListBuilder.create().texOffs(138,2).addBox(-6.500000F,-4.400000F,-4.150000F,13.000000F,0.700000F,0.700000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor.addOrReplaceChild("anchor_rib_3.8",CubeListBuilder.create().texOffs(138,2).addBox(-6.500000F,-4.400000F,3.450000F,13.000000F,0.700000F,0.700000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor_eye.addOrReplaceChild("anchor_eye_-1.1",CubeListBuilder.create().texOffs(169,2).addBox(-1.350000F,-6.600000F,-0.250000F,0.500000F,2.600000F,0.500000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor_eye.addOrReplaceChild("anchor_eye_1.1",CubeListBuilder.create().texOffs(169,2).addBox(0.850000F,-6.600000F,-0.250000F,0.500000F,2.600000F,0.500000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  anchor_eye.addOrReplaceChild("anchor_eye_top",CubeListBuilder.create().texOffs(174,2).addBox(-1.350000F,-6.600000F,-0.250000F,2.700000F,0.500000F,0.500000F),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
  return LayerDefinition.create(mesh,512,512);
 }
 @Override public void setupAnim(T e,float a,float b,float c,float yaw,float pitch) {}
 @Override public void renderToBuffer(PoseStack p,VertexConsumer v,int l,int o,float r,float g,float b,float a) {root.render(p,v,l,o,r,g,b,a);}
}
