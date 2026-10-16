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
public class ModelMk41Single<T extends Entity> extends EntityModel<T> implements FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/mk41_single"), "main");
    private final ModelPart root;
    @Override public ModelPart fleetRoot() { return root; }
    public ModelMk41Single(ModelPart bakedRoot) { root = bakedRoot.getChild("mk41_single"); }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("mk41_single", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition frame = root.addOrReplaceChild("frame", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cells = root.addOrReplaceChild("cells", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_1 = root.addOrReplaceChild("hatch_1", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hinges = root.addOrReplaceChild("hinges", CubeListBuilder.create(), PartPose.ZERO);
        frame.addOrReplaceChild("frame_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-8.450000F, -121.600000F, -9.450000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(-8.450000F, -121.600000F, 8.550000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(7.550000F, -121.600000F, -9.450000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(7.550000F, -121.600000F, 8.550000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -0.800000F, -9.400000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -0.800000F, 8.600000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-8.400000F, -0.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(7.600000F, -0.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -30.800000F, -9.400000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -30.800000F, 8.600000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-8.400000F, -30.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(7.600000F, -30.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -60.800000F, -9.400000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -60.800000F, 8.600000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-8.400000F, -60.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(7.600000F, -60.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -90.800000F, -9.400000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -90.800000F, 8.600000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-8.400000F, -90.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(7.600000F, -90.800000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -121.400000F, -9.400000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-8.000000F, -121.400000F, 8.600000F, 16.000000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-8.400000F, -121.400000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(7.600000F, -121.400000F, -9.000000F, 0.800000F, 0.800000F, 18.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cells.addOrReplaceChild("cells_r0", CubeListBuilder.create()
            .texOffs(87, 2).addBox(-6.000000F, -121.600000F, -6.700000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(118, 2).addBox(-5.750000F, -121.600000F, -6.950000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(87, 2).addBox(5.500000F, -121.600000F, -6.700000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(118, 2).addBox(-5.750000F, -121.600000F, 6.450000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(145, 2).addBox(-5.700000F, -0.500000F, -6.600000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_1.addOrReplaceChild("hatch_1_r0", CubeListBuilder.create()
            .texOffs(198, 2).addBox(-5.700000F, -122.250000F, -6.900000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(252, 2).addBox(-4.900000F, -122.320000F, -5.900000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(299, 2).addBox(-1.600000F, -122.350000F, -0.650000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(318, 2).addBox(-3.350000F, -122.650000F, -0.900000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(318, 2).addBox(2.650000F, -122.650000F, -0.900000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hinges.addOrReplaceChild("hinges_r0", CubeListBuilder.create()
            .texOffs(311, 2).addBox(-3.500000F, -122.300000F, 6.550000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(311, 2).addBox(2.500000F, -122.300000F, 6.550000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        return LayerDefinition.create(mesh, 512, 512);
    }
    public void setHatchOpen(int cell, float amount) {
        float t=Math.max(0,Math.min(1,amount));
        switch(cell) {
            case 1 -> {
                ModelPart p=root.getChild("hatch_1");
                float a=t*-1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+6.9000000F*s; p.z=6.9000000F*(1-c)- -121.9000000F*s;
            }
            default -> {}
        }
    }
    @Override public void setupAnim(T entity, float a, float b, float c, float yaw, float pitch) {}
    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {
        root.render(pose, buffer, light, overlay, r, g, b, a);
    }
}
