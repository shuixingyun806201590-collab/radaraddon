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
public class ModelP15LauncherClosed<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "fleet/termit_box"), "main");
    private final ModelPart root;
    public ModelP15LauncherClosed(ModelPart baked) {
        root = baked.getChild("launcher_closed");
    }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh=new MeshDefinition();
        PartDefinition root=mesh.getRoot().addOrReplaceChild("launcher_closed",CubeListBuilder.create(),PartPose.ZERO);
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
        PartDefinition enclosure=root.addOrReplaceChild("enclosure",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,20.000000F,-0.200713F,0.000000F,-0.000000F));
        enclosure.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(217,2).addBox(-9.500000F,-37.000000F,12.600000F,19.000000F,74.000000F,0.400000F,new CubeDeformation(0F))
            .texOffs(217,2).addBox(-9.500000F,-37.000000F,-10.000000F,19.000000F,74.000000F,0.400000F,new CubeDeformation(0F))
            .texOffs(259,2).addBox(-14.700000F,-37.000000F,-5.000000F,0.400000F,74.000000F,13.000000F,new CubeDeformation(0F))
            .texOffs(259,2).addBox(14.300000F,-37.000000F,-5.000000F,0.400000F,74.000000F,13.000000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        enclosure.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(289,2).addBox(-3.535500F,-74.000000F,-0.200000F,7.071000F,74.000000F,0.400000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,37.000000F,10.500000F,-0.000000F,-0.785398F,-0.000000F));
        enclosure.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(289,2).addBox(-3.535500F,-74.000000F,-0.200000F,7.071000F,74.000000F,0.400000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,37.000000F,-7.500000F,-0.000000F,0.785398F,-0.000000F));
        enclosure.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(289,2).addBox(-3.535500F,-74.000000F,-0.200000F,7.071000F,74.000000F,0.400000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,37.000000F,10.500000F,-0.000000F,0.785398F,-0.000000F));
        enclosure.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(289,2).addBox(-3.535500F,-74.000000F,-0.200000F,7.071000F,74.000000F,0.400000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,37.000000F,-7.500000F,-0.000000F,-0.785398F,-0.000000F));
        PartDefinition bands=root.addOrReplaceChild("bands",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,20.000000F,-0.200713F,0.000000F,-0.000000F));
        bands.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-9.500000F,35.720000F,12.380000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,35.720000F,-10.000000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(-14.810000F,35.720000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(14.190000F,35.720000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,23.720000F,12.380000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,23.720000F,-10.000000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(-14.810000F,23.720000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(14.190000F,23.720000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,-0.280000F,12.380000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,-0.280000F,-10.000000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(-14.810000F,-0.280000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(14.190000F,-0.280000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,-24.280000F,12.380000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,-24.280000F,-10.000000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(-14.810000F,-24.280000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(14.190000F,-24.280000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,-36.280000F,12.380000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(307,2).addBox(-9.500000F,-36.280000F,-10.000000F,19.000000F,0.560000F,0.620000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(-14.810000F,-36.280000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            .texOffs(350,2).addBox(14.190000F,-36.280000F,-5.000000F,0.620000F,0.560000F,13.000000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        bands.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,36.280000F,10.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,36.280000F,-7.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,36.280000F,10.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,36.280000F,-7.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,24.280000F,10.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,24.280000F,-7.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,24.280000F,10.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,24.280000F,-7.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,0.280000F,10.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,0.280000F,-7.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,0.280000F,10.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,0.280000F,-7.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,-23.720000F,10.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,-23.720000F,-7.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,-23.720000F,10.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_16",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,-23.720000F,-7.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_17",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,-35.720000F,10.500000F,-0.000000F,-0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_18",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-12.000000F,-35.720000F,-7.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_19",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,-35.720000F,10.500000F,-0.000000F,0.785398F,-0.000000F));
        bands.addOrReplaceChild("part_20",CubeListBuilder.create()
            .texOffs(381,2).addBox(-3.535500F,-0.560000F,-0.310000F,7.071000F,0.560000F,0.620000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(12.000000F,-35.720000F,-7.500000F,-0.000000F,-0.785398F,-0.000000F));
        PartDefinition access=root.addOrReplaceChild("access",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,20.000000F,-0.200713F,0.000000F,-0.000000F));
        access.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(400,2).addBox(-14.840000F,11.000000F,-2.000000F,0.240000F,6.000000F,5.000000F,new CubeDeformation(0F))
            .texOffs(414,2).addBox(-14.970000F,13.200000F,0.100000F,0.500000F,1.800000F,0.350000F,new CubeDeformation(0F))
            .texOffs(400,2).addBox(-14.840000F,-16.000000F,-2.000000F,0.240000F,6.000000F,5.000000F,new CubeDeformation(0F))
            .texOffs(414,2).addBox(-14.970000F,-13.800000F,0.100000F,0.500000F,1.800000F,0.350000F,new CubeDeformation(0F))
            .texOffs(400,2).addBox(14.600000F,11.000000F,-2.000000F,0.240000F,6.000000F,5.000000F,new CubeDeformation(0F))
            .texOffs(414,2).addBox(14.470000F,13.200000F,0.100000F,0.500000F,1.800000F,0.350000F,new CubeDeformation(0F))
            .texOffs(400,2).addBox(14.600000F,-16.000000F,-2.000000F,0.240000F,6.000000F,5.000000F,new CubeDeformation(0F))
            .texOffs(414,2).addBox(14.470000F,-13.800000F,0.100000F,0.500000F,1.800000F,0.350000F,new CubeDeformation(0F))
            .texOffs(419,2).addBox(-8.200000F,36.550000F,12.650000F,2.400000F,0.900000F,0.750000F,new CubeDeformation(0F))
            .texOffs(419,2).addBox(5.800000F,36.550000F,12.650000F,2.400000F,0.900000F,0.750000F,new CubeDeformation(0F))
            .texOffs(419,2).addBox(-8.200000F,-37.450000F,12.650000F,2.400000F,0.900000F,0.750000F,new CubeDeformation(0F))
            .texOffs(419,2).addBox(5.800000F,-37.450000F,12.650000F,2.400000F,0.900000F,0.750000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition front_door=root.addOrReplaceChild("front_door",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,-33.665431F,40.115635F,-0.200713F,0.000000F,-0.000000F));
        front_door.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(2,92).addBox(-9.500000F,-0.650000F,-23.000000F,19.000000F,0.650000F,23.000000F,new CubeDeformation(0F))
            .texOffs(89,92).addBox(-14.500000F,-0.650000F,-18.000000F,5.000000F,0.650000F,13.000000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(-10.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(-10.500000F,-0.650000F,-22.500000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(-11.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(-11.500000F,-0.650000F,-21.500000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(-12.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(-12.500000F,-0.650000F,-20.500000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(-13.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(-13.500000F,-0.650000F,-19.500000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(-14.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(-14.500000F,-0.650000F,-18.500000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(89,92).addBox(9.500000F,-0.650000F,-18.000000F,5.000000F,0.650000F,13.000000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(9.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(9.500000F,-0.650000F,-22.500000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(10.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(10.500000F,-0.650000F,-21.500000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(11.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(11.500000F,-0.650000F,-20.500000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(12.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(12.500000F,-0.650000F,-19.500000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(13.500000F,-0.650000F,-5.000000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(13.500000F,-0.650000F,-18.500000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(178,92).addBox(-7.160000F,-0.730000F,-20.000000F,0.320000F,0.810000F,17.000000F,new CubeDeformation(0F))
            .texOffs(178,92).addBox(6.840000F,-0.730000F,-20.000000F,0.320000F,0.810000F,17.000000F,new CubeDeformation(0F))
            .texOffs(216,92).addBox(-1.200000F,-0.950000F,-13.000000F,2.400000F,0.300000F,0.400000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition rear_door=root.addOrReplaceChild("rear_door",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,38.848997F,25.362408F,-0.200713F,0.000000F,-0.000000F));
        rear_door.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(2,92).addBox(-9.500000F,-0.000000F,-23.000000F,19.000000F,0.650000F,23.000000F,new CubeDeformation(0F))
            .texOffs(89,92).addBox(-14.500000F,-0.000000F,-18.000000F,5.000000F,0.650000F,13.000000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(-10.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(-10.500000F,-0.000000F,-22.500000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(-11.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(-11.500000F,-0.000000F,-21.500000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(-12.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(-12.500000F,-0.000000F,-20.500000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(-13.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(-13.500000F,-0.000000F,-19.500000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(-14.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(-14.500000F,-0.000000F,-18.500000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(89,92).addBox(9.500000F,-0.000000F,-18.000000F,5.000000F,0.650000F,13.000000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(9.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(128,92).addBox(9.500000F,-0.000000F,-22.500000F,1.000000F,0.650000F,4.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(10.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(142,92).addBox(10.500000F,-0.000000F,-21.500000F,1.000000F,0.650000F,3.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(11.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(154,92).addBox(11.500000F,-0.000000F,-20.500000F,1.000000F,0.650000F,2.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(12.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(164,92).addBox(12.500000F,-0.000000F,-19.500000F,1.000000F,0.650000F,1.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(13.500000F,-0.000000F,-5.000000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(172,92).addBox(13.500000F,-0.000000F,-18.500000F,1.000000F,0.650000F,0.500000F,new CubeDeformation(0F))
            .texOffs(178,92).addBox(-7.160000F,-0.080000F,-20.000000F,0.320000F,0.810000F,17.000000F,new CubeDeformation(0F))
            .texOffs(178,92).addBox(6.840000F,-0.080000F,-20.000000F,0.320000F,0.810000F,17.000000F,new CubeDeformation(0F))
            .texOffs(216,92).addBox(-1.200000F,-0.300000F,-13.000000F,2.400000F,0.300000F,0.400000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        return LayerDefinition.create(mesh,512,512);
    }
    @Override public void setupAnim(T entity,float a,float b,float c,float yaw,float pitch) {}
    @Override public void renderToBuffer(PoseStack pose,VertexConsumer buffer,int light,int overlay,float r,float g,float b,float a) {
        pose.pushPose(); pose.scale(1.6F,1.6F,1.6F);
        root.render(pose,buffer,light,overlay,r,g,b,a); pose.popPose();
    }
}
