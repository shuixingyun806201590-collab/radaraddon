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
public class ModelP15MissileLaunch<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "fleet/termit"), "main");
    private final ModelPart root;
    public ModelP15MissileLaunch(ModelPart baked) {
        root = baked.getChild("missile_launch");
    }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh=new MeshDefinition();
        PartDefinition root=mesh.getRoot().addOrReplaceChild("missile_launch",CubeListBuilder.create(),PartPose.ZERO);
        PartDefinition body=root.addOrReplaceChild("body",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        body.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(2,2).addBox(-3.800000F,-20.500000F,-1.574012F,7.600000F,38.500000F,3.148023F,new CubeDeformation(0F))
            .texOffs(27,2).addBox(-1.574012F,-20.500000F,-3.800000F,3.148023F,38.500000F,7.600000F,new CubeDeformation(0F))
            .texOffs(68,2).addBox(-3.213750F,23.950000F,-1.331179F,6.427500F,0.850000F,2.662358F,new CubeDeformation(0F))
            .texOffs(90,2).addBox(-1.331179F,23.950000F,-3.213750F,2.662358F,0.850000F,6.427500F,new CubeDeformation(0F))
            .texOffs(126,2).addBox(-3.297500F,23.100000F,-1.365869F,6.595000F,0.850000F,2.731738F,new CubeDeformation(0F))
            .texOffs(148,2).addBox(-1.365869F,23.100000F,-3.297500F,2.731738F,0.850000F,6.595000F,new CubeDeformation(0F))
            .texOffs(184,2).addBox(-3.381250F,22.250000F,-1.400560F,6.762500F,0.850000F,2.801119F,new CubeDeformation(0F))
            .texOffs(207,2).addBox(-1.400560F,22.250000F,-3.381250F,2.801119F,0.850000F,6.762500F,new CubeDeformation(0F))
            .texOffs(245,2).addBox(-3.465000F,21.400000F,-1.435250F,6.930000F,0.850000F,2.870500F,new CubeDeformation(0F))
            .texOffs(268,2).addBox(-1.435250F,21.400000F,-3.465000F,2.870500F,0.850000F,6.930000F,new CubeDeformation(0F))
            .texOffs(306,2).addBox(-3.548750F,20.550000F,-1.469940F,7.097500F,0.850000F,2.939881F,new CubeDeformation(0F))
            .texOffs(330,2).addBox(-1.469940F,20.550000F,-3.548750F,2.939881F,0.850000F,7.097500F,new CubeDeformation(0F))
            .texOffs(369,2).addBox(-3.632500F,19.700000F,-1.504631F,7.265000F,0.850000F,3.009262F,new CubeDeformation(0F))
            .texOffs(393,2).addBox(-1.504631F,19.700000F,-3.632500F,3.009262F,0.850000F,7.265000F,new CubeDeformation(0F))
            .texOffs(433,2).addBox(-3.716250F,18.850000F,-1.539321F,7.432500F,0.850000F,3.078642F,new CubeDeformation(0F))
            .texOffs(458,2).addBox(-1.539321F,18.850000F,-3.716250F,3.078642F,0.850000F,7.432500F,new CubeDeformation(0F))
            .texOffs(2,52).addBox(-3.800000F,18.000000F,-1.574012F,7.600000F,0.850000F,3.148023F,new CubeDeformation(0F))
            .texOffs(27,52).addBox(-1.574012F,18.000000F,-3.800000F,3.148023F,0.850000F,7.600000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        body.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(52,2).addBox(-1.574012F,-20.500000F,-1.574012F,3.148023F,38.500000F,3.148023F,new CubeDeformation(0F))
            .texOffs(52,52).addBox(-1.574012F,18.000000F,-1.574012F,3.148023F,0.850000F,3.148023F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.574012F,-0.000000F,1.574012F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(52,2).addBox(-1.574012F,-20.500000F,-1.574012F,3.148023F,38.500000F,3.148023F,new CubeDeformation(0F))
            .texOffs(52,52).addBox(-1.574012F,18.000000F,-1.574012F,3.148023F,0.850000F,3.148023F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.574012F,-0.000000F,-1.574012F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(52,2).addBox(-1.574012F,-20.500000F,-1.574012F,3.148023F,38.500000F,3.148023F,new CubeDeformation(0F))
            .texOffs(52,52).addBox(-1.574012F,18.000000F,-1.574012F,3.148023F,0.850000F,3.148023F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.574012F,-0.000000F,1.574012F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(52,2).addBox(-1.574012F,-20.500000F,-1.574012F,3.148023F,38.500000F,3.148023F,new CubeDeformation(0F))
            .texOffs(52,52).addBox(-1.574012F,18.000000F,-1.574012F,3.148023F,0.850000F,3.148023F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.574012F,-0.000000F,-1.574012F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(112,2).addBox(-1.331179F,23.950000F,-1.331179F,2.662358F,0.850000F,2.662358F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.331179F,-0.000000F,1.331179F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(112,2).addBox(-1.331179F,23.950000F,-1.331179F,2.662358F,0.850000F,2.662358F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.331179F,-0.000000F,-1.331179F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(112,2).addBox(-1.331179F,23.950000F,-1.331179F,2.662358F,0.850000F,2.662358F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.331179F,-0.000000F,1.331179F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(112,2).addBox(-1.331179F,23.950000F,-1.331179F,2.662358F,0.850000F,2.662358F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.331179F,-0.000000F,-1.331179F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(170,2).addBox(-1.365869F,23.100000F,-1.365869F,2.731738F,0.850000F,2.731738F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.365869F,-0.000000F,1.365869F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(170,2).addBox(-1.365869F,23.100000F,-1.365869F,2.731738F,0.850000F,2.731738F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.365869F,-0.000000F,-1.365869F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(170,2).addBox(-1.365869F,23.100000F,-1.365869F,2.731738F,0.850000F,2.731738F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.365869F,-0.000000F,1.365869F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(170,2).addBox(-1.365869F,23.100000F,-1.365869F,2.731738F,0.850000F,2.731738F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.365869F,-0.000000F,-1.365869F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(230,2).addBox(-1.400560F,22.250000F,-1.400560F,2.801119F,0.850000F,2.801119F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.400560F,-0.000000F,1.400560F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(230,2).addBox(-1.400560F,22.250000F,-1.400560F,2.801119F,0.850000F,2.801119F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.400560F,-0.000000F,-1.400560F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(230,2).addBox(-1.400560F,22.250000F,-1.400560F,2.801119F,0.850000F,2.801119F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.400560F,-0.000000F,1.400560F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_16",CubeListBuilder.create()
            .texOffs(230,2).addBox(-1.400560F,22.250000F,-1.400560F,2.801119F,0.850000F,2.801119F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.400560F,-0.000000F,-1.400560F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_17",CubeListBuilder.create()
            .texOffs(291,2).addBox(-1.435250F,21.400000F,-1.435250F,2.870500F,0.850000F,2.870500F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.435250F,-0.000000F,1.435250F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_18",CubeListBuilder.create()
            .texOffs(291,2).addBox(-1.435250F,21.400000F,-1.435250F,2.870500F,0.850000F,2.870500F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.435250F,-0.000000F,-1.435250F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_19",CubeListBuilder.create()
            .texOffs(291,2).addBox(-1.435250F,21.400000F,-1.435250F,2.870500F,0.850000F,2.870500F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.435250F,-0.000000F,1.435250F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_20",CubeListBuilder.create()
            .texOffs(291,2).addBox(-1.435250F,21.400000F,-1.435250F,2.870500F,0.850000F,2.870500F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.435250F,-0.000000F,-1.435250F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_21",CubeListBuilder.create()
            .texOffs(354,2).addBox(-1.469940F,20.550000F,-1.469940F,2.939881F,0.850000F,2.939881F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.469940F,-0.000000F,1.469940F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_22",CubeListBuilder.create()
            .texOffs(354,2).addBox(-1.469940F,20.550000F,-1.469940F,2.939881F,0.850000F,2.939881F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.469940F,-0.000000F,-1.469940F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_23",CubeListBuilder.create()
            .texOffs(354,2).addBox(-1.469940F,20.550000F,-1.469940F,2.939881F,0.850000F,2.939881F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.469940F,-0.000000F,1.469940F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_24",CubeListBuilder.create()
            .texOffs(354,2).addBox(-1.469940F,20.550000F,-1.469940F,2.939881F,0.850000F,2.939881F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.469940F,-0.000000F,-1.469940F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_25",CubeListBuilder.create()
            .texOffs(417,2).addBox(-1.504631F,19.700000F,-1.504631F,3.009262F,0.850000F,3.009262F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.504631F,-0.000000F,1.504631F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_26",CubeListBuilder.create()
            .texOffs(417,2).addBox(-1.504631F,19.700000F,-1.504631F,3.009262F,0.850000F,3.009262F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.504631F,-0.000000F,-1.504631F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_27",CubeListBuilder.create()
            .texOffs(417,2).addBox(-1.504631F,19.700000F,-1.504631F,3.009262F,0.850000F,3.009262F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.504631F,-0.000000F,1.504631F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_28",CubeListBuilder.create()
            .texOffs(417,2).addBox(-1.504631F,19.700000F,-1.504631F,3.009262F,0.850000F,3.009262F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.504631F,-0.000000F,-1.504631F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_29",CubeListBuilder.create()
            .texOffs(483,2).addBox(-1.539321F,18.850000F,-1.539321F,3.078642F,0.850000F,3.078642F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.539321F,-0.000000F,1.539321F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_30",CubeListBuilder.create()
            .texOffs(483,2).addBox(-1.539321F,18.850000F,-1.539321F,3.078642F,0.850000F,3.078642F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.539321F,-0.000000F,-1.539321F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_31",CubeListBuilder.create()
            .texOffs(483,2).addBox(-1.539321F,18.850000F,-1.539321F,3.078642F,0.850000F,3.078642F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.539321F,-0.000000F,1.539321F,-0.000000F,0.785398F,-0.000000F));
        body.addOrReplaceChild("part_32",CubeListBuilder.create()
            .texOffs(483,2).addBox(-1.539321F,18.850000F,-1.539321F,3.078642F,0.850000F,3.078642F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.539321F,-0.000000F,-1.539321F,-0.000000F,0.785398F,-0.000000F));
        PartDefinition radome=root.addOrReplaceChild("radome",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        radome.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(68,52).addBox(-3.798812F,-21.112500F,-1.573520F,7.597625F,0.612500F,3.147039F,new CubeDeformation(0F))
            .texOffs(93,52).addBox(-1.573520F,-21.112500F,-3.798812F,3.147039F,0.612500F,7.597625F,new CubeDeformation(0F))
            .texOffs(134,52).addBox(-3.789297F,-21.725000F,-1.569578F,7.578595F,0.612500F,3.139157F,new CubeDeformation(0F))
            .texOffs(159,52).addBox(-1.569578F,-21.725000F,-3.789297F,3.139157F,0.612500F,7.578595F,new CubeDeformation(0F))
            .texOffs(200,52).addBox(-3.770196F,-22.337500F,-1.561666F,7.540391F,0.612500F,3.123332F,new CubeDeformation(0F))
            .texOffs(225,52).addBox(-1.561666F,-22.337500F,-3.770196F,3.123332F,0.612500F,7.540391F,new CubeDeformation(0F))
            .texOffs(266,52).addBox(-3.741360F,-22.950000F,-1.549722F,7.482720F,0.612500F,3.099444F,new CubeDeformation(0F))
            .texOffs(291,52).addBox(-1.549722F,-22.950000F,-3.741360F,3.099444F,0.612500F,7.482720F,new CubeDeformation(0F))
            .texOffs(332,52).addBox(-3.702563F,-23.562500F,-1.533652F,7.405127F,0.612500F,3.067304F,new CubeDeformation(0F))
            .texOffs(356,52).addBox(-1.533652F,-23.562500F,-3.702563F,3.067304F,0.612500F,7.405127F,new CubeDeformation(0F))
            .texOffs(396,52).addBox(-3.653488F,-24.175000F,-1.513324F,7.306976F,0.612500F,3.026649F,new CubeDeformation(0F))
            .texOffs(420,52).addBox(-1.513324F,-24.175000F,-3.653488F,3.026649F,0.612500F,7.306976F,new CubeDeformation(0F))
            .texOffs(460,52).addBox(-3.593713F,-24.787500F,-1.488565F,7.187427F,0.612500F,2.977130F,new CubeDeformation(0F))
            .texOffs(484,52).addBox(-1.488565F,-24.787500F,-3.593713F,2.977130F,0.612500F,7.187427F,new CubeDeformation(0F))
            .texOffs(17,64).addBox(-3.522694F,-25.400000F,-1.459148F,7.045389F,0.612500F,2.918295F,new CubeDeformation(0F))
            .texOffs(40,64).addBox(-1.459148F,-25.400000F,-3.522694F,2.918295F,0.612500F,7.045389F,new CubeDeformation(0F))
            .texOffs(78,64).addBox(-3.439735F,-26.012500F,-1.424785F,6.879469F,0.612500F,2.849570F,new CubeDeformation(0F))
            .texOffs(101,64).addBox(-1.424785F,-26.012500F,-3.439735F,2.849570F,0.612500F,6.879469F,new CubeDeformation(0F))
            .texOffs(139,64).addBox(-3.343946F,-26.625000F,-1.385108F,6.687892F,0.612500F,2.770216F,new CubeDeformation(0F))
            .texOffs(161,64).addBox(-1.385108F,-26.625000F,-3.343946F,2.770216F,0.612500F,6.687892F,new CubeDeformation(0F))
            .texOffs(198,64).addBox(-3.234188F,-27.237500F,-1.339645F,6.468377F,0.612500F,2.679289F,new CubeDeformation(0F))
            .texOffs(220,64).addBox(-1.339645F,-27.237500F,-3.234188F,2.679289F,0.612500F,6.468377F,new CubeDeformation(0F))
            .texOffs(256,64).addBox(-3.108983F,-27.850000F,-1.287783F,6.217966F,0.612500F,2.575566F,new CubeDeformation(0F))
            .texOffs(277,64).addBox(-1.287783F,-27.850000F,-3.108983F,2.575566F,0.612500F,6.217966F,new CubeDeformation(0F))
            .texOffs(312,64).addBox(-2.966374F,-28.462500F,-1.228712F,5.932748F,0.612500F,2.457425F,new CubeDeformation(0F))
            .texOffs(332,64).addBox(-1.228712F,-28.462500F,-2.966374F,2.457425F,0.612500F,5.932748F,new CubeDeformation(0F))
            .texOffs(365,64).addBox(-2.803707F,-29.075000F,-1.161334F,5.607415F,0.612500F,2.322667F,new CubeDeformation(0F))
            .texOffs(384,64).addBox(-1.161334F,-29.075000F,-2.803707F,2.322667F,0.612500F,5.607415F,new CubeDeformation(0F))
            .texOffs(416,64).addBox(-2.617246F,-29.687500F,-1.084099F,5.234491F,0.612500F,2.168197F,new CubeDeformation(0F))
            .texOffs(434,64).addBox(-1.084099F,-29.687500F,-2.617246F,2.168197F,0.612500F,5.234491F,new CubeDeformation(0F))
            .texOffs(464,64).addBox(-2.401453F,-30.300000F,-0.994714F,4.802905F,0.612500F,1.989429F,new CubeDeformation(0F))
            .texOffs(481,64).addBox(-0.994714F,-30.300000F,-2.401453F,1.989429F,0.612500F,4.802905F,new CubeDeformation(0F))
            .texOffs(2,75).addBox(-2.147504F,-30.912500F,-0.889525F,4.295009F,0.612500F,1.779051F,new CubeDeformation(0F))
            .texOffs(18,75).addBox(-0.889525F,-30.912500F,-2.147504F,1.779051F,0.612500F,4.295009F,new CubeDeformation(0F))
            .texOffs(45,75).addBox(-1.839667F,-31.525000F,-0.762015F,3.679334F,0.612500F,1.524030F,new CubeDeformation(0F))
            .texOffs(59,75).addBox(-0.762015F,-31.525000F,-1.839667F,1.524030F,0.612500F,3.679334F,new CubeDeformation(0F))
            .texOffs(83,75).addBox(-1.443875F,-32.137500F,-0.598073F,2.887750F,0.612500F,1.196145F,new CubeDeformation(0F))
            .texOffs(95,75).addBox(-0.598073F,-32.137500F,-1.443875F,1.196145F,0.612500F,2.887750F,new CubeDeformation(0F))
            .texOffs(115,75).addBox(-0.844378F,-32.750000F,-0.349753F,1.688757F,0.612500F,0.699506F,new CubeDeformation(0F))
            .texOffs(123,75).addBox(-0.349753F,-32.750000F,-0.844378F,0.699506F,0.612500F,1.688757F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        radome.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(118,52).addBox(-1.573520F,-21.112500F,-1.573520F,3.147039F,0.612500F,3.147039F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.573520F,-0.000000F,1.573520F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(118,52).addBox(-1.573520F,-21.112500F,-1.573520F,3.147039F,0.612500F,3.147039F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.573520F,-0.000000F,-1.573520F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(118,52).addBox(-1.573520F,-21.112500F,-1.573520F,3.147039F,0.612500F,3.147039F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.573520F,-0.000000F,1.573520F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(118,52).addBox(-1.573520F,-21.112500F,-1.573520F,3.147039F,0.612500F,3.147039F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.573520F,-0.000000F,-1.573520F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(184,52).addBox(-1.569578F,-21.725000F,-1.569578F,3.139157F,0.612500F,3.139157F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.569578F,-0.000000F,1.569578F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(184,52).addBox(-1.569578F,-21.725000F,-1.569578F,3.139157F,0.612500F,3.139157F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.569578F,-0.000000F,-1.569578F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(184,52).addBox(-1.569578F,-21.725000F,-1.569578F,3.139157F,0.612500F,3.139157F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.569578F,-0.000000F,1.569578F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(184,52).addBox(-1.569578F,-21.725000F,-1.569578F,3.139157F,0.612500F,3.139157F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.569578F,-0.000000F,-1.569578F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(250,52).addBox(-1.561666F,-22.337500F,-1.561666F,3.123332F,0.612500F,3.123332F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.561666F,-0.000000F,1.561666F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(250,52).addBox(-1.561666F,-22.337500F,-1.561666F,3.123332F,0.612500F,3.123332F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.561666F,-0.000000F,-1.561666F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(250,52).addBox(-1.561666F,-22.337500F,-1.561666F,3.123332F,0.612500F,3.123332F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.561666F,-0.000000F,1.561666F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(250,52).addBox(-1.561666F,-22.337500F,-1.561666F,3.123332F,0.612500F,3.123332F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.561666F,-0.000000F,-1.561666F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(316,52).addBox(-1.549722F,-22.950000F,-1.549722F,3.099444F,0.612500F,3.099444F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.549722F,-0.000000F,1.549722F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(316,52).addBox(-1.549722F,-22.950000F,-1.549722F,3.099444F,0.612500F,3.099444F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.549722F,-0.000000F,-1.549722F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(316,52).addBox(-1.549722F,-22.950000F,-1.549722F,3.099444F,0.612500F,3.099444F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.549722F,-0.000000F,1.549722F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_16",CubeListBuilder.create()
            .texOffs(316,52).addBox(-1.549722F,-22.950000F,-1.549722F,3.099444F,0.612500F,3.099444F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.549722F,-0.000000F,-1.549722F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_17",CubeListBuilder.create()
            .texOffs(380,52).addBox(-1.533652F,-23.562500F,-1.533652F,3.067304F,0.612500F,3.067304F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.533652F,-0.000000F,1.533652F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_18",CubeListBuilder.create()
            .texOffs(380,52).addBox(-1.533652F,-23.562500F,-1.533652F,3.067304F,0.612500F,3.067304F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.533652F,-0.000000F,-1.533652F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_19",CubeListBuilder.create()
            .texOffs(380,52).addBox(-1.533652F,-23.562500F,-1.533652F,3.067304F,0.612500F,3.067304F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.533652F,-0.000000F,1.533652F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_20",CubeListBuilder.create()
            .texOffs(380,52).addBox(-1.533652F,-23.562500F,-1.533652F,3.067304F,0.612500F,3.067304F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.533652F,-0.000000F,-1.533652F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_21",CubeListBuilder.create()
            .texOffs(444,52).addBox(-1.513324F,-24.175000F,-1.513324F,3.026649F,0.612500F,3.026649F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.513324F,-0.000000F,1.513324F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_22",CubeListBuilder.create()
            .texOffs(444,52).addBox(-1.513324F,-24.175000F,-1.513324F,3.026649F,0.612500F,3.026649F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.513324F,-0.000000F,-1.513324F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_23",CubeListBuilder.create()
            .texOffs(444,52).addBox(-1.513324F,-24.175000F,-1.513324F,3.026649F,0.612500F,3.026649F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.513324F,-0.000000F,1.513324F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_24",CubeListBuilder.create()
            .texOffs(444,52).addBox(-1.513324F,-24.175000F,-1.513324F,3.026649F,0.612500F,3.026649F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.513324F,-0.000000F,-1.513324F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_25",CubeListBuilder.create()
            .texOffs(2,64).addBox(-1.488565F,-24.787500F,-1.488565F,2.977130F,0.612500F,2.977130F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.488565F,-0.000000F,1.488565F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_26",CubeListBuilder.create()
            .texOffs(2,64).addBox(-1.488565F,-24.787500F,-1.488565F,2.977130F,0.612500F,2.977130F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.488565F,-0.000000F,-1.488565F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_27",CubeListBuilder.create()
            .texOffs(2,64).addBox(-1.488565F,-24.787500F,-1.488565F,2.977130F,0.612500F,2.977130F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.488565F,-0.000000F,1.488565F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_28",CubeListBuilder.create()
            .texOffs(2,64).addBox(-1.488565F,-24.787500F,-1.488565F,2.977130F,0.612500F,2.977130F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.488565F,-0.000000F,-1.488565F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_29",CubeListBuilder.create()
            .texOffs(63,64).addBox(-1.459148F,-25.400000F,-1.459148F,2.918295F,0.612500F,2.918295F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.459148F,-0.000000F,1.459148F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_30",CubeListBuilder.create()
            .texOffs(63,64).addBox(-1.459148F,-25.400000F,-1.459148F,2.918295F,0.612500F,2.918295F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.459148F,-0.000000F,-1.459148F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_31",CubeListBuilder.create()
            .texOffs(63,64).addBox(-1.459148F,-25.400000F,-1.459148F,2.918295F,0.612500F,2.918295F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.459148F,-0.000000F,1.459148F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_32",CubeListBuilder.create()
            .texOffs(63,64).addBox(-1.459148F,-25.400000F,-1.459148F,2.918295F,0.612500F,2.918295F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.459148F,-0.000000F,-1.459148F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_33",CubeListBuilder.create()
            .texOffs(124,64).addBox(-1.424785F,-26.012500F,-1.424785F,2.849570F,0.612500F,2.849570F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.424785F,-0.000000F,1.424785F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_34",CubeListBuilder.create()
            .texOffs(124,64).addBox(-1.424785F,-26.012500F,-1.424785F,2.849570F,0.612500F,2.849570F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.424785F,-0.000000F,-1.424785F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_35",CubeListBuilder.create()
            .texOffs(124,64).addBox(-1.424785F,-26.012500F,-1.424785F,2.849570F,0.612500F,2.849570F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.424785F,-0.000000F,1.424785F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_36",CubeListBuilder.create()
            .texOffs(124,64).addBox(-1.424785F,-26.012500F,-1.424785F,2.849570F,0.612500F,2.849570F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.424785F,-0.000000F,-1.424785F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_37",CubeListBuilder.create()
            .texOffs(183,64).addBox(-1.385108F,-26.625000F,-1.385108F,2.770216F,0.612500F,2.770216F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.385108F,-0.000000F,1.385108F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_38",CubeListBuilder.create()
            .texOffs(183,64).addBox(-1.385108F,-26.625000F,-1.385108F,2.770216F,0.612500F,2.770216F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.385108F,-0.000000F,-1.385108F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_39",CubeListBuilder.create()
            .texOffs(183,64).addBox(-1.385108F,-26.625000F,-1.385108F,2.770216F,0.612500F,2.770216F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.385108F,-0.000000F,1.385108F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_40",CubeListBuilder.create()
            .texOffs(183,64).addBox(-1.385108F,-26.625000F,-1.385108F,2.770216F,0.612500F,2.770216F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.385108F,-0.000000F,-1.385108F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_41",CubeListBuilder.create()
            .texOffs(242,64).addBox(-1.339645F,-27.237500F,-1.339645F,2.679289F,0.612500F,2.679289F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.339645F,-0.000000F,1.339645F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_42",CubeListBuilder.create()
            .texOffs(242,64).addBox(-1.339645F,-27.237500F,-1.339645F,2.679289F,0.612500F,2.679289F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.339645F,-0.000000F,-1.339645F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_43",CubeListBuilder.create()
            .texOffs(242,64).addBox(-1.339645F,-27.237500F,-1.339645F,2.679289F,0.612500F,2.679289F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.339645F,-0.000000F,1.339645F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_44",CubeListBuilder.create()
            .texOffs(242,64).addBox(-1.339645F,-27.237500F,-1.339645F,2.679289F,0.612500F,2.679289F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.339645F,-0.000000F,-1.339645F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_45",CubeListBuilder.create()
            .texOffs(298,64).addBox(-1.287783F,-27.850000F,-1.287783F,2.575566F,0.612500F,2.575566F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.287783F,-0.000000F,1.287783F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_46",CubeListBuilder.create()
            .texOffs(298,64).addBox(-1.287783F,-27.850000F,-1.287783F,2.575566F,0.612500F,2.575566F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.287783F,-0.000000F,-1.287783F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_47",CubeListBuilder.create()
            .texOffs(298,64).addBox(-1.287783F,-27.850000F,-1.287783F,2.575566F,0.612500F,2.575566F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.287783F,-0.000000F,1.287783F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_48",CubeListBuilder.create()
            .texOffs(298,64).addBox(-1.287783F,-27.850000F,-1.287783F,2.575566F,0.612500F,2.575566F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.287783F,-0.000000F,-1.287783F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_49",CubeListBuilder.create()
            .texOffs(352,64).addBox(-1.228712F,-28.462500F,-1.228712F,2.457425F,0.612500F,2.457425F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.228712F,-0.000000F,1.228712F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_50",CubeListBuilder.create()
            .texOffs(352,64).addBox(-1.228712F,-28.462500F,-1.228712F,2.457425F,0.612500F,2.457425F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.228712F,-0.000000F,-1.228712F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_51",CubeListBuilder.create()
            .texOffs(352,64).addBox(-1.228712F,-28.462500F,-1.228712F,2.457425F,0.612500F,2.457425F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.228712F,-0.000000F,1.228712F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_52",CubeListBuilder.create()
            .texOffs(352,64).addBox(-1.228712F,-28.462500F,-1.228712F,2.457425F,0.612500F,2.457425F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.228712F,-0.000000F,-1.228712F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_53",CubeListBuilder.create()
            .texOffs(403,64).addBox(-1.161334F,-29.075000F,-1.161334F,2.322667F,0.612500F,2.322667F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.161334F,-0.000000F,1.161334F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_54",CubeListBuilder.create()
            .texOffs(403,64).addBox(-1.161334F,-29.075000F,-1.161334F,2.322667F,0.612500F,2.322667F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.161334F,-0.000000F,-1.161334F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_55",CubeListBuilder.create()
            .texOffs(403,64).addBox(-1.161334F,-29.075000F,-1.161334F,2.322667F,0.612500F,2.322667F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.161334F,-0.000000F,1.161334F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_56",CubeListBuilder.create()
            .texOffs(403,64).addBox(-1.161334F,-29.075000F,-1.161334F,2.322667F,0.612500F,2.322667F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.161334F,-0.000000F,-1.161334F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_57",CubeListBuilder.create()
            .texOffs(452,64).addBox(-1.084099F,-29.687500F,-1.084099F,2.168197F,0.612500F,2.168197F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.084099F,-0.000000F,1.084099F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_58",CubeListBuilder.create()
            .texOffs(452,64).addBox(-1.084099F,-29.687500F,-1.084099F,2.168197F,0.612500F,2.168197F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.084099F,-0.000000F,-1.084099F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_59",CubeListBuilder.create()
            .texOffs(452,64).addBox(-1.084099F,-29.687500F,-1.084099F,2.168197F,0.612500F,2.168197F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.084099F,-0.000000F,1.084099F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_60",CubeListBuilder.create()
            .texOffs(452,64).addBox(-1.084099F,-29.687500F,-1.084099F,2.168197F,0.612500F,2.168197F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.084099F,-0.000000F,-1.084099F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_61",CubeListBuilder.create()
            .texOffs(498,64).addBox(-0.994714F,-30.300000F,-0.994714F,1.989429F,0.612500F,1.989429F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.994714F,-0.000000F,0.994714F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_62",CubeListBuilder.create()
            .texOffs(498,64).addBox(-0.994714F,-30.300000F,-0.994714F,1.989429F,0.612500F,1.989429F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.994714F,-0.000000F,-0.994714F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_63",CubeListBuilder.create()
            .texOffs(498,64).addBox(-0.994714F,-30.300000F,-0.994714F,1.989429F,0.612500F,1.989429F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.994714F,-0.000000F,0.994714F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_64",CubeListBuilder.create()
            .texOffs(498,64).addBox(-0.994714F,-30.300000F,-0.994714F,1.989429F,0.612500F,1.989429F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.994714F,-0.000000F,-0.994714F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_65",CubeListBuilder.create()
            .texOffs(34,75).addBox(-0.889525F,-30.912500F,-0.889525F,1.779051F,0.612500F,1.779051F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.889525F,-0.000000F,0.889525F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_66",CubeListBuilder.create()
            .texOffs(34,75).addBox(-0.889525F,-30.912500F,-0.889525F,1.779051F,0.612500F,1.779051F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.889525F,-0.000000F,-0.889525F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_67",CubeListBuilder.create()
            .texOffs(34,75).addBox(-0.889525F,-30.912500F,-0.889525F,1.779051F,0.612500F,1.779051F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.889525F,-0.000000F,0.889525F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_68",CubeListBuilder.create()
            .texOffs(34,75).addBox(-0.889525F,-30.912500F,-0.889525F,1.779051F,0.612500F,1.779051F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.889525F,-0.000000F,-0.889525F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_69",CubeListBuilder.create()
            .texOffs(73,75).addBox(-0.762015F,-31.525000F,-0.762015F,1.524030F,0.612500F,1.524030F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.762015F,-0.000000F,0.762015F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_70",CubeListBuilder.create()
            .texOffs(73,75).addBox(-0.762015F,-31.525000F,-0.762015F,1.524030F,0.612500F,1.524030F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.762015F,-0.000000F,-0.762015F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_71",CubeListBuilder.create()
            .texOffs(73,75).addBox(-0.762015F,-31.525000F,-0.762015F,1.524030F,0.612500F,1.524030F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.762015F,-0.000000F,0.762015F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_72",CubeListBuilder.create()
            .texOffs(73,75).addBox(-0.762015F,-31.525000F,-0.762015F,1.524030F,0.612500F,1.524030F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.762015F,-0.000000F,-0.762015F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_73",CubeListBuilder.create()
            .texOffs(107,75).addBox(-0.598073F,-32.137500F,-0.598073F,1.196145F,0.612500F,1.196145F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.598073F,-0.000000F,0.598073F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_74",CubeListBuilder.create()
            .texOffs(107,75).addBox(-0.598073F,-32.137500F,-0.598073F,1.196145F,0.612500F,1.196145F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.598073F,-0.000000F,-0.598073F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_75",CubeListBuilder.create()
            .texOffs(107,75).addBox(-0.598073F,-32.137500F,-0.598073F,1.196145F,0.612500F,1.196145F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.598073F,-0.000000F,0.598073F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_76",CubeListBuilder.create()
            .texOffs(107,75).addBox(-0.598073F,-32.137500F,-0.598073F,1.196145F,0.612500F,1.196145F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.598073F,-0.000000F,-0.598073F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_77",CubeListBuilder.create()
            .texOffs(131,75).addBox(-0.349753F,-32.750000F,-0.349753F,0.699506F,0.612500F,0.699506F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.349753F,-0.000000F,0.349753F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_78",CubeListBuilder.create()
            .texOffs(131,75).addBox(-0.349753F,-32.750000F,-0.349753F,0.699506F,0.612500F,0.699506F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.349753F,-0.000000F,-0.349753F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_79",CubeListBuilder.create()
            .texOffs(131,75).addBox(-0.349753F,-32.750000F,-0.349753F,0.699506F,0.612500F,0.699506F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.349753F,-0.000000F,0.349753F,-0.000000F,0.785398F,-0.000000F));
        radome.addOrReplaceChild("part_80",CubeListBuilder.create()
            .texOffs(131,75).addBox(-0.349753F,-32.750000F,-0.349753F,0.699506F,0.612500F,0.699506F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.349753F,-0.000000F,-0.349753F,-0.000000F,0.785398F,-0.000000F));
        PartDefinition main_wing_0=root.addOrReplaceChild("main_wing_0",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        main_wing_0.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(137,75).addBox(3.300000F,-8.000000F,-0.380000F,1.000000F,21.000000F,0.760000F,new CubeDeformation(0F))
            .texOffs(144,75).addBox(3.800000F,-8.500000F,-0.180000F,0.410000F,22.450000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(3.800000F,-8.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(154,75).addBox(4.210000F,-7.500000F,-0.180000F,0.410000F,21.350000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(4.210000F,-7.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(159,75).addBox(4.620000F,-6.500000F,-0.180000F,0.410000F,20.250000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(4.620000F,-6.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(164,75).addBox(5.030000F,-5.500000F,-0.180000F,0.410000F,19.150000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(5.030000F,-5.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(169,75).addBox(5.440000F,-4.500000F,-0.180000F,0.410000F,18.050000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(5.440000F,-4.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(174,75).addBox(5.850000F,-3.500000F,-0.180000F,0.410000F,16.950000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(5.850000F,-3.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(179,75).addBox(6.260000F,-2.500000F,-0.180000F,0.410000F,15.850000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(6.260000F,-2.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(184,75).addBox(6.670000F,-1.500000F,-0.180000F,0.410000F,14.750000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(6.670000F,-1.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(189,75).addBox(7.080000F,-0.500000F,-0.180000F,0.410000F,13.650000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(7.080000F,-0.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(194,75).addBox(7.490000F,0.500000F,-0.180000F,0.410000F,12.550000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(7.490000F,0.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(199,75).addBox(7.900000F,1.500000F,-0.180000F,0.410000F,11.450000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(7.900000F,1.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(204,75).addBox(8.310000F,2.500000F,-0.180000F,0.410000F,10.350000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(8.310000F,2.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(209,75).addBox(8.720000F,3.500000F,-0.180000F,0.410000F,9.250000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(8.720000F,3.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(214,75).addBox(9.130000F,4.500000F,-0.180000F,0.410000F,8.150000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(9.130000F,4.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(219,75).addBox(9.540000F,5.500000F,-0.180000F,0.410000F,7.050000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(9.540000F,5.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(224,75).addBox(9.950000F,6.500000F,-0.180000F,0.410000F,5.950000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(9.950000F,6.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(229,75).addBox(10.360000F,7.500000F,-0.180000F,0.410000F,4.850000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(10.360000F,7.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(234,75).addBox(10.770000F,8.500000F,-0.180000F,0.410000F,3.750000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(10.770000F,8.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(239,75).addBox(11.180000F,9.500000F,-0.180000F,0.410000F,2.650000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(11.180000F,9.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(244,75).addBox(11.590000F,10.500000F,-0.180000F,0.410000F,1.550000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(11.590000F,10.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        PartDefinition main_wing_180=root.addOrReplaceChild("main_wing_180",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        main_wing_180.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(137,75).addBox(3.300000F,-8.000000F,-0.380000F,1.000000F,21.000000F,0.760000F,new CubeDeformation(0F))
            .texOffs(144,75).addBox(3.800000F,-8.500000F,-0.180000F,0.410000F,22.450000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(3.800000F,-8.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(154,75).addBox(4.210000F,-7.500000F,-0.180000F,0.410000F,21.350000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(4.210000F,-7.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(159,75).addBox(4.620000F,-6.500000F,-0.180000F,0.410000F,20.250000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(4.620000F,-6.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(164,75).addBox(5.030000F,-5.500000F,-0.180000F,0.410000F,19.150000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(5.030000F,-5.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(169,75).addBox(5.440000F,-4.500000F,-0.180000F,0.410000F,18.050000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(5.440000F,-4.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(174,75).addBox(5.850000F,-3.500000F,-0.180000F,0.410000F,16.950000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(5.850000F,-3.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(179,75).addBox(6.260000F,-2.500000F,-0.180000F,0.410000F,15.850000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(6.260000F,-2.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(184,75).addBox(6.670000F,-1.500000F,-0.180000F,0.410000F,14.750000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(6.670000F,-1.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(189,75).addBox(7.080000F,-0.500000F,-0.180000F,0.410000F,13.650000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(7.080000F,-0.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(194,75).addBox(7.490000F,0.500000F,-0.180000F,0.410000F,12.550000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(7.490000F,0.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(199,75).addBox(7.900000F,1.500000F,-0.180000F,0.410000F,11.450000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(7.900000F,1.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(204,75).addBox(8.310000F,2.500000F,-0.180000F,0.410000F,10.350000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(8.310000F,2.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(209,75).addBox(8.720000F,3.500000F,-0.180000F,0.410000F,9.250000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(8.720000F,3.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(214,75).addBox(9.130000F,4.500000F,-0.180000F,0.410000F,8.150000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(9.130000F,4.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(219,75).addBox(9.540000F,5.500000F,-0.180000F,0.410000F,7.050000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(9.540000F,5.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(224,75).addBox(9.950000F,6.500000F,-0.180000F,0.410000F,5.950000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(9.950000F,6.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(229,75).addBox(10.360000F,7.500000F,-0.180000F,0.410000F,4.850000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(10.360000F,7.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(234,75).addBox(10.770000F,8.500000F,-0.180000F,0.410000F,3.750000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(10.770000F,8.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(239,75).addBox(11.180000F,9.500000F,-0.180000F,0.410000F,2.650000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(11.180000F,9.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            .texOffs(244,75).addBox(11.590000F,10.500000F,-0.180000F,0.410000F,1.550000F,0.360000F,new CubeDeformation(0F))
            .texOffs(149,75).addBox(11.590000F,10.500000F,-0.190000F,0.410000F,0.150000F,0.380000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,3.141593F,-0.000000F));
        PartDefinition tail_fin_1=root.addOrReplaceChild("tail_fin_1",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        tail_fin_1.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(249,75).addBox(3.150000F,12.321429F,-0.150000F,0.500000F,12.350000F,0.300000F,new CubeDeformation(0F))
            .texOffs(254,75).addBox(3.650000F,12.964286F,-0.150000F,0.500000F,11.650000F,0.300000F,new CubeDeformation(0F))
            .texOffs(259,75).addBox(4.150000F,13.607143F,-0.150000F,0.500000F,10.950000F,0.300000F,new CubeDeformation(0F))
            .texOffs(264,75).addBox(4.650000F,14.250000F,-0.150000F,0.500000F,10.250000F,0.300000F,new CubeDeformation(0F))
            .texOffs(269,75).addBox(5.150000F,14.892857F,-0.150000F,0.500000F,9.550000F,0.300000F,new CubeDeformation(0F))
            .texOffs(274,75).addBox(5.650000F,15.535714F,-0.150000F,0.500000F,8.850000F,0.300000F,new CubeDeformation(0F))
            .texOffs(279,75).addBox(6.150000F,16.178571F,-0.150000F,0.500000F,8.150000F,0.300000F,new CubeDeformation(0F))
            .texOffs(284,75).addBox(6.650000F,16.821429F,-0.150000F,0.500000F,7.450000F,0.300000F,new CubeDeformation(0F))
            .texOffs(289,75).addBox(7.150000F,17.464286F,-0.150000F,0.500000F,6.750000F,0.300000F,new CubeDeformation(0F))
            .texOffs(294,75).addBox(7.650000F,18.107143F,-0.150000F,0.500000F,6.050000F,0.300000F,new CubeDeformation(0F))
            .texOffs(299,75).addBox(8.150000F,18.750000F,-0.150000F,0.500000F,5.350000F,0.300000F,new CubeDeformation(0F))
            .texOffs(304,75).addBox(8.650000F,19.392857F,-0.150000F,0.500000F,4.650000F,0.300000F,new CubeDeformation(0F))
            .texOffs(309,75).addBox(9.150000F,20.035714F,-0.150000F,0.500000F,3.950000F,0.300000F,new CubeDeformation(0F))
            .texOffs(314,75).addBox(9.650000F,20.678571F,-0.150000F,0.500000F,3.250000F,0.300000F,new CubeDeformation(0F))
            .texOffs(319,75).addBox(3.200000F,13.800000F,-0.240000F,0.400000F,11.100000F,0.480000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,-1.570796F,-0.000000F));
        PartDefinition tail_fin_2=root.addOrReplaceChild("tail_fin_2",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        tail_fin_2.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(249,75).addBox(3.150000F,12.321429F,-0.150000F,0.500000F,12.350000F,0.300000F,new CubeDeformation(0F))
            .texOffs(254,75).addBox(3.650000F,12.964286F,-0.150000F,0.500000F,11.650000F,0.300000F,new CubeDeformation(0F))
            .texOffs(259,75).addBox(4.150000F,13.607143F,-0.150000F,0.500000F,10.950000F,0.300000F,new CubeDeformation(0F))
            .texOffs(264,75).addBox(4.650000F,14.250000F,-0.150000F,0.500000F,10.250000F,0.300000F,new CubeDeformation(0F))
            .texOffs(269,75).addBox(5.150000F,14.892857F,-0.150000F,0.500000F,9.550000F,0.300000F,new CubeDeformation(0F))
            .texOffs(274,75).addBox(5.650000F,15.535714F,-0.150000F,0.500000F,8.850000F,0.300000F,new CubeDeformation(0F))
            .texOffs(279,75).addBox(6.150000F,16.178571F,-0.150000F,0.500000F,8.150000F,0.300000F,new CubeDeformation(0F))
            .texOffs(284,75).addBox(6.650000F,16.821429F,-0.150000F,0.500000F,7.450000F,0.300000F,new CubeDeformation(0F))
            .texOffs(289,75).addBox(7.150000F,17.464286F,-0.150000F,0.500000F,6.750000F,0.300000F,new CubeDeformation(0F))
            .texOffs(294,75).addBox(7.650000F,18.107143F,-0.150000F,0.500000F,6.050000F,0.300000F,new CubeDeformation(0F))
            .texOffs(299,75).addBox(8.150000F,18.750000F,-0.150000F,0.500000F,5.350000F,0.300000F,new CubeDeformation(0F))
            .texOffs(304,75).addBox(8.650000F,19.392857F,-0.150000F,0.500000F,4.650000F,0.300000F,new CubeDeformation(0F))
            .texOffs(309,75).addBox(9.150000F,20.035714F,-0.150000F,0.500000F,3.950000F,0.300000F,new CubeDeformation(0F))
            .texOffs(314,75).addBox(9.650000F,20.678571F,-0.150000F,0.500000F,3.250000F,0.300000F,new CubeDeformation(0F))
            .texOffs(319,75).addBox(3.200000F,13.800000F,-0.240000F,0.400000F,11.100000F,0.480000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.523599F,-0.000000F));
        PartDefinition tail_fin_3=root.addOrReplaceChild("tail_fin_3",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        tail_fin_3.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(249,75).addBox(3.150000F,12.321429F,-0.150000F,0.500000F,12.350000F,0.300000F,new CubeDeformation(0F))
            .texOffs(254,75).addBox(3.650000F,12.964286F,-0.150000F,0.500000F,11.650000F,0.300000F,new CubeDeformation(0F))
            .texOffs(259,75).addBox(4.150000F,13.607143F,-0.150000F,0.500000F,10.950000F,0.300000F,new CubeDeformation(0F))
            .texOffs(264,75).addBox(4.650000F,14.250000F,-0.150000F,0.500000F,10.250000F,0.300000F,new CubeDeformation(0F))
            .texOffs(269,75).addBox(5.150000F,14.892857F,-0.150000F,0.500000F,9.550000F,0.300000F,new CubeDeformation(0F))
            .texOffs(274,75).addBox(5.650000F,15.535714F,-0.150000F,0.500000F,8.850000F,0.300000F,new CubeDeformation(0F))
            .texOffs(279,75).addBox(6.150000F,16.178571F,-0.150000F,0.500000F,8.150000F,0.300000F,new CubeDeformation(0F))
            .texOffs(284,75).addBox(6.650000F,16.821429F,-0.150000F,0.500000F,7.450000F,0.300000F,new CubeDeformation(0F))
            .texOffs(289,75).addBox(7.150000F,17.464286F,-0.150000F,0.500000F,6.750000F,0.300000F,new CubeDeformation(0F))
            .texOffs(294,75).addBox(7.650000F,18.107143F,-0.150000F,0.500000F,6.050000F,0.300000F,new CubeDeformation(0F))
            .texOffs(299,75).addBox(8.150000F,18.750000F,-0.150000F,0.500000F,5.350000F,0.300000F,new CubeDeformation(0F))
            .texOffs(304,75).addBox(8.650000F,19.392857F,-0.150000F,0.500000F,4.650000F,0.300000F,new CubeDeformation(0F))
            .texOffs(309,75).addBox(9.150000F,20.035714F,-0.150000F,0.500000F,3.950000F,0.300000F,new CubeDeformation(0F))
            .texOffs(314,75).addBox(9.650000F,20.678571F,-0.150000F,0.500000F,3.250000F,0.300000F,new CubeDeformation(0F))
            .texOffs(319,75).addBox(3.200000F,13.800000F,-0.240000F,0.400000F,11.100000F,0.480000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,2.617994F,-0.000000F));
        PartDefinition nozzle=root.addOrReplaceChild("nozzle",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        nozzle.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            .texOffs(341,75).addBox(-2.480000F,24.800000F,-1.027250F,4.960000F,0.030000F,2.054499F,new CubeDeformation(0F))
            .texOffs(359,75).addBox(-1.027250F,24.800000F,-2.480000F,2.054499F,0.030000F,4.960000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        nozzle.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.785398F,-0.000000F));
        nozzle.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,1.570796F,-0.000000F));
        nozzle.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,2.356194F,-0.000000F));
        nozzle.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,3.141593F,-0.000000F));
        nozzle.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,3.926991F,-0.000000F));
        nozzle.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,4.712389F,-0.000000F));
        nozzle.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(324,75).addBox(2.620000F,24.800000F,-1.201219F,0.280000F,0.450000F,2.402439F,new CubeDeformation(0F))
            .texOffs(333,75).addBox(2.480000F,24.780000F,-1.076955F,0.120000F,0.370000F,2.153911F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,5.497787F,-0.000000F));
        nozzle.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(377,75).addBox(-1.027250F,24.800000F,-1.027250F,2.054499F,0.030000F,2.054499F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.027250F,-0.000000F,1.027250F,-0.000000F,0.785398F,-0.000000F));
        nozzle.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(377,75).addBox(-1.027250F,24.800000F,-1.027250F,2.054499F,0.030000F,2.054499F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.027250F,-0.000000F,-1.027250F,-0.000000F,0.785398F,-0.000000F));
        nozzle.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(377,75).addBox(-1.027250F,24.800000F,-1.027250F,2.054499F,0.030000F,2.054499F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.027250F,-0.000000F,1.027250F,-0.000000F,0.785398F,-0.000000F));
        nozzle.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(377,75).addBox(-1.027250F,24.800000F,-1.027250F,2.054499F,0.030000F,2.054499F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.027250F,-0.000000F,-1.027250F,-0.000000F,0.785398F,-0.000000F));
        PartDefinition details=root.addOrReplaceChild("details",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        details.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(389,75).addBox(-3.812000F,17.925000F,-1.578982F,7.624000F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(414,75).addBox(-1.578982F,17.925000F,-3.812000F,3.157964F,0.075000F,7.624000F,new CubeDeformation(0F))
            .texOffs(389,75).addBox(-3.812000F,6.925000F,-1.578982F,7.624000F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(414,75).addBox(-1.578982F,6.925000F,-3.812000F,3.157964F,0.075000F,7.624000F,new CubeDeformation(0F))
            .texOffs(389,75).addBox(-3.812000F,-10.075000F,-1.578982F,7.624000F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(414,75).addBox(-1.578982F,-10.075000F,-3.812000F,3.157964F,0.075000F,7.624000F,new CubeDeformation(0F))
            .texOffs(389,75).addBox(-3.812000F,-20.375000F,-1.578982F,7.624000F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(414,75).addBox(-1.578982F,-20.375000F,-3.812000F,3.157964F,0.075000F,7.624000F,new CubeDeformation(0F))
            .texOffs(455,75).addBox(-3.833188F,-4.500000F,-1.200000F,0.106375F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(460,75).addBox(-3.934357F,-6.000000F,-1.200000F,0.308714F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(466,75).addBox(-4.020416F,-7.500000F,-1.200000F,0.480833F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(472,75).addBox(-4.082942F,-9.000000F,-1.200000F,0.605884F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(478,75).addBox(-4.115814F,-10.500000F,-1.200000F,0.671628F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(478,75).addBox(-4.115814F,-12.000000F,-1.200000F,0.671628F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(472,75).addBox(-4.082942F,-13.500000F,-1.200000F,0.605884F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(466,75).addBox(-4.020416F,-15.000000F,-1.200000F,0.480833F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(460,75).addBox(-3.934357F,-16.500000F,-1.200000F,0.308714F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(455,75).addBox(-3.833188F,-18.000000F,-1.200000F,0.106375F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(455,75).addBox(3.726812F,-4.500000F,-1.200000F,0.106375F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(460,75).addBox(3.625643F,-6.000000F,-1.200000F,0.308714F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(466,75).addBox(3.539584F,-7.500000F,-1.200000F,0.480833F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(472,75).addBox(3.477058F,-9.000000F,-1.200000F,0.605884F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(478,75).addBox(3.444186F,-10.500000F,-1.200000F,0.671628F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(478,75).addBox(3.444186F,-12.000000F,-1.200000F,0.671628F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(472,75).addBox(3.477058F,-13.500000F,-1.200000F,0.605884F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(466,75).addBox(3.539584F,-15.000000F,-1.200000F,0.480833F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(460,75).addBox(3.625643F,-16.500000F,-1.200000F,0.308714F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(455,75).addBox(3.726812F,-18.000000F,-1.200000F,0.106375F,1.500000F,0.750000F,new CubeDeformation(0F))
            .texOffs(484,75).addBox(-0.850000F,-16.200000F,3.730000F,1.700000F,3.700000F,0.110000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        details.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(439,75).addBox(-1.578982F,17.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,6.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-10.075000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-20.375000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.578982F,-0.000000F,1.578982F,-0.000000F,0.785398F,-0.000000F));
        details.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(439,75).addBox(-1.578982F,17.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,6.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-10.075000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-20.375000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(1.578982F,-0.000000F,-1.578982F,-0.000000F,0.785398F,-0.000000F));
        details.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(439,75).addBox(-1.578982F,17.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,6.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-10.075000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-20.375000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.578982F,-0.000000F,1.578982F,-0.000000F,0.785398F,-0.000000F));
        details.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(439,75).addBox(-1.578982F,17.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,6.925000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-10.075000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            .texOffs(439,75).addBox(-1.578982F,-20.375000F,-1.578982F,3.157964F,0.075000F,3.157964F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-1.578982F,-0.000000F,-1.578982F,-0.000000F,0.785398F,-0.000000F));
        PartDefinition booster=root.addOrReplaceChild("booster",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,8.000000F,-6.000000F,0.087266F,0.000000F,-0.000000F));
        booster.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(491,75).addBox(-1.450000F,-9.500000F,-0.600610F,2.900000F,17.500000F,1.201219F,new CubeDeformation(0F))
            .texOffs(2,101).addBox(-0.600610F,-9.500000F,-1.450000F,1.201219F,17.500000F,2.900000F,new CubeDeformation(0F))
            .texOffs(22,101).addBox(-1.500000F,7.480000F,-0.621320F,3.000000F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(34,101).addBox(-0.621320F,7.480000F,-1.500000F,1.242641F,0.420000F,3.000000F,new CubeDeformation(0F))
            .texOffs(22,101).addBox(-1.500000F,-1.920000F,-0.621320F,3.000000F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(34,101).addBox(-0.621320F,-1.920000F,-1.500000F,1.242641F,0.420000F,3.000000F,new CubeDeformation(0F))
            .texOffs(22,101).addBox(-1.500000F,-9.120000F,-0.621320F,3.000000F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(34,101).addBox(-0.621320F,-9.120000F,-1.500000F,1.242641F,0.420000F,3.000000F,new CubeDeformation(0F))
            .texOffs(54,101).addBox(-1.400000F,-9.750000F,-0.579899F,2.800000F,0.250000F,1.159798F,new CubeDeformation(0F))
            .texOffs(65,101).addBox(-0.579899F,-9.750000F,-1.400000F,1.159798F,0.250000F,2.800000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        booster.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(14,101).addBox(-0.600610F,-9.500000F,-0.600610F,1.201219F,17.500000F,1.201219F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.600610F,-0.000000F,0.600610F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(14,101).addBox(-0.600610F,-9.500000F,-0.600610F,1.201219F,17.500000F,1.201219F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.600610F,-0.000000F,-0.600610F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(14,101).addBox(-0.600610F,-9.500000F,-0.600610F,1.201219F,17.500000F,1.201219F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.600610F,-0.000000F,0.600610F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(14,101).addBox(-0.600610F,-9.500000F,-0.600610F,1.201219F,17.500000F,1.201219F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.600610F,-0.000000F,-0.600610F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(46,101).addBox(-0.621320F,7.480000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-1.920000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-9.120000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.621320F,-0.000000F,0.621320F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(46,101).addBox(-0.621320F,7.480000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-1.920000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-9.120000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.621320F,-0.000000F,-0.621320F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(46,101).addBox(-0.621320F,7.480000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-1.920000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-9.120000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.621320F,-0.000000F,0.621320F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(46,101).addBox(-0.621320F,7.480000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-1.920000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            .texOffs(46,101).addBox(-0.621320F,-9.120000F,-0.621320F,1.242641F,0.420000F,1.242641F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.621320F,-0.000000F,-0.621320F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(76,101).addBox(-0.579899F,-9.750000F,-0.579899F,1.159798F,0.250000F,1.159798F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.579899F,-0.000000F,0.579899F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(76,101).addBox(-0.579899F,-9.750000F,-0.579899F,1.159798F,0.250000F,1.159798F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.579899F,-0.000000F,-0.579899F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(76,101).addBox(-0.579899F,-9.750000F,-0.579899F,1.159798F,0.250000F,1.159798F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.579899F,-0.000000F,0.579899F,-0.000000F,0.785398F,-0.000000F));
        booster.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(76,101).addBox(-0.579899F,-9.750000F,-0.579899F,1.159798F,0.250000F,1.159798F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.579899F,-0.000000F,-0.579899F,-0.000000F,0.785398F,-0.000000F));
        PartDefinition booster_outlet=root.addOrReplaceChild("booster_outlet",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,15.969558F,-5.302754F,-0.610865F,0.000000F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(84,101).addBox(-1.350000F,-0.600000F,-0.559188F,2.700000F,1.100000F,1.118377F,new CubeDeformation(0F))
            .texOffs(95,101).addBox(-0.559188F,-0.600000F,-1.350000F,1.118377F,1.100000F,2.700000F,new CubeDeformation(0F))
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            .texOffs(144,101).addBox(-1.100000F,0.500000F,-0.455635F,2.200000F,0.050000F,0.911270F,new CubeDeformation(0F))
            .texOffs(154,101).addBox(-0.455635F,0.500000F,-1.100000F,0.911270F,0.050000F,2.200000F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_1",CubeListBuilder.create()
            .texOffs(106,101).addBox(-0.559188F,-0.600000F,-0.559188F,1.118377F,1.100000F,1.118377F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.559188F,-0.000000F,0.559188F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_2",CubeListBuilder.create()
            .texOffs(106,101).addBox(-0.559188F,-0.600000F,-0.559188F,1.118377F,1.100000F,1.118377F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.559188F,-0.000000F,-0.559188F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_3",CubeListBuilder.create()
            .texOffs(106,101).addBox(-0.559188F,-0.600000F,-0.559188F,1.118377F,1.100000F,1.118377F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.559188F,-0.000000F,0.559188F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_4",CubeListBuilder.create()
            .texOffs(106,101).addBox(-0.559188F,-0.600000F,-0.559188F,1.118377F,1.100000F,1.118377F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.559188F,-0.000000F,-0.559188F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_5",CubeListBuilder.create()
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_6",CubeListBuilder.create()
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,1.570796F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_7",CubeListBuilder.create()
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,2.356194F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_8",CubeListBuilder.create()
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,3.141593F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_9",CubeListBuilder.create()
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,3.926991F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_10",CubeListBuilder.create()
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,4.712389F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_11",CubeListBuilder.create()
            .texOffs(114,101).addBox(1.300000F,2.980000F,-0.613036F,0.180000F,0.620000F,1.226072F,new CubeDeformation(0F))
            .texOffs(120,101).addBox(1.212500F,2.360000F,-0.576792F,0.180000F,0.620000F,1.153585F,new CubeDeformation(0F))
            .texOffs(126,101).addBox(1.125000F,1.740000F,-0.540549F,0.180000F,0.620000F,1.081097F,new CubeDeformation(0F))
            .texOffs(132,101).addBox(1.037500F,1.120000F,-0.504305F,0.180000F,0.620000F,1.008610F,new CubeDeformation(0F))
            .texOffs(138,101).addBox(0.950000F,0.500000F,-0.468061F,0.180000F,0.620000F,0.936123F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,5.497787F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_12",CubeListBuilder.create()
            .texOffs(164,101).addBox(-0.455635F,0.500000F,-0.455635F,0.911270F,0.050000F,0.911270F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.455635F,-0.000000F,0.455635F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_13",CubeListBuilder.create()
            .texOffs(164,101).addBox(-0.455635F,0.500000F,-0.455635F,0.911270F,0.050000F,0.911270F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.455635F,-0.000000F,-0.455635F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_14",CubeListBuilder.create()
            .texOffs(164,101).addBox(-0.455635F,0.500000F,-0.455635F,0.911270F,0.050000F,0.911270F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.455635F,-0.000000F,0.455635F,-0.000000F,0.785398F,-0.000000F));
        booster_outlet.addOrReplaceChild("part_15",CubeListBuilder.create()
            .texOffs(164,101).addBox(-0.455635F,0.500000F,-0.455635F,0.911270F,0.050000F,0.911270F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(-0.455635F,-0.000000F,-0.455635F,-0.000000F,0.785398F,-0.000000F));
        PartDefinition booster_mounts=root.addOrReplaceChild("booster_mounts",CubeListBuilder.create(),PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        booster_mounts.addOrReplaceChild("part_0",CubeListBuilder.create()
            .texOffs(171,101).addBox(-0.520000F,10.100000F,-4.388533F,1.040000F,0.900000F,0.888533F,new CubeDeformation(0F))
            .texOffs(178,101).addBox(-0.520000F,0.100000F,-5.260090F,1.040000F,0.900000F,1.760090F,new CubeDeformation(0F))
            ,PartPose.offsetAndRotation(0.000000F,0.000000F,0.000000F,-0.000000F,0.000000F,-0.000000F));
        return LayerDefinition.create(mesh,512,512);
    }
    @Override public void setupAnim(T entity,float a,float b,float c,float yaw,float pitch) {}
    @Override public void renderToBuffer(PoseStack pose,VertexConsumer buffer,int light,int overlay,float r,float g,float b,float a) {
        pose.pushPose(); pose.scale(1.6F,1.6F,1.6F);
        root.render(pose,buffer,light,overlay,r,g,b,a); pose.popPose();
    }
}
