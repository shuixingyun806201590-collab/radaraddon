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
/** Visual candidate. Eight independent art hinges. No game registration. Deck Y=0, upwards -Y. */
public class Model3S14Closed<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "fleet/vls"), "main");
    private final ModelPart root;
    private final ModelPart[] hatches = new ModelPart[8];
    public Model3S14Closed(ModelPart baked) {
        root = baked.getChild("closed");
        for (int i=0; i<8; i++) hatches[i]=root.getChild("hatch_"+(i+1));
    }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh=new MeshDefinition();
        PartDefinition root=mesh.getRoot().addOrReplaceChild("closed",CubeListBuilder.create(),PartPose.ZERO);
        PartDefinition deck=root.addOrReplaceChild("deck",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        deck.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(2,2).addBox(-18.800000F,-0.000000F,-9.850000F,37.600000F,1.600000F,0.800000F,new CubeDeformation(0F))
            .texOffs(2,2).addBox(-18.800000F,-0.000000F,9.050000F,37.600000F,1.600000F,0.800000F,new CubeDeformation(0F))
            .texOffs(82,2).addBox(-18.800000F,-0.000000F,-9.050000F,0.800000F,1.600000F,18.100000F,new CubeDeformation(0F))
            .texOffs(82,2).addBox(18.000000F,-0.000000F,-9.050000F,0.800000F,1.600000F,18.100000F,new CubeDeformation(0F))
            .texOffs(123,2).addBox(-18.000000F,-0.000000F,-0.350000F,36.000000F,1.600000F,0.700000F,new CubeDeformation(0F))
            .texOffs(200,2).addBox(-9.500000F,-0.000000F,-9.050000F,0.600000F,1.600000F,18.100000F,new CubeDeformation(0F))
            .texOffs(200,2).addBox(-0.300000F,-0.000000F,-9.050000F,0.600000F,1.600000F,18.100000F,new CubeDeformation(0F))
            .texOffs(200,2).addBox(8.900000F,-0.000000F,-9.050000F,0.600000F,1.600000F,18.100000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition collars=root.addOrReplaceChild("collars",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        collars.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        collars.addOrReplaceChild("part_16",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_17",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_18",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_19",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_20",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_21",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_22",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_23",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        collars.addOrReplaceChild("part_24",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_25",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_26",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_27",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_28",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_29",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_30",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_31",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        collars.addOrReplaceChild("part_32",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_33",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_34",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_35",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_36",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_37",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_38",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_39",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        collars.addOrReplaceChild("part_40",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_41",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_42",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_43",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_44",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_45",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_46",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_47",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        collars.addOrReplaceChild("part_48",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_49",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_50",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_51",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_52",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_53",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_54",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_55",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        collars.addOrReplaceChild("part_56",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        collars.addOrReplaceChild("part_57",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        collars.addOrReplaceChild("part_58",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        collars.addOrReplaceChild("part_59",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        collars.addOrReplaceChild("part_60",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        collars.addOrReplaceChild("part_61",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        collars.addOrReplaceChild("part_62",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        collars.addOrReplaceChild("part_63",CubeListBuilder.create()
            .texOffs(241,2).addBox(3.900000F,-0.120000F,-1.710702F,0.230000F,1.720000F,3.421404F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        PartDefinition throats=root.addOrReplaceChild("throats",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        throats.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        throats.addOrReplaceChild("part_16",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_17",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_18",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_19",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_20",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_21",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_22",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_23",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        throats.addOrReplaceChild("part_24",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_25",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_26",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_27",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_28",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_29",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_30",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_31",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        throats.addOrReplaceChild("part_32",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_33",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_34",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_35",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_36",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_37",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_38",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_39",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        throats.addOrReplaceChild("part_40",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_41",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_42",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_43",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_44",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_45",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_46",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_47",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        throats.addOrReplaceChild("part_48",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_49",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_50",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_51",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_52",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_53",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_54",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_55",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        throats.addOrReplaceChild("part_56",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        throats.addOrReplaceChild("part_57",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        throats.addOrReplaceChild("part_58",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        throats.addOrReplaceChild("part_59",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        throats.addOrReplaceChild("part_60",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        throats.addOrReplaceChild("part_61",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        throats.addOrReplaceChild("part_62",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        throats.addOrReplaceChild("part_63",CubeListBuilder.create()
            .texOffs(252,2).addBox(3.920000F,1.600000F,-1.698276F,0.180000F,2.400000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        PartDefinition tubes=root.addOrReplaceChild("tubes",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        tubes.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        tubes.addOrReplaceChild("part_16",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_17",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_18",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_19",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_20",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_21",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_22",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_23",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        tubes.addOrReplaceChild("part_24",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_25",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_26",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_27",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_28",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_29",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_30",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_31",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,-4.650000F,-0.000000F,5.497787F,-0.000000F));
        tubes.addOrReplaceChild("part_32",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_33",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_34",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_35",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_36",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_37",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_38",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_39",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-13.800000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        tubes.addOrReplaceChild("part_40",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_41",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_42",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_43",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_44",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_45",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_46",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_47",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-4.600000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        tubes.addOrReplaceChild("part_48",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_49",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_50",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_51",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_52",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_53",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_54",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_55",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(4.600000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        tubes.addOrReplaceChild("part_56",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,0.000000F,-0.000000F));
        tubes.addOrReplaceChild("part_57",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,0.785398F,-0.000000F));
        tubes.addOrReplaceChild("part_58",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,1.570796F,-0.000000F));
        tubes.addOrReplaceChild("part_59",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,2.356194F,-0.000000F));
        tubes.addOrReplaceChild("part_60",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,3.141593F,-0.000000F));
        tubes.addOrReplaceChild("part_61",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,3.926991F,-0.000000F));
        tubes.addOrReplaceChild("part_62",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,4.712389F,-0.000000F));
        tubes.addOrReplaceChild("part_63",CubeListBuilder.create()
            .texOffs(263,2).addBox(3.920000F,4.000000F,-1.698276F,0.180000F,86.600000F,3.396551F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(13.800000F,-0.000000F,4.650000F,-0.000000F,5.497787F,-0.000000F));
        PartDefinition tube_ends=root.addOrReplaceChild("tube_ends",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        tube_ends.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(274,2).addBox(-17.550000F,90.600000F,-8.400000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            .texOffs(274,2).addBox(-8.350000F,90.600000F,-8.400000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            .texOffs(274,2).addBox(0.850000F,90.600000F,-8.400000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            .texOffs(274,2).addBox(10.050000F,90.600000F,-8.400000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            .texOffs(274,2).addBox(-17.550000F,90.600000F,0.900000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            .texOffs(274,2).addBox(-8.350000F,90.600000F,0.900000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            .texOffs(274,2).addBox(0.850000F,90.600000F,0.900000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            .texOffs(274,2).addBox(10.050000F,90.600000F,0.900000F,7.500000F,0.200000F,7.500000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_1=root.addOrReplaceChild("hatch_1",CubeListBuilder.create(),PartPose.offsetAndRotation(-13.800000F,-0.350000F,-9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_1.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,0.200000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,0.480000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,7.770000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,3.800000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hinges=root.addOrReplaceChild("hinges",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        hinges.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(412,2).addBox(-17.050000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(-11.650000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(-7.850000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(-2.450000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(1.350000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(6.750000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(10.550000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(15.950000F,-0.650000F,-9.350000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(-17.050000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(-11.650000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(-7.850000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(-2.450000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(1.350000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(6.750000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(10.550000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            .texOffs(412,2).addBox(15.950000F,-0.650000F,8.850000F,1.100000F,0.600000F,0.500000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_2=root.addOrReplaceChild("hatch_2",CubeListBuilder.create(),PartPose.offsetAndRotation(-4.600000F,-0.350000F,-9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_2.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,0.200000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,0.480000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,7.770000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,3.800000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_3=root.addOrReplaceChild("hatch_3",CubeListBuilder.create(),PartPose.offsetAndRotation(4.600000F,-0.350000F,-9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_3.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,0.200000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,0.480000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,7.770000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,3.800000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_4=root.addOrReplaceChild("hatch_4",CubeListBuilder.create(),PartPose.offsetAndRotation(13.800000F,-0.350000F,-9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_4.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,0.200000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,0.480000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,0.700000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,7.770000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,3.800000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_5=root.addOrReplaceChild("hatch_5",CubeListBuilder.create(),PartPose.offsetAndRotation(-13.800000F,-0.350000F,9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_5.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,-8.700000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,-8.420000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,-8.030000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,-4.600000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_6=root.addOrReplaceChild("hatch_6",CubeListBuilder.create(),PartPose.offsetAndRotation(-4.600000F,-0.350000F,9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_6.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,-8.700000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,-8.420000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,-8.030000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,-4.600000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_7=root.addOrReplaceChild("hatch_7",CubeListBuilder.create(),PartPose.offsetAndRotation(4.600000F,-0.350000F,9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_7.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,-8.700000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,-8.420000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,-8.030000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,-4.600000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition hatch_8=root.addOrReplaceChild("hatch_8",CubeListBuilder.create(),PartPose.offsetAndRotation(13.800000F,-0.350000F,9.100000F,-0.000000F,0.000000F,-0.000000F));
        hatch_8.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(307,2).addBox(-4.250000F,-0.950000F,-8.700000F,8.500000F,0.950000F,8.500000F,new CubeDeformation(0F))
            .texOffs(344,2).addBox(-3.920000F,-1.120000F,-8.420000F,7.840000F,0.170000F,7.940000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(-2.830000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(379,2).addBox(2.570000F,-0.000000F,-8.200000F,0.260000F,0.220000F,7.500000F,new CubeDeformation(0F))
            .texOffs(398,2).addBox(-0.650000F,-1.450000F,-8.030000F,1.300000F,0.330000F,0.260000F,new CubeDeformation(0F))
            .texOffs(405,2).addBox(-0.600000F,-1.150000F,-4.600000F,1.200000F,0.029000F,0.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition uprights=root.addOrReplaceChild("uprights",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        uprights.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(419,2).addBox(-18.450000F,1.600000F,-9.450000F,0.700000F,90.400000F,0.700000F,new CubeDeformation(0F))
            .texOffs(419,2).addBox(-18.450000F,1.600000F,8.750000F,0.700000F,90.400000F,0.700000F,new CubeDeformation(0F))
            .texOffs(419,2).addBox(17.750000F,1.600000F,-9.450000F,0.700000F,90.400000F,0.700000F,new CubeDeformation(0F))
            .texOffs(419,2).addBox(17.750000F,1.600000F,8.750000F,0.700000F,90.400000F,0.700000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition beams=root.addOrReplaceChild("beams",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        beams.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(425,2).addBox(-18.450000F,89.600000F,-9.450000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,89.600000F,8.750000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(-18.450000F,89.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(17.750000F,89.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,66.600000F,-9.450000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,66.600000F,8.750000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(-18.450000F,66.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(17.750000F,66.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,43.600000F,-9.450000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,43.600000F,8.750000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(-18.450000F,43.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(17.750000F,43.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,20.600000F,-9.450000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,20.600000F,8.750000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(-18.450000F,20.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(17.750000F,20.600000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,1.800000F,-9.450000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(425,2).addBox(-18.450000F,1.800000F,8.750000F,36.900000F,0.800000F,0.700000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(-18.450000F,1.800000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            .texOffs(2,97).addBox(17.750000F,1.800000F,-9.100000F,0.700000F,0.800000F,18.200000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition braces=root.addOrReplaceChild("braces",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,78.500000F,-9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,78.500000F,-9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,78.500000F,9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,78.500000F,9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(48,97).addBox(-0.210000F,-14.134090F,-0.210000F,0.420000F,28.268180F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-18.100000F,78.500000F,0.000000F,-0.667559F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(48,97).addBox(-0.210000F,-14.134090F,-0.210000F,0.420000F,28.268180F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(18.100000F,78.500000F,0.000000F,-0.667559F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,55.500000F,-9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,55.500000F,-9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,55.500000F,9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,55.500000F,9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(48,97).addBox(-0.210000F,-14.134090F,-0.210000F,0.420000F,28.268180F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-18.100000F,55.500000F,0.000000F,-0.667559F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(48,97).addBox(-0.210000F,-14.134090F,-0.210000F,0.420000F,28.268180F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(18.100000F,55.500000F,0.000000F,-0.667559F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,32.500000F,-9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,32.500000F,-9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,32.500000F,9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(43,97).addBox(-0.210000F,-14.211813F,-0.210000F,0.420000F,28.423626F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,32.500000F,9.100000F,-0.000000F,0.000000F,0.674466F));
        braces.addOrReplaceChild("part_16",CubeListBuilder.create()
            .texOffs(48,97).addBox(-0.210000F,-14.134090F,-0.210000F,0.420000F,28.268180F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-18.100000F,32.500000F,0.000000F,-0.667559F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_17",CubeListBuilder.create()
            .texOffs(48,97).addBox(-0.210000F,-14.134090F,-0.210000F,0.420000F,28.268180F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(18.100000F,32.500000F,0.000000F,-0.667559F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_18",CubeListBuilder.create()
            .texOffs(53,97).addBox(-0.210000F,-12.639843F,-0.210000F,0.420000F,25.279686F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,11.600000F,-9.100000F,-0.000000F,0.000000F,0.778405F));
        braces.addOrReplaceChild("part_19",CubeListBuilder.create()
            .texOffs(53,97).addBox(-0.210000F,-12.639843F,-0.210000F,0.420000F,25.279686F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,11.600000F,-9.100000F,-0.000000F,0.000000F,0.778405F));
        braces.addOrReplaceChild("part_20",CubeListBuilder.create()
            .texOffs(53,97).addBox(-0.210000F,-12.639843F,-0.210000F,0.420000F,25.279686F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-8.875000F,11.600000F,9.100000F,-0.000000F,0.000000F,0.778405F));
        braces.addOrReplaceChild("part_21",CubeListBuilder.create()
            .texOffs(53,97).addBox(-0.210000F,-12.639843F,-0.210000F,0.420000F,25.279686F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(8.875000F,11.600000F,9.100000F,-0.000000F,0.000000F,0.778405F));
        braces.addOrReplaceChild("part_22",CubeListBuilder.create()
            .texOffs(58,97).addBox(-0.210000F,-12.552390F,-0.210000F,0.420000F,25.104780F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-18.100000F,11.600000F,0.000000F,-0.771315F,0.000000F,-0.000000F));
        braces.addOrReplaceChild("part_23",CubeListBuilder.create()
            .texOffs(58,97).addBox(-0.210000F,-12.552390F,-0.210000F,0.420000F,25.104780F,0.420000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(18.100000F,11.600000F,0.000000F,-0.771315F,0.000000F,-0.000000F));
        PartDefinition foundation=root.addOrReplaceChild("foundation",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        foundation.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(63,97).addBox(-18.800000F,92.600000F,-9.850000F,37.600000F,1.400000F,19.700000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(-18.180000F,90.400000F,-9.180000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(-18.180000F,90.400000F,8.420000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(-9.580000F,90.400000F,-9.180000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(-9.580000F,90.400000F,8.420000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(-0.380000F,90.400000F,-9.180000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(-0.380000F,90.400000F,8.420000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(8.820000F,90.400000F,-9.180000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(8.820000F,90.400000F,8.420000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(17.420000F,90.400000F,-9.180000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(181,97).addBox(17.420000F,90.400000F,8.420000F,0.760000F,2.200000F,0.760000F,new CubeDeformation(0F))
            .texOffs(188,97).addBox(-17.500000F,90.400000F,-8.900000F,7.500000F,2.150000F,2.600000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        return LayerDefinition.create(mesh,512,512);
    }
    /** Index 0..7, progress 0..1. Art angle only; caller owns animation timing. */
    public void setHatchOpen(int index,float progress) {
        if (index<0 || index>=8 || !Float.isFinite(progress)) throw new IllegalArgumentException("Invalid hatch pose");
        float p=Math.max(0F,Math.min(1F,progress));
        hatches[index].xRot=(index<4 ? 1F : -1F)*(float)Math.toRadians(100)*p;
    }
    @Override public void setupAnim(T entity,float a,float b,float c,float yaw,float pitch) {}
    @Override public void renderToBuffer(PoseStack pose,VertexConsumer buffer,int light,int overlay,float r,float g,float b,float a) {
        pose.pushPose(); pose.scale(1.6F,1.6F,1.6F);
        root.render(pose,buffer,light,overlay,r,g,b,a); pose.popPose();
    }
}
