package com.yourname.radaraddon.fleet.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
/** Visual candidate. P-15 visual asset. No registration. Local forward -Y, top +Z; caller aligns to world. */
public class ModelP15Rack<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "fleet/termit_rack"), "main");
    private final ModelPart root;
    public ModelP15Rack(ModelPart baked) {
        root = baked.getChild("rack");
    }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh=new MeshDefinition();
        PartDefinition root=mesh.getRoot().addOrReplaceChild("rack",CubeListBuilder.create(),PartPose.ZERO);
        PartDefinition base=root.addOrReplaceChild("base",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        base.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(2,2).addBox(-12.000000F,-32.000000F,0.000000F,3.000000F,64.000000F,0.800000F,new CubeDeformation(0F))
            .texOffs(2,2).addBox(9.000000F,-32.000000F,0.000000F,3.000000F,64.000000F,0.800000F,new CubeDeformation(0F))
            .texOffs(13,2).addBox(-12.500000F,24.000000F,0.000000F,25.000000F,2.000000F,1.200000F,new CubeDeformation(0F))
            .texOffs(13,2).addBox(-12.500000F,-23.000000F,0.000000F,25.000000F,2.000000F,1.200000F,new CubeDeformation(0F))
            .texOffs(201,2).addBox(-11.700000F,2.000000F,1.200000F,3.000000F,6.000000F,3.200000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition supports=root.addOrReplaceChild("supports",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        supports.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(69,2).addBox(-10.700000F,24.100000F,0.800000F,1.400000F,1.800000F,4.715802F,new CubeDeformation(0F))
            .texOffs(69,2).addBox(9.300000F,24.100000F,0.800000F,1.400000F,1.800000F,4.715802F,new CubeDeformation(0F))
            .texOffs(85,2).addBox(-12.000000F,24.000000F,4.815802F,24.000000F,2.000000F,1.200000F,new CubeDeformation(0F))
            .texOffs(139,2).addBox(-10.700000F,-22.900000F,0.800000F,1.400000F,1.800000F,14.086095F,new CubeDeformation(0F))
            .texOffs(139,2).addBox(9.300000F,-22.900000F,0.800000F,1.400000F,1.800000F,14.086095F,new CubeDeformation(0F))
            .texOffs(85,2).addBox(-12.000000F,-23.000000F,14.186095F,24.000000F,2.000000F,1.200000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition rail_0=root.addOrReplaceChild("rail_0",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,20.000000F,-0.200713F,0.000000F,-0.000000F));
        rail_0.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(173,2).addBox(-3.050000F,-30.000000F,-8.800000F,0.500000F,60.000000F,3.200000F,new CubeDeformation(0F))
            .texOffs(184,2).addBox(-3.400000F,-30.000000F,-5.800000F,1.200000F,60.000000F,0.400000F,new CubeDeformation(0F))
            .texOffs(191,2).addBox(-3.080000F,12.350000F,-5.400000F,0.560000F,1.300000F,2.850000F,new CubeDeformation(0F))
            .texOffs(191,2).addBox(-3.080000F,-10.650000F,-5.400000F,0.560000F,1.300000F,2.850000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition rail_1=root.addOrReplaceChild("rail_1",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,20.000000F,-0.200713F,0.000000F,-0.000000F));
        rail_1.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(173,2).addBox(2.550000F,-30.000000F,-8.800000F,0.500000F,60.000000F,3.200000F,new CubeDeformation(0F))
            .texOffs(184,2).addBox(2.200000F,-30.000000F,-5.800000F,1.200000F,60.000000F,0.400000F,new CubeDeformation(0F))
            .texOffs(191,2).addBox(2.520000F,12.350000F,-5.400000F,0.560000F,1.300000F,2.850000F,new CubeDeformation(0F))
            .texOffs(191,2).addBox(2.520000F,-10.650000F,-5.400000F,0.560000F,1.300000F,2.850000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        return LayerDefinition.create(mesh,512,512);
    }
    @Override public void setupAnim(T entity,float a,float b,float c,float yaw,float pitch) {}
    @Override public void renderToBuffer(PoseStack pose,VertexConsumer buffer,int light,int overlay,float r,float g,float b,float a) {
        pose.pushPose(); pose.scale(1.6F,1.6F,1.6F);
        root.render(pose,buffer,light,overlay,r,g,b,a); pose.popPose();
    }
}
