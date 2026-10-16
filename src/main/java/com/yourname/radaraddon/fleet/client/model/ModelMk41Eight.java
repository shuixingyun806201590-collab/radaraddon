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
public class ModelMk41Eight<T extends Entity> extends EntityModel<T> implements FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/mk41_eight"), "main");
    private final ModelPart root;
    @Override public ModelPart fleetRoot() { return root; }
    public ModelMk41Eight(ModelPart bakedRoot) { root = bakedRoot.getChild("mk41_eight"); }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("mk41_eight", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition frame = root.addOrReplaceChild("frame", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition uptake = root.addOrReplaceChild("uptake", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cells = root.addOrReplaceChild("cells", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_1 = root.addOrReplaceChild("hatch_1", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hinges = root.addOrReplaceChild("hinges", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_2 = root.addOrReplaceChild("hatch_2", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_3 = root.addOrReplaceChild("hatch_3", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_4 = root.addOrReplaceChild("hatch_4", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_5 = root.addOrReplaceChild("hatch_5", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_6 = root.addOrReplaceChild("hatch_6", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_7 = root.addOrReplaceChild("hatch_7", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition hatch_8 = root.addOrReplaceChild("hatch_8", CubeListBuilder.create(), PartPose.ZERO);
        frame.addOrReplaceChild("frame_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-27.650000F, -121.600000F, -20.770000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(-27.650000F, -121.600000F, 19.870000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(26.750000F, -121.600000F, -20.770000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(2, 2).addBox(26.750000F, -121.600000F, 19.870000F, 0.900000F, 121.600000F, 0.900000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -0.800000F, -20.720000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -0.800000F, 19.920000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(-27.600000F, -0.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(26.800000F, -0.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -30.800000F, -20.720000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -30.800000F, 19.920000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(-27.600000F, -30.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(26.800000F, -30.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -60.800000F, -20.720000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -60.800000F, 19.920000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(-27.600000F, -60.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(26.800000F, -60.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -90.800000F, -20.720000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -90.800000F, 19.920000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(-27.600000F, -90.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(26.800000F, -90.800000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -121.400000F, -20.720000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(9, 2).addBox(-27.200000F, -121.400000F, 19.920000F, 54.400000F, 0.800000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(-27.600000F, -121.400000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            .texOffs(123, 2).addBox(26.800000F, -121.400000F, -20.320000F, 0.800000F, 0.800000F, 40.640000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        uptake.addOrReplaceChild("uptake_r0", CubeListBuilder.create()
            .texOffs(209, 2).addBox(-25.800000F, -120.600000F, -3.700000F, 51.600000F, 120.600000F, 7.400000F, new CubeDeformation(0F))
            .texOffs(330, 2).addBox(-26.000000F, -122.100000F, -3.900000F, 52.000000F, 1.500000F, 7.800000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-24.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-21.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-18.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-15.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-12.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-9.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-6.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(-3.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(0.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(3.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(6.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(9.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(12.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(15.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(18.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(21.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            .texOffs(453, 2).addBox(24.000000F, -122.180000F, -3.200000F, 1.600000F, 0.080000F, 6.400000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cells.addOrReplaceChild("cells_r0", CubeListBuilder.create()
            .texOffs(472, 2).addBox(-25.200000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-24.950000F, -121.600000F, -19.430000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(-13.700000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-24.950000F, -121.600000F, -6.030000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(-24.900000F, -0.500000F, -19.080000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(-12.400000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-12.150000F, -121.600000F, -19.430000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(-0.900000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-12.150000F, -121.600000F, -6.030000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(-12.100000F, -0.500000F, -19.080000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(0.400000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(0.650000F, -121.600000F, -19.430000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(11.900000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(0.650000F, -121.600000F, -6.030000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(0.700000F, -0.500000F, -19.080000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(13.200000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(13.450000F, -121.600000F, -19.430000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(24.700000F, -121.600000F, -19.180000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(13.450000F, -121.600000F, -6.030000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(13.500000F, -0.500000F, -19.080000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(-25.200000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-24.950000F, -121.600000F, 5.530000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(-13.700000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-24.950000F, -121.600000F, 18.930000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(-24.900000F, -0.500000F, 5.880000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(-12.400000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-12.150000F, -121.600000F, 5.530000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(-0.900000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(-12.150000F, -121.600000F, 18.930000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(-12.100000F, -0.500000F, 5.880000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(0.400000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(0.650000F, -121.600000F, 5.530000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(11.900000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(0.650000F, -121.600000F, 18.930000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(0.700000F, -0.500000F, 5.880000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(13.200000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(13.450000F, -121.600000F, 5.530000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(472, 2).addBox(24.700000F, -121.600000F, 5.780000F, 0.500000F, 121.600000F, 13.400000F, new CubeDeformation(0F))
            .texOffs(2, 140).addBox(13.450000F, -121.600000F, 18.930000F, 11.500000F, 121.600000F, 0.500000F, new CubeDeformation(0F))
            .texOffs(29, 140).addBox(13.500000F, -0.500000F, 5.880000F, 11.400000F, 0.500000F, 13.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_1.addOrReplaceChild("hatch_1_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(-24.900000F, -122.250000F, -19.380000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(-24.100000F, -122.320000F, -18.380000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(-20.800000F, -122.350000F, -13.130000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-22.550000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-16.550000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hinges.addOrReplaceChild("hinges_r0", CubeListBuilder.create()
            .texOffs(195, 140).addBox(-22.700000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(-16.700000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(-9.900000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(-3.900000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(2.900000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(8.900000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(15.700000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(21.700000F, -122.300000F, -19.730000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(-22.700000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(-16.700000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(-9.900000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(-3.900000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(2.900000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(8.900000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(15.700000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            .texOffs(195, 140).addBox(21.700000F, -122.300000F, 19.030000F, 1.000000F, 0.800000F, 0.700000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_2.addOrReplaceChild("hatch_2_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(-12.100000F, -122.250000F, -19.380000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(-11.300000F, -122.320000F, -18.380000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(-8.000000F, -122.350000F, -13.130000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-9.750000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-3.750000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_3.addOrReplaceChild("hatch_3_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(0.700000F, -122.250000F, -19.380000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(1.500000F, -122.320000F, -18.380000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(4.800000F, -122.350000F, -13.130000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(3.050000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(9.050000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_4.addOrReplaceChild("hatch_4_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(13.500000F, -122.250000F, -19.380000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(14.300000F, -122.320000F, -18.380000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(17.600000F, -122.350000F, -13.130000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(15.850000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(21.850000F, -122.650000F, -13.380000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_5.addOrReplaceChild("hatch_5_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(-24.900000F, -122.250000F, 5.580000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(-24.100000F, -122.320000F, 6.580000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(-20.800000F, -122.350000F, 11.830000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-22.550000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-16.550000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_6.addOrReplaceChild("hatch_6_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(-12.100000F, -122.250000F, 5.580000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(-11.300000F, -122.320000F, 6.580000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(-8.000000F, -122.350000F, 11.830000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-9.750000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(-3.750000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_7.addOrReplaceChild("hatch_7_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(0.700000F, -122.250000F, 5.580000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(1.500000F, -122.320000F, 6.580000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(4.800000F, -122.350000F, 11.830000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(3.050000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(9.050000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        hatch_8.addOrReplaceChild("hatch_8_r0", CubeListBuilder.create()
            .texOffs(82, 140).addBox(13.500000F, -122.250000F, 5.580000F, 11.400000F, 0.650000F, 13.800000F, new CubeDeformation(0F))
            .texOffs(136, 140).addBox(14.300000F, -122.320000F, 6.580000F, 9.800000F, 0.070000F, 11.800000F, new CubeDeformation(0F))
            .texOffs(183, 140).addBox(17.600000F, -122.350000F, 11.830000F, 3.200000F, 0.025000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(15.850000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(202, 140).addBox(21.850000F, -122.650000F, 11.580000F, 0.700000F, 0.330000F, 1.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        return LayerDefinition.create(mesh, 512, 512);
    }
    public void setHatchOpen(int cell, float amount) {
        float t=Math.max(0,Math.min(1,amount));
        switch(cell) {
            case 1 -> {
                ModelPart p=root.getChild("hatch_1");
                float a=t*1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+-19.3800000F*s; p.z=-19.3800000F*(1-c)- -121.9000000F*s;
            }
            case 2 -> {
                ModelPart p=root.getChild("hatch_2");
                float a=t*1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+-19.3800000F*s; p.z=-19.3800000F*(1-c)- -121.9000000F*s;
            }
            case 3 -> {
                ModelPart p=root.getChild("hatch_3");
                float a=t*1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+-19.3800000F*s; p.z=-19.3800000F*(1-c)- -121.9000000F*s;
            }
            case 4 -> {
                ModelPart p=root.getChild("hatch_4");
                float a=t*1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+-19.3800000F*s; p.z=-19.3800000F*(1-c)- -121.9000000F*s;
            }
            case 5 -> {
                ModelPart p=root.getChild("hatch_5");
                float a=t*-1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+19.3800000F*s; p.z=19.3800000F*(1-c)- -121.9000000F*s;
            }
            case 6 -> {
                ModelPart p=root.getChild("hatch_6");
                float a=t*-1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+19.3800000F*s; p.z=19.3800000F*(1-c)- -121.9000000F*s;
            }
            case 7 -> {
                ModelPart p=root.getChild("hatch_7");
                float a=t*-1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+19.3800000F*s; p.z=19.3800000F*(1-c)- -121.9000000F*s;
            }
            case 8 -> {
                ModelPart p=root.getChild("hatch_8");
                float a=t*-1.8325957F, c=(float)Math.cos(a), s=(float)Math.sin(a);
                p.xRot=a; p.y=-121.9000000F*(1-c)+19.3800000F*s; p.z=19.3800000F*(1-c)- -121.9000000F*s;
            }
            default -> {}
        }
    }
    @Override public void setupAnim(T entity, float a, float b, float c, float yaw, float pitch) {}
    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {
        root.render(pose, buffer, light, overlay, r, g, b, a);
    }
}
