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
public class ModelSpikeNlosCanister<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/spike_box"), "main");
    private final ModelPart root;
    public ModelSpikeNlosCanister(ModelPart bakedRoot) { root = bakedRoot.getChild("canister"); }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("canister", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition shell = root.addOrReplaceChild("shell", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition bands = root.addOrReplaceChild("bands", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition handles = root.addOrReplaceChild("handles", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition attachments = root.addOrReplaceChild("attachments", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition front_cap = root.addOrReplaceChild("front_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition back_cap = root.addOrReplaceChild("back_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition labels = root.addOrReplaceChild("labels", CubeListBuilder.create(), PartPose.ZERO);
        shell.addOrReplaceChild("shell_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-4.650000F, -26.800000F, -4.650000F, 0.350000F, 53.600000F, 9.300000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(4.300000F, -26.800000F, -4.650000F, 0.350000F, 53.600000F, 9.300000F, new CubeDeformation(0F))
            .texOffs(25, 2).addBox(-4.300000F, -26.800000F, 4.300000F, 8.600000F, 53.600000F, 0.350000F, new CubeDeformation(0F))
            .texOffs(25, 2).addBox(-4.300000F, -26.800000F, -4.650000F, 8.600000F, 53.600000F, 0.350000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        bands.addOrReplaceChild("bands_r0", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-4.950000F, 26.250000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.650000F, 26.250000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, 26.250000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, 26.250000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-4.950000F, 13.450000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.650000F, 13.450000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, 13.450000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, 13.450000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-4.950000F, -14.550000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.650000F, -14.550000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, -14.550000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, -14.550000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-4.950000F, -26.800000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.650000F, -26.800000F, -4.950000F, 0.300000F, 0.550000F, 9.900000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, -26.800000F, 4.650000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(70, 2).addBox(-4.650000F, -26.800000F, -4.950000F, 9.300000F, 0.550000F, 0.300000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        handles.addOrReplaceChild("handles_r0", CubeListBuilder.create()
            .texOffs(93, 2).addBox(-1.700000F, 11.820000F, 5.400000F, 3.400000F, 0.360000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(-1.700000F, 11.820000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(1.350000F, 11.820000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(93, 2).addBox(-1.700000F, -12.180000F, 5.400000F, 3.400000F, 0.360000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(-1.700000F, -12.180000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            .texOffs(104, 2).addBox(1.350000F, -12.180000F, 4.650000F, 0.350000F, 0.360000F, 0.750000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        attachments.addOrReplaceChild("attachments_r0", CubeListBuilder.create()
            .texOffs(110, 2).addBox(-3.100000F, 11.000000F, -5.250000F, 6.200000F, 2.000000F, 0.600000F, new CubeDeformation(0F))
            .texOffs(110, 2).addBox(-3.100000F, -13.000000F, -5.250000F, 6.200000F, 2.000000F, 0.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        front_cap.addOrReplaceChild("front_cap_r0", CubeListBuilder.create()
            .texOffs(127, 2).addBox(-4.270000F, -27.450000F, -4.270000F, 8.540000F, 0.650000F, 8.540000F, new CubeDeformation(0F))
            .texOffs(165, 2).addBox(-2.600000F, -27.460000F, -1.100000F, 5.200000F, 0.009000F, 2.200000F, new CubeDeformation(0F))
            .texOffs(183, 2).addBox(-1.250000F, -27.470000F, -0.300000F, 2.500000F, 0.009000F, 0.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        back_cap.addOrReplaceChild("back_cap_r0", CubeListBuilder.create()
            .texOffs(127, 2).addBox(-4.270000F, 26.800000F, -4.270000F, 8.540000F, 0.650000F, 8.540000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        labels.addOrReplaceChild("labels_r0", CubeListBuilder.create()
            .texOffs(193, 2).addBox(4.651000F, -5.000000F, -1.400000F, 0.019000F, 10.000000F, 2.800000F, new CubeDeformation(0F))
            .texOffs(202, 2).addBox(4.671000F, -11.000000F, -0.140000F, 0.019000F, 5.000000F, 0.280000F, new CubeDeformation(0F))
            .texOffs(206, 2).addBox(4.671000F, -11.100000F, -0.550000F, 0.019000F, 0.500000F, 1.100000F, new CubeDeformation(0F))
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
