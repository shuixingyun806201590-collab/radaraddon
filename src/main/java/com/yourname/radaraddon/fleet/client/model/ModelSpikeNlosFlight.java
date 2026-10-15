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
public class ModelSpikeNlosFlight<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/spike"), "main");
    private final ModelPart root;
    public ModelSpikeNlosFlight(ModelPart bakedRoot) { root = bakedRoot.getChild("flight"); }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("flight", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition airframe = root.addOrReplaceChild("airframe", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition seeker = root.addOrReplaceChild("seeker", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition main_wing_1 = root.addOrReplaceChild("main_wing_1", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tail_fin_1 = root.addOrReplaceChild("tail_fin_1", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition main_wing_2 = root.addOrReplaceChild("main_wing_2", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tail_fin_2 = root.addOrReplaceChild("tail_fin_2", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition main_wing_3 = root.addOrReplaceChild("main_wing_3", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tail_fin_3 = root.addOrReplaceChild("tail_fin_3", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition main_wing_4 = root.addOrReplaceChild("main_wing_4", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tail_fin_4 = root.addOrReplaceChild("tail_fin_4", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition details = root.addOrReplaceChild("details", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tail = root.addOrReplaceChild("tail", CubeListBuilder.create(), PartPose.ZERO);
        airframe.addOrReplaceChild("airframe_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-2.500000F, 9.000000F, -1.035534F, 5.000000F, 14.000000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(20, 2).addBox(-1.035534F, 9.000000F, -2.500000F, 2.071068F, 14.000000F, 5.000000F, new CubeDeformation(0F))
            .texOffs(50, 2).addBox(-2.500000F, -20.500000F, -1.035534F, 5.000000F, 29.500000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(68, 2).addBox(-1.035534F, -20.500000F, -2.500000F, 2.071068F, 29.500000F, 5.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        airframe.addOrReplaceChild("airframe_r45", CubeListBuilder.create()
            .texOffs(38, 2).addBox(-1.035534F, 9.000000F, 0.428932F, 2.071068F, 14.000000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(38, 2).addBox(0.428932F, 9.000000F, -1.035534F, 2.071068F, 14.000000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(38, 2).addBox(-2.500000F, 9.000000F, -1.035534F, 2.071068F, 14.000000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(38, 2).addBox(-1.035534F, 9.000000F, -2.500000F, 2.071068F, 14.000000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(86, 2).addBox(-1.035534F, -20.500000F, 0.428932F, 2.071068F, 29.500000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(86, 2).addBox(0.428932F, -20.500000F, -1.035534F, 2.071068F, 29.500000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(86, 2).addBox(-2.500000F, -20.500000F, -1.035534F, 2.071068F, 29.500000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(86, 2).addBox(-1.035534F, -20.500000F, -2.500000F, 2.071068F, 29.500000F, 2.071068F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        seeker.addOrReplaceChild("seeker_r0", CubeListBuilder.create()
            .texOffs(98, 2).addBox(-2.510000F, -21.000000F, -1.039676F, 5.020000F, 0.500000F, 2.079352F, new CubeDeformation(0F))
            .texOffs(116, 2).addBox(-1.039676F, -21.000000F, -2.510000F, 2.079352F, 0.500000F, 5.020000F, new CubeDeformation(0F))
            .texOffs(146, 2).addBox(-2.520000F, -21.500000F, -1.043818F, 5.040000F, 0.500000F, 2.087636F, new CubeDeformation(0F))
            .texOffs(164, 2).addBox(-1.043818F, -21.500000F, -2.520000F, 2.087636F, 0.500000F, 5.040000F, new CubeDeformation(0F))
            .texOffs(194, 2).addBox(-2.517354F, -21.850000F, -1.042722F, 5.034708F, 0.350000F, 2.085444F, new CubeDeformation(0F))
            .texOffs(212, 2).addBox(-1.042722F, -21.850000F, -2.517354F, 2.085444F, 0.350000F, 5.034708F, new CubeDeformation(0F))
            .texOffs(2, 40).addBox(-2.496087F, -22.200000F, -1.033913F, 4.992173F, 0.350000F, 2.067826F, new CubeDeformation(0F))
            .texOffs(20, 40).addBox(-1.033913F, -22.200000F, -2.496087F, 2.067826F, 0.350000F, 4.992173F, new CubeDeformation(0F))
            .texOffs(50, 40).addBox(-2.452998F, -22.550000F, -1.016065F, 4.905996F, 0.350000F, 2.032130F, new CubeDeformation(0F))
            .texOffs(67, 40).addBox(-1.016065F, -22.550000F, -2.452998F, 2.032130F, 0.350000F, 4.905996F, new CubeDeformation(0F))
            .texOffs(96, 40).addBox(-2.386908F, -22.900000F, -0.988690F, 4.773815F, 0.350000F, 1.977379F, new CubeDeformation(0F))
            .texOffs(113, 40).addBox(-0.988690F, -22.900000F, -2.386908F, 1.977379F, 0.350000F, 4.773815F, new CubeDeformation(0F))
            .texOffs(141, 40).addBox(-2.295829F, -23.250000F, -0.950964F, 4.591659F, 0.350000F, 1.901927F, new CubeDeformation(0F))
            .texOffs(157, 40).addBox(-0.950964F, -23.250000F, -2.295829F, 1.901927F, 0.350000F, 4.591659F, new CubeDeformation(0F))
            .texOffs(184, 40).addBox(-2.176629F, -23.600000F, -0.901589F, 4.353257F, 0.350000F, 1.803178F, new CubeDeformation(0F))
            .texOffs(200, 40).addBox(-0.901589F, -23.600000F, -2.176629F, 1.803178F, 0.350000F, 4.353257F, new CubeDeformation(0F))
            .texOffs(227, 40).addBox(-2.024344F, -23.950000F, -0.838511F, 4.048688F, 0.350000F, 1.677021F, new CubeDeformation(0F))
            .texOffs(242, 40).addBox(-0.838511F, -23.950000F, -2.024344F, 1.677021F, 0.350000F, 4.048688F, new CubeDeformation(0F))
            .texOffs(12, 49).addBox(-1.830738F, -24.300000F, -0.758316F, 3.661475F, 0.350000F, 1.516633F, new CubeDeformation(0F))
            .texOffs(26, 49).addBox(-0.758316F, -24.300000F, -1.830738F, 1.516633F, 0.350000F, 3.661475F, new CubeDeformation(0F))
            .texOffs(50, 49).addBox(-1.580699F, -24.650000F, -0.654747F, 3.161397F, 0.350000F, 1.309494F, new CubeDeformation(0F))
            .texOffs(62, 49).addBox(-0.654747F, -24.650000F, -1.580699F, 1.309494F, 0.350000F, 3.161397F, new CubeDeformation(0F))
            .texOffs(83, 49).addBox(-1.430000F, -24.780000F, -0.592325F, 2.860000F, 0.130000F, 1.184651F, new CubeDeformation(0F))
            .texOffs(95, 49).addBox(-0.592325F, -24.780000F, -1.430000F, 1.184651F, 0.130000F, 2.860000F, new CubeDeformation(0F))
            .texOffs(115, 49).addBox(-1.250000F, -24.820000F, -0.517767F, 2.500000F, 0.040000F, 1.035534F, new CubeDeformation(0F))
            .texOffs(126, 49).addBox(-0.517767F, -24.820000F, -1.250000F, 1.035534F, 0.040000F, 2.500000F, new CubeDeformation(0F))
            .texOffs(145, 49).addBox(-0.620000F, -24.826000F, 0.450000F, 0.800000F, 0.005000F, 0.230000F, new CubeDeformation(0F))
            .texOffs(32, 99).addBox(0.200000F, -24.825000F, -0.600000F, 0.450000F, 0.004000F, 0.180000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        seeker.addOrReplaceChild("seeker_r45", CubeListBuilder.create()
            .texOffs(134, 2).addBox(-1.039676F, -21.000000F, 0.430648F, 2.079352F, 0.500000F, 2.079352F, new CubeDeformation(0F))
            .texOffs(134, 2).addBox(0.430648F, -21.000000F, -1.039676F, 2.079352F, 0.500000F, 2.079352F, new CubeDeformation(0F))
            .texOffs(134, 2).addBox(-2.510000F, -21.000000F, -1.039676F, 2.079352F, 0.500000F, 2.079352F, new CubeDeformation(0F))
            .texOffs(134, 2).addBox(-1.039676F, -21.000000F, -2.510000F, 2.079352F, 0.500000F, 2.079352F, new CubeDeformation(0F))
            .texOffs(182, 2).addBox(-1.043818F, -21.500000F, 0.432364F, 2.087636F, 0.500000F, 2.087636F, new CubeDeformation(0F))
            .texOffs(182, 2).addBox(0.432364F, -21.500000F, -1.043818F, 2.087636F, 0.500000F, 2.087636F, new CubeDeformation(0F))
            .texOffs(182, 2).addBox(-2.520000F, -21.500000F, -1.043818F, 2.087636F, 0.500000F, 2.087636F, new CubeDeformation(0F))
            .texOffs(182, 2).addBox(-1.043818F, -21.500000F, -2.520000F, 2.087636F, 0.500000F, 2.087636F, new CubeDeformation(0F))
            .texOffs(230, 2).addBox(-1.042722F, -21.850000F, 0.431910F, 2.085444F, 0.350000F, 2.085444F, new CubeDeformation(0F))
            .texOffs(230, 2).addBox(0.431910F, -21.850000F, -1.042722F, 2.085444F, 0.350000F, 2.085444F, new CubeDeformation(0F))
            .texOffs(230, 2).addBox(-2.517354F, -21.850000F, -1.042722F, 2.085444F, 0.350000F, 2.085444F, new CubeDeformation(0F))
            .texOffs(230, 2).addBox(-1.042722F, -21.850000F, -2.517354F, 2.085444F, 0.350000F, 2.085444F, new CubeDeformation(0F))
            .texOffs(38, 40).addBox(-1.033913F, -22.200000F, 0.428261F, 2.067826F, 0.350000F, 2.067826F, new CubeDeformation(0F))
            .texOffs(38, 40).addBox(0.428261F, -22.200000F, -1.033913F, 2.067826F, 0.350000F, 2.067826F, new CubeDeformation(0F))
            .texOffs(38, 40).addBox(-2.496087F, -22.200000F, -1.033913F, 2.067826F, 0.350000F, 2.067826F, new CubeDeformation(0F))
            .texOffs(38, 40).addBox(-1.033913F, -22.200000F, -2.496087F, 2.067826F, 0.350000F, 2.067826F, new CubeDeformation(0F))
            .texOffs(84, 40).addBox(-1.016065F, -22.550000F, 0.420868F, 2.032130F, 0.350000F, 2.032130F, new CubeDeformation(0F))
            .texOffs(84, 40).addBox(0.420868F, -22.550000F, -1.016065F, 2.032130F, 0.350000F, 2.032130F, new CubeDeformation(0F))
            .texOffs(84, 40).addBox(-2.452998F, -22.550000F, -1.016065F, 2.032130F, 0.350000F, 2.032130F, new CubeDeformation(0F))
            .texOffs(84, 40).addBox(-1.016065F, -22.550000F, -2.452998F, 2.032130F, 0.350000F, 2.032130F, new CubeDeformation(0F))
            .texOffs(130, 40).addBox(-0.988690F, -22.900000F, 0.409529F, 1.977379F, 0.350000F, 1.977379F, new CubeDeformation(0F))
            .texOffs(130, 40).addBox(0.409529F, -22.900000F, -0.988690F, 1.977379F, 0.350000F, 1.977379F, new CubeDeformation(0F))
            .texOffs(130, 40).addBox(-2.386908F, -22.900000F, -0.988690F, 1.977379F, 0.350000F, 1.977379F, new CubeDeformation(0F))
            .texOffs(130, 40).addBox(-0.988690F, -22.900000F, -2.386908F, 1.977379F, 0.350000F, 1.977379F, new CubeDeformation(0F))
            .texOffs(173, 40).addBox(-0.950964F, -23.250000F, 0.393902F, 1.901927F, 0.350000F, 1.901927F, new CubeDeformation(0F))
            .texOffs(173, 40).addBox(0.393902F, -23.250000F, -0.950964F, 1.901927F, 0.350000F, 1.901927F, new CubeDeformation(0F))
            .texOffs(173, 40).addBox(-2.295829F, -23.250000F, -0.950964F, 1.901927F, 0.350000F, 1.901927F, new CubeDeformation(0F))
            .texOffs(173, 40).addBox(-0.950964F, -23.250000F, -2.295829F, 1.901927F, 0.350000F, 1.901927F, new CubeDeformation(0F))
            .texOffs(216, 40).addBox(-0.901589F, -23.600000F, 0.373450F, 1.803178F, 0.350000F, 1.803178F, new CubeDeformation(0F))
            .texOffs(216, 40).addBox(0.373450F, -23.600000F, -0.901589F, 1.803178F, 0.350000F, 1.803178F, new CubeDeformation(0F))
            .texOffs(216, 40).addBox(-2.176629F, -23.600000F, -0.901589F, 1.803178F, 0.350000F, 1.803178F, new CubeDeformation(0F))
            .texOffs(216, 40).addBox(-0.901589F, -23.600000F, -2.176629F, 1.803178F, 0.350000F, 1.803178F, new CubeDeformation(0F))
            .texOffs(2, 49).addBox(-0.838511F, -23.950000F, 0.347322F, 1.677021F, 0.350000F, 1.677021F, new CubeDeformation(0F))
            .texOffs(2, 49).addBox(0.347322F, -23.950000F, -0.838511F, 1.677021F, 0.350000F, 1.677021F, new CubeDeformation(0F))
            .texOffs(2, 49).addBox(-2.024344F, -23.950000F, -0.838511F, 1.677021F, 0.350000F, 1.677021F, new CubeDeformation(0F))
            .texOffs(2, 49).addBox(-0.838511F, -23.950000F, -2.024344F, 1.677021F, 0.350000F, 1.677021F, new CubeDeformation(0F))
            .texOffs(40, 49).addBox(-0.758316F, -24.300000F, 0.314105F, 1.516633F, 0.350000F, 1.516633F, new CubeDeformation(0F))
            .texOffs(40, 49).addBox(0.314105F, -24.300000F, -0.758316F, 1.516633F, 0.350000F, 1.516633F, new CubeDeformation(0F))
            .texOffs(40, 49).addBox(-1.830738F, -24.300000F, -0.758316F, 1.516633F, 0.350000F, 1.516633F, new CubeDeformation(0F))
            .texOffs(40, 49).addBox(-0.758316F, -24.300000F, -1.830738F, 1.516633F, 0.350000F, 1.516633F, new CubeDeformation(0F))
            .texOffs(74, 49).addBox(-0.654747F, -24.650000F, 0.271205F, 1.309494F, 0.350000F, 1.309494F, new CubeDeformation(0F))
            .texOffs(74, 49).addBox(0.271205F, -24.650000F, -0.654747F, 1.309494F, 0.350000F, 1.309494F, new CubeDeformation(0F))
            .texOffs(74, 49).addBox(-1.580699F, -24.650000F, -0.654747F, 1.309494F, 0.350000F, 1.309494F, new CubeDeformation(0F))
            .texOffs(74, 49).addBox(-0.654747F, -24.650000F, -1.580699F, 1.309494F, 0.350000F, 1.309494F, new CubeDeformation(0F))
            .texOffs(107, 49).addBox(-0.592325F, -24.780000F, 0.245349F, 1.184651F, 0.130000F, 1.184651F, new CubeDeformation(0F))
            .texOffs(107, 49).addBox(0.245349F, -24.780000F, -0.592325F, 1.184651F, 0.130000F, 1.184651F, new CubeDeformation(0F))
            .texOffs(107, 49).addBox(-1.430000F, -24.780000F, -0.592325F, 1.184651F, 0.130000F, 1.184651F, new CubeDeformation(0F))
            .texOffs(107, 49).addBox(-0.592325F, -24.780000F, -1.430000F, 1.184651F, 0.130000F, 1.184651F, new CubeDeformation(0F))
            .texOffs(137, 49).addBox(-0.517767F, -24.820000F, 0.214466F, 1.035534F, 0.040000F, 1.035534F, new CubeDeformation(0F))
            .texOffs(137, 49).addBox(0.214466F, -24.820000F, -0.517767F, 1.035534F, 0.040000F, 1.035534F, new CubeDeformation(0F))
            .texOffs(137, 49).addBox(-1.250000F, -24.820000F, -0.517767F, 1.035534F, 0.040000F, 1.035534F, new CubeDeformation(0F))
            .texOffs(137, 49).addBox(-0.517767F, -24.820000F, -1.250000F, 1.035534F, 0.040000F, 1.035534F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        root.addOrReplaceChild("main_wing_1_hinge", CubeListBuilder.create()
            .texOffs(151, 49).addBox(2.280000F, 3.400000F, -0.420000F, 0.490000F, 5.700000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(157, 49).addBox(2.900000F, 3.700000F, -0.420000F, 0.250000F, 5.100000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 7.950000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 4.450000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        main_wing_1.addOrReplaceChild("main_wing_1_r45", CubeListBuilder.create()
            .texOffs(163, 49).addBox(3.150000F, 3.950000F, -0.160000F, 12.950000F, 4.550000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(193, 49).addBox(3.150000F, 3.950000F, -0.166000F, 12.950000F, 0.170000F, 0.332000F, new CubeDeformation(0F))
            .texOffs(223, 49).addBox(16.100000F, 3.955500F, -0.160000F, 0.230000F, 4.539000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(228, 49).addBox(16.330000F, 3.999500F, -0.160000F, 0.230000F, 4.451000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(233, 49).addBox(16.560000F, 4.087500F, -0.160000F, 0.230000F, 4.275000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(238, 49).addBox(16.790000F, 4.219500F, -0.160000F, 0.230000F, 4.011000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(243, 49).addBox(17.020000F, 4.395500F, -0.160000F, 0.230000F, 3.659000F, 0.320000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        root.addOrReplaceChild("tail_fin_1_hinge", CubeListBuilder.create()
            .texOffs(2, 59).addBox(2.300000F, 18.000000F, -0.310000F, 0.550000F, 4.200000F, 0.620000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        tail_fin_1.addOrReplaceChild("tail_fin_1_r45", CubeListBuilder.create()
            .texOffs(8, 59).addBox(2.700000F, 18.033333F, -0.140000F, 0.580000F, 3.812500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(13, 59).addBox(3.280000F, 18.100000F, -0.140000F, 0.580000F, 3.637500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(18, 59).addBox(3.860000F, 18.166667F, -0.140000F, 0.580000F, 3.462500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(23, 59).addBox(4.440000F, 18.233333F, -0.140000F, 0.580000F, 3.287500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(28, 59).addBox(5.020000F, 18.300000F, -0.140000F, 0.580000F, 3.112500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(33, 59).addBox(5.600000F, 18.366667F, -0.140000F, 0.580000F, 2.937500F, 0.280000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        root.addOrReplaceChild("main_wing_2_hinge", CubeListBuilder.create()
            .texOffs(151, 49).addBox(2.280000F, 3.400000F, -0.420000F, 0.490000F, 5.700000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(157, 49).addBox(2.900000F, 3.700000F, -0.420000F, 0.250000F, 5.100000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 7.950000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 4.450000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        main_wing_2.addOrReplaceChild("main_wing_2_r135", CubeListBuilder.create()
            .texOffs(163, 49).addBox(3.150000F, 3.950000F, -0.160000F, 12.950000F, 4.550000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(193, 49).addBox(3.150000F, 3.950000F, -0.166000F, 12.950000F, 0.170000F, 0.332000F, new CubeDeformation(0F))
            .texOffs(223, 49).addBox(16.100000F, 3.955500F, -0.160000F, 0.230000F, 4.539000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(228, 49).addBox(16.330000F, 3.999500F, -0.160000F, 0.230000F, 4.451000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(233, 49).addBox(16.560000F, 4.087500F, -0.160000F, 0.230000F, 4.275000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(238, 49).addBox(16.790000F, 4.219500F, -0.160000F, 0.230000F, 4.011000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(243, 49).addBox(17.020000F, 4.395500F, -0.160000F, 0.230000F, 3.659000F, 0.320000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        root.addOrReplaceChild("tail_fin_2_hinge", CubeListBuilder.create()
            .texOffs(2, 59).addBox(2.300000F, 18.000000F, -0.310000F, 0.550000F, 4.200000F, 0.620000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        tail_fin_2.addOrReplaceChild("tail_fin_2_r135", CubeListBuilder.create()
            .texOffs(8, 59).addBox(2.700000F, 18.033333F, -0.140000F, 0.580000F, 3.812500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(13, 59).addBox(3.280000F, 18.100000F, -0.140000F, 0.580000F, 3.637500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(18, 59).addBox(3.860000F, 18.166667F, -0.140000F, 0.580000F, 3.462500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(23, 59).addBox(4.440000F, 18.233333F, -0.140000F, 0.580000F, 3.287500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(28, 59).addBox(5.020000F, 18.300000F, -0.140000F, 0.580000F, 3.112500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(33, 59).addBox(5.600000F, 18.366667F, -0.140000F, 0.580000F, 2.937500F, 0.280000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        root.addOrReplaceChild("main_wing_3_hinge", CubeListBuilder.create()
            .texOffs(151, 49).addBox(2.280000F, 3.400000F, -0.420000F, 0.490000F, 5.700000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(157, 49).addBox(2.900000F, 3.700000F, -0.420000F, 0.250000F, 5.100000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 7.950000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 4.450000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        main_wing_3.addOrReplaceChild("main_wing_3_r225", CubeListBuilder.create()
            .texOffs(163, 49).addBox(3.150000F, 3.950000F, -0.160000F, 12.950000F, 4.550000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(193, 49).addBox(3.150000F, 3.950000F, -0.166000F, 12.950000F, 0.170000F, 0.332000F, new CubeDeformation(0F))
            .texOffs(223, 49).addBox(16.100000F, 3.955500F, -0.160000F, 0.230000F, 4.539000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(228, 49).addBox(16.330000F, 3.999500F, -0.160000F, 0.230000F, 4.451000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(233, 49).addBox(16.560000F, 4.087500F, -0.160000F, 0.230000F, 4.275000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(238, 49).addBox(16.790000F, 4.219500F, -0.160000F, 0.230000F, 4.011000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(243, 49).addBox(17.020000F, 4.395500F, -0.160000F, 0.230000F, 3.659000F, 0.320000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        root.addOrReplaceChild("tail_fin_3_hinge", CubeListBuilder.create()
            .texOffs(2, 59).addBox(2.300000F, 18.000000F, -0.310000F, 0.550000F, 4.200000F, 0.620000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        tail_fin_3.addOrReplaceChild("tail_fin_3_r225", CubeListBuilder.create()
            .texOffs(8, 59).addBox(2.700000F, 18.033333F, -0.140000F, 0.580000F, 3.812500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(13, 59).addBox(3.280000F, 18.100000F, -0.140000F, 0.580000F, 3.637500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(18, 59).addBox(3.860000F, 18.166667F, -0.140000F, 0.580000F, 3.462500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(23, 59).addBox(4.440000F, 18.233333F, -0.140000F, 0.580000F, 3.287500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(28, 59).addBox(5.020000F, 18.300000F, -0.140000F, 0.580000F, 3.112500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(33, 59).addBox(5.600000F, 18.366667F, -0.140000F, 0.580000F, 2.937500F, 0.280000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        root.addOrReplaceChild("main_wing_4_hinge", CubeListBuilder.create()
            .texOffs(151, 49).addBox(2.280000F, 3.400000F, -0.420000F, 0.490000F, 5.700000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(157, 49).addBox(2.900000F, 3.700000F, -0.420000F, 0.250000F, 5.100000F, 0.840000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 7.950000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(248, 49).addBox(2.920000F, 4.450000F, -0.500000F, 0.200000F, 0.300000F, 1.000000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        main_wing_4.addOrReplaceChild("main_wing_4_r315", CubeListBuilder.create()
            .texOffs(163, 49).addBox(3.150000F, 3.950000F, -0.160000F, 12.950000F, 4.550000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(193, 49).addBox(3.150000F, 3.950000F, -0.166000F, 12.950000F, 0.170000F, 0.332000F, new CubeDeformation(0F))
            .texOffs(223, 49).addBox(16.100000F, 3.955500F, -0.160000F, 0.230000F, 4.539000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(228, 49).addBox(16.330000F, 3.999500F, -0.160000F, 0.230000F, 4.451000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(233, 49).addBox(16.560000F, 4.087500F, -0.160000F, 0.230000F, 4.275000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(238, 49).addBox(16.790000F, 4.219500F, -0.160000F, 0.230000F, 4.011000F, 0.320000F, new CubeDeformation(0F))
            .texOffs(243, 49).addBox(17.020000F, 4.395500F, -0.160000F, 0.230000F, 3.659000F, 0.320000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        root.addOrReplaceChild("tail_fin_4_hinge", CubeListBuilder.create()
            .texOffs(2, 59).addBox(2.300000F, 18.000000F, -0.310000F, 0.550000F, 4.200000F, 0.620000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        tail_fin_4.addOrReplaceChild("tail_fin_4_r315", CubeListBuilder.create()
            .texOffs(8, 59).addBox(2.700000F, 18.033333F, -0.140000F, 0.580000F, 3.812500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(13, 59).addBox(3.280000F, 18.100000F, -0.140000F, 0.580000F, 3.637500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(18, 59).addBox(3.860000F, 18.166667F, -0.140000F, 0.580000F, 3.462500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(23, 59).addBox(4.440000F, 18.233333F, -0.140000F, 0.580000F, 3.287500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(28, 59).addBox(5.020000F, 18.300000F, -0.140000F, 0.580000F, 3.112500F, 0.280000F, new CubeDeformation(0F))
            .texOffs(33, 59).addBox(5.600000F, 18.366667F, -0.140000F, 0.580000F, 2.937500F, 0.280000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        details.addOrReplaceChild("details_r0", CubeListBuilder.create()
            .texOffs(38, 59).addBox(-0.340000F, -18.000000F, 2.420000F, 0.680000F, 36.000000F, 0.300000F, new CubeDeformation(0F))
            .texOffs(43, 59).addBox(-0.250000F, -19.100000F, 2.430000F, 0.500000F, 1.100000F, 0.180000F, new CubeDeformation(0F))
            .texOffs(48, 59).addBox(-2.508000F, -20.450000F, -1.038848F, 5.016000F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(66, 59).addBox(-1.038848F, -20.450000F, -2.508000F, 2.077695F, 0.100000F, 5.016000F, new CubeDeformation(0F))
            .texOffs(48, 59).addBox(-2.508000F, 16.700000F, -1.038848F, 5.016000F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(66, 59).addBox(-1.038848F, 16.700000F, -2.508000F, 2.077695F, 0.100000F, 5.016000F, new CubeDeformation(0F))
            .texOffs(229, 59).addBox(-2.507000F, -9.000000F, -1.038433F, 5.014000F, 0.100000F, 2.076867F, new CubeDeformation(0F))
            .texOffs(2, 99).addBox(-1.038433F, -9.000000F, -2.507000F, 2.076867F, 0.100000F, 5.014000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        details.addOrReplaceChild("details_r45", CubeListBuilder.create()
            .texOffs(84, 59).addBox(-1.038848F, -20.450000F, 0.430305F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(84, 59).addBox(0.430305F, -20.450000F, -1.038848F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(84, 59).addBox(-2.508000F, -20.450000F, -1.038848F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(84, 59).addBox(-1.038848F, -20.450000F, -2.508000F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(84, 59).addBox(-1.038848F, 16.700000F, 0.430305F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(84, 59).addBox(0.430305F, 16.700000F, -1.038848F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(84, 59).addBox(-2.508000F, 16.700000F, -1.038848F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(84, 59).addBox(-1.038848F, 16.700000F, -2.508000F, 2.077695F, 0.100000F, 2.077695F, new CubeDeformation(0F))
            .texOffs(20, 99).addBox(-1.038433F, -9.000000F, 0.430133F, 2.076867F, 0.100000F, 2.076867F, new CubeDeformation(0F))
            .texOffs(20, 99).addBox(0.430133F, -9.000000F, -1.038433F, 2.076867F, 0.100000F, 2.076867F, new CubeDeformation(0F))
            .texOffs(20, 99).addBox(-2.507000F, -9.000000F, -1.038433F, 2.076867F, 0.100000F, 2.076867F, new CubeDeformation(0F))
            .texOffs(20, 99).addBox(-1.038433F, -9.000000F, -2.507000F, 2.076867F, 0.100000F, 2.076867F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        tail.addOrReplaceChild("tail_r0", CubeListBuilder.create()
            .texOffs(96, 59).addBox(-2.500000F, 23.000000F, -1.035534F, 5.000000F, 1.700000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(114, 59).addBox(-1.035534F, 23.000000F, -2.500000F, 2.071068F, 1.700000F, 5.000000F, new CubeDeformation(0F))
            .texOffs(144, 59).addBox(-2.380000F, 24.700000F, -0.985828F, 4.760000F, 0.180000F, 1.971657F, new CubeDeformation(0F))
            .texOffs(161, 59).addBox(-0.985828F, 24.700000F, -2.380000F, 1.971657F, 0.180000F, 4.760000F, new CubeDeformation(0F))
            .texOffs(189, 59).addBox(-2.100000F, 24.880000F, -0.869848F, 4.200000F, 0.040000F, 1.739697F, new CubeDeformation(0F))
            .texOffs(204, 59).addBox(-0.869848F, 24.880000F, -2.100000F, 1.739697F, 0.040000F, 4.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        tail.addOrReplaceChild("tail_r45", CubeListBuilder.create()
            .texOffs(132, 59).addBox(-1.035534F, 23.000000F, 0.428932F, 2.071068F, 1.700000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(132, 59).addBox(0.428932F, 23.000000F, -1.035534F, 2.071068F, 1.700000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(132, 59).addBox(-2.500000F, 23.000000F, -1.035534F, 2.071068F, 1.700000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(132, 59).addBox(-1.035534F, 23.000000F, -2.500000F, 2.071068F, 1.700000F, 2.071068F, new CubeDeformation(0F))
            .texOffs(178, 59).addBox(-0.985828F, 24.700000F, 0.408343F, 1.971657F, 0.180000F, 1.971657F, new CubeDeformation(0F))
            .texOffs(178, 59).addBox(0.408343F, 24.700000F, -0.985828F, 1.971657F, 0.180000F, 1.971657F, new CubeDeformation(0F))
            .texOffs(178, 59).addBox(-2.380000F, 24.700000F, -0.985828F, 1.971657F, 0.180000F, 1.971657F, new CubeDeformation(0F))
            .texOffs(178, 59).addBox(-0.985828F, 24.700000F, -2.380000F, 1.971657F, 0.180000F, 1.971657F, new CubeDeformation(0F))
            .texOffs(219, 59).addBox(-0.869848F, 24.880000F, 0.360303F, 1.739697F, 0.040000F, 1.739697F, new CubeDeformation(0F))
            .texOffs(219, 59).addBox(0.360303F, 24.880000F, -0.869848F, 1.739697F, 0.040000F, 1.739697F, new CubeDeformation(0F))
            .texOffs(219, 59).addBox(-2.100000F, 24.880000F, -0.869848F, 1.739697F, 0.040000F, 1.739697F, new CubeDeformation(0F))
            .texOffs(219, 59).addBox(-0.869848F, 24.880000F, -2.100000F, 1.739697F, 0.040000F, 1.739697F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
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
