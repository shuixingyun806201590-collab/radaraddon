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

/** Visual candidate only. No registration or real mechanism simulation. Nose -Y. */
public class ModelP800Cradle<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/oniks_cradle"), "main");
    private final ModelPart root;
    public ModelP800Cradle(ModelPart bakedRoot) { root = bakedRoot.getChild("cradle"); }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("cradle", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_rails = root.addOrReplaceChild("cradle_rails", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_crossbars = root.addOrReplaceChild("cradle_crossbars", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_spine = root.addOrReplaceChild("cradle_spine", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_0_clamps = root.addOrReplaceChild("cradle_0_clamps", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_pads = root.addOrReplaceChild("cradle_pads", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_feet = root.addOrReplaceChild("cradle_feet", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_1_clamps = root.addOrReplaceChild("cradle_1_clamps", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_pivot = root.addOrReplaceChild("cradle_pivot", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition mount_base = root.addOrReplaceChild("mount_base", CubeListBuilder.create(), PartPose.ZERO);
        cradle_rails.addOrReplaceChild("cradle_rails_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-11.500000F, -3.000000F, -6.500000F, 0.800000F, 46.000000F, 0.850000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(10.700000F, -3.000000F, -6.500000F, 0.800000F, 46.000000F, 0.850000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_crossbars.addOrReplaceChild("cradle_crossbars_r0", CubeListBuilder.create()
            .texOffs(9, 2).addBox(-11.500000F, 40.100000F, -6.400000F, 23.000000F, 0.900000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-11.500000F, 22.100000F, -6.400000F, 23.000000F, 0.900000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-11.500000F, -1.900000F, -6.400000F, 23.000000F, 0.900000F, 0.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_spine.addOrReplaceChild("cradle_spine_r0", CubeListBuilder.create()
            .texOffs(60, 2).addBox(-0.700000F, -5.000000F, -6.300000F, 1.400000F, 48.000000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(68, 2).addBox(-1.100000F, -2.000000F, -5.500000F, 2.200000F, 10.000000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(77, 2).addBox(-0.770000F, -1.700000F, -5.080000F, 1.540000F, 9.400000F, 0.060000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r0", CubeListBuilder.create()
            .texOffs(84, 2).addBox(-1.680000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(-1.680000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r45", CubeListBuilder.create()
            .texOffs(84, 2).addBox(0.106649F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(0.106649F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r90", CubeListBuilder.create()
            .texOffs(84, 2).addBox(4.420000F, 26.350000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(4.420000F, -0.650000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r135", CubeListBuilder.create()
            .texOffs(84, 2).addBox(8.733351F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(8.733351F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r180", CubeListBuilder.create()
            .texOffs(84, 2).addBox(10.520000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(10.520000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r225", CubeListBuilder.create()
            .texOffs(84, 2).addBox(8.733351F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(8.733351F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r270", CubeListBuilder.create()
            .texOffs(84, 2).addBox(4.420000F, 26.350000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(4.420000F, -0.650000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r315", CubeListBuilder.create()
            .texOffs(84, 2).addBox(0.106649F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(0.106649F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        cradle_pads.addOrReplaceChild("cradle_pads_r0", CubeListBuilder.create()
            .texOffs(96, 2).addBox(-7.500000F, 26.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            .texOffs(96, 2).addBox(-7.500000F, -1.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            .texOffs(96, 2).addBox(4.700000F, 26.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            .texOffs(96, 2).addBox(4.700000F, -1.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_feet.addOrReplaceChild("cradle_feet_r0", CubeListBuilder.create()
            .texOffs(107, 2).addBox(-10.800000F, 45.100000F, -4.800000F, 9.400000F, 0.700000F, 9.600000F, new CubeDeformation(0F))
            .texOffs(107, 2).addBox(1.400000F, 45.100000F, -4.800000F, 9.400000F, 0.700000F, 9.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r0", CubeListBuilder.create()
            .texOffs(84, 2).addBox(10.520000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(10.520000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r45", CubeListBuilder.create()
            .texOffs(84, 2).addBox(8.733351F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(8.733351F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r90", CubeListBuilder.create()
            .texOffs(84, 2).addBox(4.420000F, 26.350000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(4.420000F, -0.650000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r135", CubeListBuilder.create()
            .texOffs(84, 2).addBox(0.106649F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(0.106649F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r180", CubeListBuilder.create()
            .texOffs(84, 2).addBox(-1.680000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(-1.680000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r225", CubeListBuilder.create()
            .texOffs(84, 2).addBox(0.106649F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(0.106649F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r270", CubeListBuilder.create()
            .texOffs(84, 2).addBox(4.420000F, 26.350000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(4.420000F, -0.650000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r315", CubeListBuilder.create()
            .texOffs(84, 2).addBox(8.733351F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(84, 2).addBox(8.733351F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        cradle_pivot.addOrReplaceChild("cradle_pivot_r0", CubeListBuilder.create()
            .texOffs(148, 2).addBox(-12.200000F, 43.200000F, -6.800000F, 24.400000F, 4.300000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(202, 2).addBox(-12.200000F, 41.700000F, -7.500000F, 1.300000F, 5.700000F, 2.800000F, new CubeDeformation(0F))
            .texOffs(202, 2).addBox(10.900000F, 41.700000F, -7.500000F, 1.300000F, 5.700000F, 2.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        mount_base.addOrReplaceChild("mount_base_r0", CubeListBuilder.create()
            .texOffs(214, 2).addBox(-13.100000F, 47.500000F, -9.000000F, 26.200000F, 1.500000F, 15.500000F, new CubeDeformation(0F))
            .texOffs(301, 2).addBox(-11.900000F, 47.250000F, -7.700000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(301, 2).addBox(-11.900000F, 47.250000F, 4.800000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(301, 2).addBox(10.900000F, 47.250000F, -7.700000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(301, 2).addBox(10.900000F, 47.250000F, 4.800000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        return LayerDefinition.create(mesh, 512, 512);
    }
    @Override public void setupAnim(T entity, float a, float b, float c, float yaw, float pitch) {}
    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {
        pose.pushPose();
        pose.scale(1.6F, 1.6F, 1.6F);
        root.render(pose, buffer, light, overlay, r, g, b, a);
        pose.popPose();
    }
}
