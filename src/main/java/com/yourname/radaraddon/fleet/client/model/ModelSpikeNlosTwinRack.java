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

/** Visual asset candidate. No game registration or real mechanism simulation. Nose -Y. */
public class ModelSpikeNlosTwinRack<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/spike_twin"), "main");
    private final ModelPart root;
    public ModelSpikeNlosTwinRack(ModelPart bakedRoot) { root = bakedRoot.getChild("twin_rack"); }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("twin_rack", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_shell = root.addOrReplaceChild("left_shell", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_bands = root.addOrReplaceChild("left_bands", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_handles = root.addOrReplaceChild("left_handles", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_attachments = root.addOrReplaceChild("left_attachments", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_front_cap = root.addOrReplaceChild("left_front_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_back_cap = root.addOrReplaceChild("left_back_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_labels = root.addOrReplaceChild("left_labels", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_shell = root.addOrReplaceChild("right_shell", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_bands = root.addOrReplaceChild("right_bands", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_handles = root.addOrReplaceChild("right_handles", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_attachments = root.addOrReplaceChild("right_attachments", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_front_cap = root.addOrReplaceChild("right_front_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_back_cap = root.addOrReplaceChild("right_back_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_labels = root.addOrReplaceChild("right_labels", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition crossmembers = root.addOrReplaceChild("crossmembers", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition clamps = root.addOrReplaceChild("clamps", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition adapter = root.addOrReplaceChild("adapter", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition mount_lugs = root.addOrReplaceChild("mount_lugs", CubeListBuilder.create(), PartPose.ZERO);
        left_shell.addOrReplaceChild("left_shell_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-10.250000F, -26.800000F, -4.650000F, 0.350000F, 53.600000F, 9.300000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(-1.300000F, -26.800000F, -4.650000F, 0.350000F, 53.600000F, 9.300000F, new CubeDeformation(0F))
            .texOffs(25, 2).addBox(-9.900000F, -26.800000F, 4.300000F, 8.600000F, 53.600000F, 0.350000F, new CubeDeformation(0F))
            .texOffs(25, 2).addBox(-9.900000F, -26.800000F, -4.650000F, 8.600000F, 53.600000F, 0.350000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_bands.addOrReplaceChild("left_bands_r0", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-10.550000F, 26.250000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.950000F, 26.250000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, 26.250000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, 26.250000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-10.550000F, 13.450000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.950000F, 13.450000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, 13.450000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, 13.450000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-10.550000F, -14.550000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.950000F, -14.550000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, -14.550000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, -14.550000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-10.550000F, -26.800000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.950000F, -26.800000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, -26.800000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-10.250000F, -26.800000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_handles.addOrReplaceChild("left_handles_r0", CubeListBuilder.create()
            .texOffs(93, 2).addBox(-7.300000F, 11.820000F, 5.400000F, 3.400000F, 0.360000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(-7.300000F, 11.820000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(-4.250000F, 11.820000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(93, 2).addBox(-7.300000F, -12.180000F, 5.400000F, 3.400000F, 0.360000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(-7.300000F, -12.180000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(-4.250000F, -12.180000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_attachments.addOrReplaceChild("left_attachments_r0", CubeListBuilder.create()
            .texOffs(110, 2).addBox(-8.700000F, 11.000000F, -5.250000F, 6.200000F, 2.000000F, 0.600000F, new CubeDeformation(0F))
            .texOffs(110, 2).addBox(-8.700000F, -13.000000F, -5.250000F, 6.200000F, 2.000000F, 0.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_front_cap.addOrReplaceChild("left_front_cap_r0", CubeListBuilder.create()
            .texOffs(127, 2).addBox(-9.870000F, -27.450000F, -4.270000F, 8.540000F, 0.650000F, 8.540000F, new CubeDeformation(0F))
            .texOffs(165, 2).addBox(-8.200000F, -27.460000F, -1.100000F, 5.200000F, 0.009000F, 2.200000F, new CubeDeformation(0F))
            .texOffs(183, 2).addBox(-6.850000F, -27.470000F, -0.300000F, 2.500000F, 0.009000F, 0.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_back_cap.addOrReplaceChild("left_back_cap_r0", CubeListBuilder.create()
            .texOffs(127, 2).addBox(-9.870000F, 26.800000F, -4.270000F, 8.540000F, 0.650000F, 8.540000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_labels.addOrReplaceChild("left_labels_r0", CubeListBuilder.create()
            .texOffs(193, 2).addBox(-0.949000F, -5.000000F, -1.400000F, 0.019000F, 10.000000F, 2.800000F, new CubeDeformation(0F))
            .texOffs(202, 2).addBox(-0.929000F, -11.000000F, -0.140000F, 0.019000F, 5.000000F, 0.280000F, new CubeDeformation(0F))
            .texOffs(206, 2).addBox(-0.929000F, -11.100000F, -0.550000F, 0.019000F, 0.500000F, 1.100000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_shell.addOrReplaceChild("right_shell_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(0.950000F, -26.800000F, -4.650000F, 0.350000F, 53.600000F, 9.300000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(9.900000F, -26.800000F, -4.650000F, 0.350000F, 53.600000F, 9.300000F, new CubeDeformation(0F))
            .texOffs(25, 2).addBox(1.300000F, -26.800000F, 4.300000F, 8.600000F, 53.600000F, 0.350000F, new CubeDeformation(0F))
            .texOffs(25, 2).addBox(1.300000F, -26.800000F, -4.650000F, 8.600000F, 53.600000F, 0.350000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_bands.addOrReplaceChild("right_bands_r0", CubeListBuilder.create()
            .texOffs(46, 2).addBox(0.650000F, 26.250000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.250000F, 26.250000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, 26.250000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, 26.250000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(0.650000F, 13.450000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.250000F, 13.450000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, 13.450000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, 13.450000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(0.650000F, -14.550000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.250000F, -14.550000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, -14.550000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, -14.550000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(0.650000F, -26.800000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.250000F, -26.800000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, -26.800000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(0.950000F, -26.800000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_handles.addOrReplaceChild("right_handles_r0", CubeListBuilder.create()
            .texOffs(93, 2).addBox(3.900000F, 11.820000F, 5.400000F, 3.400000F, 0.360000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(3.900000F, 11.820000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(6.950000F, 11.820000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(93, 2).addBox(3.900000F, -12.180000F, 5.400000F, 3.400000F, 0.360000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(3.900000F, -12.180000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(6.950000F, -12.180000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_attachments.addOrReplaceChild("right_attachments_r0", CubeListBuilder.create()
            .texOffs(110, 2).addBox(2.500000F, 11.000000F, -5.250000F, 6.200000F, 2.000000F, 0.600000F, new CubeDeformation(0F))
            .texOffs(110, 2).addBox(2.500000F, -13.000000F, -5.250000F, 6.200000F, 2.000000F, 0.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_front_cap.addOrReplaceChild("right_front_cap_r0", CubeListBuilder.create()
            .texOffs(127, 2).addBox(1.330000F, -27.450000F, -4.270000F, 8.540000F, 0.650000F, 8.540000F, new CubeDeformation(0F))
            .texOffs(165, 2).addBox(3.000000F, -27.460000F, -1.100000F, 5.200000F, 0.009000F, 2.200000F, new CubeDeformation(0F))
            .texOffs(183, 2).addBox(4.350000F, -27.470000F, -0.300000F, 2.500000F, 0.009000F, 0.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_back_cap.addOrReplaceChild("right_back_cap_r0", CubeListBuilder.create()
            .texOffs(127, 2).addBox(1.330000F, 26.800000F, -4.270000F, 8.540000F, 0.650000F, 8.540000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_labels.addOrReplaceChild("right_labels_r0", CubeListBuilder.create()
            .texOffs(193, 2).addBox(10.251000F, -5.000000F, -1.400000F, 0.019000F, 10.000000F, 2.800000F, new CubeDeformation(0F))
            .texOffs(202, 2).addBox(10.271000F, -11.000000F, -0.140000F, 0.019000F, 5.000000F, 0.280000F, new CubeDeformation(0F))
            .texOffs(206, 2).addBox(10.271000F, -11.100000F, -0.550000F, 0.019000F, 0.500000F, 1.100000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        crossmembers.addOrReplaceChild("crossmembers_r0", CubeListBuilder.create()
            .texOffs(2, 68).addBox(-11.000000F, 11.800000F, -6.300000F, 22.000000F, 2.400000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(2, 68).addBox(-11.000000F, -14.200000F, -6.300000F, 22.000000F, 2.400000F, 1.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        clamps.addOrReplaceChild("clamps_r0", CubeListBuilder.create()
            .texOffs(51, 68).addBox(-9.600000F, 12.350000F, -5.600000F, 0.500000F, 1.300000F, 2.100000F, new CubeDeformation(0F))
            .texOffs(51, 68).addBox(9.100000F, 12.350000F, -5.600000F, 0.500000F, 1.300000F, 2.100000F, new CubeDeformation(0F))
            .texOffs(51, 68).addBox(-9.600000F, -13.650000F, -5.600000F, 0.500000F, 1.300000F, 2.100000F, new CubeDeformation(0F))
            .texOffs(51, 68).addBox(9.100000F, -13.650000F, -5.600000F, 0.500000F, 1.300000F, 2.100000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        adapter.addOrReplaceChild("adapter_r0", CubeListBuilder.create()
            .texOffs(60, 68).addBox(-1.200000F, -17.000000F, -7.200000F, 2.400000F, 34.000000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(70, 68).addBox(-3.200000F, -9.000000F, -8.000000F, 6.400000F, 18.000000F, 0.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        mount_lugs.addOrReplaceChild("mount_lugs_r0", CubeListBuilder.create()
            .texOffs(88, 68).addBox(-0.800000F, 5.800000F, -9.700000F, 1.600000F, 1.400000F, 1.700000F, new CubeDeformation(0F))
            .texOffs(88, 68).addBox(-0.800000F, -7.200000F, -9.700000F, 1.600000F, 1.400000F, 1.700000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        return LayerDefinition.create(mesh, 256, 256);
    }
    @Override public void setupAnim(T entity, float a, float b, float c, float yaw, float pitch) {}
    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {
        pose.pushPose();
        pose.scale(0.54677763F, 0.54677763F, 0.54677763F);
        root.render(pose, buffer, light, overlay, r, g, b, a);
        pose.popPose();
    }
}
