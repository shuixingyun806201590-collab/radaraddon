package com.yourname.radaraddon.fleet.client.model;
import com.yourname.radaraddon.fleet.client.FleetGeometry;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/** Visual model candidate. No registration or weapon behavior. Editor +Y is reflected to Java -Y. */
public class ModelSm6Canister<T extends Entity> extends EntityModel<T> implements FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/sm6_tube"), "main");
    private final ModelPart root;
    @Override public ModelPart fleetRoot() { return root; }
    public ModelSm6Canister(ModelPart bakedRoot) { root = bakedRoot.getChild("sm6_canister"); }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("sm6_canister", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition casePart = root.addOrReplaceChild("case", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition base = root.addOrReplaceChild("base", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition bands = root.addOrReplaceChild("bands", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_1 = root.addOrReplaceChild("hatch_1", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hinges = root.addOrReplaceChild("hinges", CubeListBuilder.create(), PartPose.ZERO);
        casePart.addOrReplaceChild("case_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-6.400000F, -113.600000F, -6.400000F, 0.550000F, 113.600000F, 12.800000F, new CubeDeformation(0F))
            .texOffs(32, 2).addBox(-6.400000F, -113.600000F, -6.400000F, 12.800000F, 113.600000F, 0.550000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(5.850000F, -113.600000F, -6.400000F, 0.550000F, 113.600000F, 12.800000F, new CubeDeformation(0F))
            .texOffs(32, 2).addBox(-6.400000F, -113.600000F, 5.850000F, 12.800000F, 113.600000F, 0.550000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        base.addOrReplaceChild("base_r0", CubeListBuilder.create()
            .texOffs(62, 2).addBox(-6.400000F, -0.800000F, -6.400000F, 12.800000F, 0.800000F, 12.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        bands.addOrReplaceChild("bands_r0", CubeListBuilder.create()
            .texOffs(117, 2).addBox(-6.600000F, -1.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(6.200000F, -1.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -1.800000F, -6.600000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -1.800000F, 6.200000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(-6.600000F, -29.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(6.200000F, -29.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -29.800000F, -6.600000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -29.800000F, 6.200000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(-6.600000F, -58.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(6.200000F, -58.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -58.800000F, -6.600000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -58.800000F, 6.200000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(-6.600000F, -87.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(6.200000F, -87.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -87.800000F, -6.600000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -87.800000F, 6.200000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(-6.600000F, -112.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(117, 2).addBox(6.200000F, -112.800000F, -6.600000F, 0.400000F, 0.800000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -112.800000F, -6.600000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-6.600000F, -112.800000F, 6.200000F, 13.200000F, 0.800000F, 0.400000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_1.addOrReplaceChild("hatch_1_r0", CubeListBuilder.create()
            .texOffs(179, 2).addBox(-6.150000F, -114.250000F, -6.150000F, 12.300000F, 0.650000F, 12.300000F, new CubeDeformation(0F))
            .texOffs(232, 2).addBox(-5.350000F, -114.320000F, -5.150000F, 10.700000F, 0.070000F, 10.300000F, new CubeDeformation(0F))
            .texOffs(277, 2).addBox(-1.600000F, -114.350000F, -0.650000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(296, 2).addBox(-3.350000F, -114.650000F, -0.900000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(296, 2).addBox(2.650000F, -114.650000F, -0.900000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hinges.addOrReplaceChild("hinges_r0", CubeListBuilder.create()
            .texOffs(289, 2).addBox(-3.500000F, -114.300000F, 5.800000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(2.500000F, -114.300000F, 5.800000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        return LayerDefinition.create(mesh, 512, 512);
    }
    public void setHatchOpen(int cell, float amount) {
        float t=Math.max(0,Math.min(1,amount));
        switch(cell) {
            case 1 -> {
                ModelPart p=root.getChild("hatch_1");
                float a=t*-1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-113.9000000F*(1-c)+6.1500000F*s; p.z=6.1500000F*(1-c)- -113.9000000F*s;
            }
            default -> {}
        }
    }
    @Override public void setupAnim(T entity, float a, float b, float c, float yaw, float pitch) {}
    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {
        root.render(pose, buffer, light, overlay, r, g, b, a);
    }
}
