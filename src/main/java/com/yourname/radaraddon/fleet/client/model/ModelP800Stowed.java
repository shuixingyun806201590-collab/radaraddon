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
public class ModelP800Stowed<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/oniks_stowed"), "main");
    private final ModelPart root;
    public ModelP800Stowed(ModelPart bakedRoot) { root = bakedRoot.getChild("stowed"); }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("stowed", CubeListBuilder.create(), PartPose.ZERO);
        com.yourname.radaraddon.fleet.client.FleetOniksHead.add(root);
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition intake = root.addOrReplaceChild("intake", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition centrebody = root.addOrReplaceChild("centrebody", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition fairings = root.addOrReplaceChild("fairings", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition details = root.addOrReplaceChild("details", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tail = root.addOrReplaceChild("tail", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_main_1 = root.addOrReplaceChild("stowed_main_1", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_tail_1 = root.addOrReplaceChild("stowed_tail_1", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_main_2 = root.addOrReplaceChild("stowed_main_2", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_tail_2 = root.addOrReplaceChild("stowed_tail_2", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_main_3 = root.addOrReplaceChild("stowed_main_3", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_tail_3 = root.addOrReplaceChild("stowed_tail_3", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_main_4 = root.addOrReplaceChild("stowed_main_4", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition stowed_tail_4 = root.addOrReplaceChild("stowed_tail_4", CubeListBuilder.create(), PartPose.ZERO);
        body.addOrReplaceChild("body_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-3.350000F, -35.000000F, -1.387615F, 6.700000F, 40.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(-1.387615F, -35.000000F, -3.350000F, 2.775231F, 40.000000F, 6.700000F, new CubeDeformation(0F))
            .texOffs(61, 2).addBox(-3.350000F, 5.000000F, -1.387615F, 6.700000F, 35.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(83, 2).addBox(-1.387615F, 5.000000F, -3.350000F, 2.775231F, 35.000000F, 6.700000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        body.addOrReplaceChild("body_r45", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-1.387615F, -35.000000F, 0.574769F, 2.775231F, 40.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(0.574769F, -35.000000F, -1.387615F, 2.775231F, 40.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-3.350000F, -35.000000F, -1.387615F, 2.775231F, 40.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.387615F, -35.000000F, -3.350000F, 2.775231F, 40.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(105, 2).addBox(-1.387615F, 5.000000F, 0.574769F, 2.775231F, 35.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(105, 2).addBox(0.574769F, 5.000000F, -1.387615F, 2.775231F, 35.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(105, 2).addBox(-3.350000F, 5.000000F, -1.387615F, 2.775231F, 35.000000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(105, 2).addBox(-1.387615F, 5.000000F, -3.350000F, 2.775231F, 35.000000F, 2.775231F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        intake.addOrReplaceChild("intake_r0", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            .texOffs(148, 2).addBox(-3.150000F, -35.070000F, -1.304773F, 6.300000F, 0.070000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(169, 2).addBox(-1.304773F, -35.070000F, -3.150000F, 2.609545F, 0.070000F, 6.300000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        intake.addOrReplaceChild("intake_r45", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            .texOffs(190, 2).addBox(-1.304773F, -35.070000F, 0.540455F, 2.609545F, 0.070000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(190, 2).addBox(0.540455F, -35.070000F, -1.304773F, 2.609545F, 0.070000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(190, 2).addBox(-3.150000F, -35.070000F, -1.304773F, 2.609545F, 0.070000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(190, 2).addBox(-1.304773F, -35.070000F, -3.150000F, 2.609545F, 0.070000F, 2.609545F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        intake.addOrReplaceChild("intake_r90", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        intake.addOrReplaceChild("intake_r135", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        intake.addOrReplaceChild("intake_r180", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        intake.addOrReplaceChild("intake_r225", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        intake.addOrReplaceChild("intake_r270", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        intake.addOrReplaceChild("intake_r315", CubeListBuilder.create()
            .texOffs(120, 2).addBox(3.160000F, -39.150000F, -1.387615F, 0.190000F, 4.150000F, 2.775231F, new CubeDeformation(0F))
            .texOffs(129, 2).addBox(3.060000F, -38.950000F, -1.308915F, 0.100000F, 3.890000F, 2.617830F, new CubeDeformation(0F))
            .texOffs(138, 2).addBox(3.150000F, -39.250000F, -1.395900F, 0.220000F, 0.300000F, 2.791799F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        centrebody.addOrReplaceChild("centrebody_r0", CubeListBuilder.create()
            .texOffs(204, 2).addBox(-1.930000F, -35.510556F, -0.799432F, 3.860000F, 0.440556F, 1.598864F, new CubeDeformation(0F))
            .texOffs(218, 2).addBox(-0.799432F, -35.510556F, -1.930000F, 1.598864F, 0.440556F, 3.860000F, new CubeDeformation(0F))
            .texOffs(242, 2).addBox(-1.824722F, -35.951111F, -0.755825F, 3.649444F, 0.440556F, 1.511649F, new CubeDeformation(0F))
            .texOffs(256, 2).addBox(-0.755825F, -35.951111F, -1.824722F, 1.511649F, 0.440556F, 3.649444F, new CubeDeformation(0F))
            .texOffs(280, 2).addBox(-1.719444F, -36.391667F, -0.712217F, 3.438889F, 0.440556F, 1.424434F, new CubeDeformation(0F))
            .texOffs(293, 2).addBox(-0.712217F, -36.391667F, -1.719444F, 1.424434F, 0.440556F, 3.438889F, new CubeDeformation(0F))
            .texOffs(315, 2).addBox(-1.614167F, -36.832222F, -0.668610F, 3.228333F, 0.440556F, 1.337219F, new CubeDeformation(0F))
            .texOffs(328, 2).addBox(-0.668610F, -36.832222F, -1.614167F, 1.337219F, 0.440556F, 3.228333F, new CubeDeformation(0F))
            .texOffs(350, 2).addBox(-1.508889F, -37.272778F, -0.625002F, 3.017778F, 0.440556F, 1.250004F, new CubeDeformation(0F))
            .texOffs(362, 2).addBox(-0.625002F, -37.272778F, -1.508889F, 1.250004F, 0.440556F, 3.017778F, new CubeDeformation(0F))
            .texOffs(382, 2).addBox(-1.403611F, -37.713333F, -0.581395F, 2.807222F, 0.440556F, 1.162790F, new CubeDeformation(0F))
            .texOffs(393, 2).addBox(-0.581395F, -37.713333F, -1.403611F, 1.162790F, 0.440556F, 2.807222F, new CubeDeformation(0F))
            .texOffs(412, 2).addBox(-1.298333F, -38.153889F, -0.537787F, 2.596667F, 0.440556F, 1.075575F, new CubeDeformation(0F))
            .texOffs(423, 2).addBox(-0.537787F, -38.153889F, -1.298333F, 1.075575F, 0.440556F, 2.596667F, new CubeDeformation(0F))
            .texOffs(442, 2).addBox(-1.193056F, -38.594444F, -0.494180F, 2.386111F, 0.440556F, 0.988360F, new CubeDeformation(0F))
            .texOffs(452, 2).addBox(-0.494180F, -38.594444F, -1.193056F, 0.988360F, 0.440556F, 2.386111F, new CubeDeformation(0F))
            .texOffs(469, 2).addBox(-1.087778F, -39.035000F, -0.450572F, 2.175556F, 0.440556F, 0.901145F, new CubeDeformation(0F))
            .texOffs(479, 2).addBox(-0.450572F, -39.035000F, -1.087778F, 0.901145F, 0.440556F, 2.175556F, new CubeDeformation(0F))
            .texOffs(496, 2).addBox(-0.982500F, -39.475556F, -0.406965F, 1.965000F, 0.440556F, 0.813930F, new CubeDeformation(0F))
            .texOffs(2, 52).addBox(-0.406965F, -39.475556F, -0.982500F, 0.813930F, 0.440556F, 1.965000F, new CubeDeformation(0F))
            .texOffs(18, 52).addBox(-0.877222F, -39.916111F, -0.363357F, 1.754444F, 0.440556F, 0.726715F, new CubeDeformation(0F))
            .texOffs(26, 52).addBox(-0.363357F, -39.916111F, -0.877222F, 0.726715F, 0.440556F, 1.754444F, new CubeDeformation(0F))
            .texOffs(40, 52).addBox(-0.771944F, -40.356667F, -0.319750F, 1.543889F, 0.440556F, 0.639500F, new CubeDeformation(0F))
            .texOffs(48, 52).addBox(-0.319750F, -40.356667F, -0.771944F, 0.639500F, 0.440556F, 1.543889F, new CubeDeformation(0F))
            .texOffs(62, 52).addBox(-0.666667F, -40.797222F, -0.276142F, 1.333333F, 0.440556F, 0.552285F, new CubeDeformation(0F))
            .texOffs(69, 52).addBox(-0.276142F, -40.797222F, -0.666667F, 0.552285F, 0.440556F, 1.333333F, new CubeDeformation(0F))
            .texOffs(82, 52).addBox(-0.561389F, -41.237778F, -0.232535F, 1.122778F, 0.440556F, 0.465070F, new CubeDeformation(0F))
            .texOffs(89, 52).addBox(-0.232535F, -41.237778F, -0.561389F, 0.465070F, 0.440556F, 1.122778F, new CubeDeformation(0F))
            .texOffs(101, 52).addBox(-0.456111F, -41.678333F, -0.188927F, 0.912222F, 0.440556F, 0.377855F, new CubeDeformation(0F))
            .texOffs(107, 52).addBox(-0.188927F, -41.678333F, -0.456111F, 0.377855F, 0.440556F, 0.912222F, new CubeDeformation(0F))
            .texOffs(118, 52).addBox(-0.350833F, -42.118889F, -0.145320F, 0.701667F, 0.440556F, 0.290640F, new CubeDeformation(0F))
            .texOffs(123, 52).addBox(-0.145320F, -42.118889F, -0.350833F, 0.290640F, 0.440556F, 0.701667F, new CubeDeformation(0F))
            .texOffs(133, 52).addBox(-0.245556F, -42.559444F, -0.101712F, 0.491111F, 0.440556F, 0.203425F, new CubeDeformation(0F))
            .texOffs(138, 52).addBox(-0.101712F, -42.559444F, -0.245556F, 0.203425F, 0.440556F, 0.491111F, new CubeDeformation(0F))
            .texOffs(147, 52).addBox(-0.140278F, -43.000000F, -0.058105F, 0.280556F, 0.440556F, 0.116210F, new CubeDeformation(0F))
            .texOffs(151, 52).addBox(-0.058105F, -43.000000F, -0.140278F, 0.116210F, 0.440556F, 0.280556F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        centrebody.addOrReplaceChild("centrebody_r45", CubeListBuilder.create()
            .texOffs(232, 2).addBox(-0.799432F, -35.510556F, 0.331136F, 1.598864F, 0.440556F, 1.598864F, new CubeDeformation(0F))
            .texOffs(232, 2).addBox(0.331136F, -35.510556F, -0.799432F, 1.598864F, 0.440556F, 1.598864F, new CubeDeformation(0F))
            .texOffs(232, 2).addBox(-1.930000F, -35.510556F, -0.799432F, 1.598864F, 0.440556F, 1.598864F, new CubeDeformation(0F))
            .texOffs(232, 2).addBox(-0.799432F, -35.510556F, -1.930000F, 1.598864F, 0.440556F, 1.598864F, new CubeDeformation(0F))
            .texOffs(270, 2).addBox(-0.755825F, -35.951111F, 0.313073F, 1.511649F, 0.440556F, 1.511649F, new CubeDeformation(0F))
            .texOffs(270, 2).addBox(0.313073F, -35.951111F, -0.755825F, 1.511649F, 0.440556F, 1.511649F, new CubeDeformation(0F))
            .texOffs(270, 2).addBox(-1.824722F, -35.951111F, -0.755825F, 1.511649F, 0.440556F, 1.511649F, new CubeDeformation(0F))
            .texOffs(270, 2).addBox(-0.755825F, -35.951111F, -1.824722F, 1.511649F, 0.440556F, 1.511649F, new CubeDeformation(0F))
            .texOffs(306, 2).addBox(-0.712217F, -36.391667F, 0.295010F, 1.424434F, 0.440556F, 1.424434F, new CubeDeformation(0F))
            .texOffs(306, 2).addBox(0.295010F, -36.391667F, -0.712217F, 1.424434F, 0.440556F, 1.424434F, new CubeDeformation(0F))
            .texOffs(306, 2).addBox(-1.719444F, -36.391667F, -0.712217F, 1.424434F, 0.440556F, 1.424434F, new CubeDeformation(0F))
            .texOffs(306, 2).addBox(-0.712217F, -36.391667F, -1.719444F, 1.424434F, 0.440556F, 1.424434F, new CubeDeformation(0F))
            .texOffs(341, 2).addBox(-0.668610F, -36.832222F, 0.276947F, 1.337219F, 0.440556F, 1.337219F, new CubeDeformation(0F))
            .texOffs(341, 2).addBox(0.276947F, -36.832222F, -0.668610F, 1.337219F, 0.440556F, 1.337219F, new CubeDeformation(0F))
            .texOffs(341, 2).addBox(-1.614167F, -36.832222F, -0.668610F, 1.337219F, 0.440556F, 1.337219F, new CubeDeformation(0F))
            .texOffs(341, 2).addBox(-0.668610F, -36.832222F, -1.614167F, 1.337219F, 0.440556F, 1.337219F, new CubeDeformation(0F))
            .texOffs(374, 2).addBox(-0.625002F, -37.272778F, 0.258884F, 1.250004F, 0.440556F, 1.250004F, new CubeDeformation(0F))
            .texOffs(374, 2).addBox(0.258884F, -37.272778F, -0.625002F, 1.250004F, 0.440556F, 1.250004F, new CubeDeformation(0F))
            .texOffs(374, 2).addBox(-1.508889F, -37.272778F, -0.625002F, 1.250004F, 0.440556F, 1.250004F, new CubeDeformation(0F))
            .texOffs(374, 2).addBox(-0.625002F, -37.272778F, -1.508889F, 1.250004F, 0.440556F, 1.250004F, new CubeDeformation(0F))
            .texOffs(404, 2).addBox(-0.581395F, -37.713333F, 0.240822F, 1.162790F, 0.440556F, 1.162790F, new CubeDeformation(0F))
            .texOffs(404, 2).addBox(0.240822F, -37.713333F, -0.581395F, 1.162790F, 0.440556F, 1.162790F, new CubeDeformation(0F))
            .texOffs(404, 2).addBox(-1.403611F, -37.713333F, -0.581395F, 1.162790F, 0.440556F, 1.162790F, new CubeDeformation(0F))
            .texOffs(404, 2).addBox(-0.581395F, -37.713333F, -1.403611F, 1.162790F, 0.440556F, 1.162790F, new CubeDeformation(0F))
            .texOffs(434, 2).addBox(-0.537787F, -38.153889F, 0.222759F, 1.075575F, 0.440556F, 1.075575F, new CubeDeformation(0F))
            .texOffs(434, 2).addBox(0.222759F, -38.153889F, -0.537787F, 1.075575F, 0.440556F, 1.075575F, new CubeDeformation(0F))
            .texOffs(434, 2).addBox(-1.298333F, -38.153889F, -0.537787F, 1.075575F, 0.440556F, 1.075575F, new CubeDeformation(0F))
            .texOffs(434, 2).addBox(-0.537787F, -38.153889F, -1.298333F, 1.075575F, 0.440556F, 1.075575F, new CubeDeformation(0F))
            .texOffs(462, 2).addBox(-0.494180F, -38.594444F, 0.204696F, 0.988360F, 0.440556F, 0.988360F, new CubeDeformation(0F))
            .texOffs(462, 2).addBox(0.204696F, -38.594444F, -0.494180F, 0.988360F, 0.440556F, 0.988360F, new CubeDeformation(0F))
            .texOffs(462, 2).addBox(-1.193056F, -38.594444F, -0.494180F, 0.988360F, 0.440556F, 0.988360F, new CubeDeformation(0F))
            .texOffs(462, 2).addBox(-0.494180F, -38.594444F, -1.193056F, 0.988360F, 0.440556F, 0.988360F, new CubeDeformation(0F))
            .texOffs(489, 2).addBox(-0.450572F, -39.035000F, 0.186633F, 0.901145F, 0.440556F, 0.901145F, new CubeDeformation(0F))
            .texOffs(489, 2).addBox(0.186633F, -39.035000F, -0.450572F, 0.901145F, 0.440556F, 0.901145F, new CubeDeformation(0F))
            .texOffs(489, 2).addBox(-1.087778F, -39.035000F, -0.450572F, 0.901145F, 0.440556F, 0.901145F, new CubeDeformation(0F))
            .texOffs(489, 2).addBox(-0.450572F, -39.035000F, -1.087778F, 0.901145F, 0.440556F, 0.901145F, new CubeDeformation(0F))
            .texOffs(11, 52).addBox(-0.406965F, -39.475556F, 0.168570F, 0.813930F, 0.440556F, 0.813930F, new CubeDeformation(0F))
            .texOffs(11, 52).addBox(0.168570F, -39.475556F, -0.406965F, 0.813930F, 0.440556F, 0.813930F, new CubeDeformation(0F))
            .texOffs(11, 52).addBox(-0.982500F, -39.475556F, -0.406965F, 0.813930F, 0.440556F, 0.813930F, new CubeDeformation(0F))
            .texOffs(11, 52).addBox(-0.406965F, -39.475556F, -0.982500F, 0.813930F, 0.440556F, 0.813930F, new CubeDeformation(0F))
            .texOffs(34, 52).addBox(-0.363357F, -39.916111F, 0.150508F, 0.726715F, 0.440556F, 0.726715F, new CubeDeformation(0F))
            .texOffs(34, 52).addBox(0.150508F, -39.916111F, -0.363357F, 0.726715F, 0.440556F, 0.726715F, new CubeDeformation(0F))
            .texOffs(34, 52).addBox(-0.877222F, -39.916111F, -0.363357F, 0.726715F, 0.440556F, 0.726715F, new CubeDeformation(0F))
            .texOffs(34, 52).addBox(-0.363357F, -39.916111F, -0.877222F, 0.726715F, 0.440556F, 0.726715F, new CubeDeformation(0F))
            .texOffs(56, 52).addBox(-0.319750F, -40.356667F, 0.132445F, 0.639500F, 0.440556F, 0.639500F, new CubeDeformation(0F))
            .texOffs(56, 52).addBox(0.132445F, -40.356667F, -0.319750F, 0.639500F, 0.440556F, 0.639500F, new CubeDeformation(0F))
            .texOffs(56, 52).addBox(-0.771944F, -40.356667F, -0.319750F, 0.639500F, 0.440556F, 0.639500F, new CubeDeformation(0F))
            .texOffs(56, 52).addBox(-0.319750F, -40.356667F, -0.771944F, 0.639500F, 0.440556F, 0.639500F, new CubeDeformation(0F))
            .texOffs(76, 52).addBox(-0.276142F, -40.797222F, 0.114382F, 0.552285F, 0.440556F, 0.552285F, new CubeDeformation(0F))
            .texOffs(76, 52).addBox(0.114382F, -40.797222F, -0.276142F, 0.552285F, 0.440556F, 0.552285F, new CubeDeformation(0F))
            .texOffs(76, 52).addBox(-0.666667F, -40.797222F, -0.276142F, 0.552285F, 0.440556F, 0.552285F, new CubeDeformation(0F))
            .texOffs(76, 52).addBox(-0.276142F, -40.797222F, -0.666667F, 0.552285F, 0.440556F, 0.552285F, new CubeDeformation(0F))
            .texOffs(96, 52).addBox(-0.232535F, -41.237778F, 0.096319F, 0.465070F, 0.440556F, 0.465070F, new CubeDeformation(0F))
            .texOffs(96, 52).addBox(0.096319F, -41.237778F, -0.232535F, 0.465070F, 0.440556F, 0.465070F, new CubeDeformation(0F))
            .texOffs(96, 52).addBox(-0.561389F, -41.237778F, -0.232535F, 0.465070F, 0.440556F, 0.465070F, new CubeDeformation(0F))
            .texOffs(96, 52).addBox(-0.232535F, -41.237778F, -0.561389F, 0.465070F, 0.440556F, 0.465070F, new CubeDeformation(0F))
            .texOffs(113, 52).addBox(-0.188927F, -41.678333F, 0.078256F, 0.377855F, 0.440556F, 0.377855F, new CubeDeformation(0F))
            .texOffs(113, 52).addBox(0.078256F, -41.678333F, -0.188927F, 0.377855F, 0.440556F, 0.377855F, new CubeDeformation(0F))
            .texOffs(113, 52).addBox(-0.456111F, -41.678333F, -0.188927F, 0.377855F, 0.440556F, 0.377855F, new CubeDeformation(0F))
            .texOffs(113, 52).addBox(-0.188927F, -41.678333F, -0.456111F, 0.377855F, 0.440556F, 0.377855F, new CubeDeformation(0F))
            .texOffs(128, 52).addBox(-0.145320F, -42.118889F, 0.060193F, 0.290640F, 0.440556F, 0.290640F, new CubeDeformation(0F))
            .texOffs(128, 52).addBox(0.060193F, -42.118889F, -0.145320F, 0.290640F, 0.440556F, 0.290640F, new CubeDeformation(0F))
            .texOffs(128, 52).addBox(-0.350833F, -42.118889F, -0.145320F, 0.290640F, 0.440556F, 0.290640F, new CubeDeformation(0F))
            .texOffs(128, 52).addBox(-0.145320F, -42.118889F, -0.350833F, 0.290640F, 0.440556F, 0.290640F, new CubeDeformation(0F))
            .texOffs(143, 52).addBox(-0.101712F, -42.559444F, 0.042131F, 0.203425F, 0.440556F, 0.203425F, new CubeDeformation(0F))
            .texOffs(143, 52).addBox(0.042131F, -42.559444F, -0.101712F, 0.203425F, 0.440556F, 0.203425F, new CubeDeformation(0F))
            .texOffs(143, 52).addBox(-0.245556F, -42.559444F, -0.101712F, 0.203425F, 0.440556F, 0.203425F, new CubeDeformation(0F))
            .texOffs(143, 52).addBox(-0.101712F, -42.559444F, -0.245556F, 0.203425F, 0.440556F, 0.203425F, new CubeDeformation(0F))
            .texOffs(155, 52).addBox(-0.058105F, -43.000000F, 0.024068F, 0.116210F, 0.440556F, 0.116210F, new CubeDeformation(0F))
            .texOffs(155, 52).addBox(0.024068F, -43.000000F, -0.058105F, 0.116210F, 0.440556F, 0.116210F, new CubeDeformation(0F))
            .texOffs(155, 52).addBox(-0.140278F, -43.000000F, -0.058105F, 0.116210F, 0.440556F, 0.116210F, new CubeDeformation(0F))
            .texOffs(155, 52).addBox(-0.058105F, -43.000000F, -0.140278F, 0.116210F, 0.440556F, 0.116210F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        fairings.addOrReplaceChild("fairings_r45", CubeListBuilder.create()
            .texOffs(159, 52).addBox(3.270000F, -29.000000F, -0.120000F, 0.210000F, 25.000000F, 0.240000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        fairings.addOrReplaceChild("fairings_r135", CubeListBuilder.create()
            .texOffs(159, 52).addBox(3.270000F, -29.000000F, -0.120000F, 0.210000F, 25.000000F, 0.240000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        fairings.addOrReplaceChild("fairings_r225", CubeListBuilder.create()
            .texOffs(159, 52).addBox(3.270000F, -29.000000F, -0.120000F, 0.210000F, 25.000000F, 0.240000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        fairings.addOrReplaceChild("fairings_r315", CubeListBuilder.create()
            .texOffs(159, 52).addBox(3.270000F, -29.000000F, -0.120000F, 0.210000F, 25.000000F, 0.240000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        fairings.addOrReplaceChild("fairings_r0", CubeListBuilder.create()
            .texOffs(163, 52).addBox(-0.270000F, 23.000000F, 3.260000F, 0.540000F, 16.000000F, 0.320000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        details.addOrReplaceChild("details_r0", CubeListBuilder.create()
            .texOffs(168, 52).addBox(-3.357000F, 38.930000F, -1.390515F, 6.714000F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(190, 52).addBox(-1.390515F, 38.930000F, -3.357000F, 2.781030F, 0.070000F, 6.714000F, new CubeDeformation(0F))
            .texOffs(168, 52).addBox(-3.357000F, 25.930000F, -1.390515F, 6.714000F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(190, 52).addBox(-1.390515F, 25.930000F, -3.357000F, 2.781030F, 0.070000F, 6.714000F, new CubeDeformation(0F))
            .texOffs(168, 52).addBox(-3.357000F, 5.930000F, -1.390515F, 6.714000F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(190, 52).addBox(-1.390515F, 5.930000F, -3.357000F, 2.781030F, 0.070000F, 6.714000F, new CubeDeformation(0F))
            .texOffs(168, 52).addBox(-3.357000F, -19.070000F, -1.390515F, 6.714000F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(190, 52).addBox(-1.390515F, -19.070000F, -3.357000F, 2.781030F, 0.070000F, 6.714000F, new CubeDeformation(0F))
            .texOffs(227, 52).addBox(3.330000F, -33.150000F, -0.220000F, 0.090000F, 0.550000F, 0.440000F, new CubeDeformation(0F))
            .texOffs(232, 52).addBox(3.421000F, -33.010000F, -0.080000F, 0.009000F, 0.270000F, 0.160000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        details.addOrReplaceChild("details_r45", CubeListBuilder.create()
            .texOffs(212, 52).addBox(-1.390515F, 38.930000F, 0.575970F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(0.575970F, 38.930000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-3.357000F, 38.930000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-1.390515F, 38.930000F, -3.357000F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-1.390515F, 25.930000F, 0.575970F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(0.575970F, 25.930000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-3.357000F, 25.930000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-1.390515F, 25.930000F, -3.357000F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-1.390515F, 5.930000F, 0.575970F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(0.575970F, 5.930000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-3.357000F, 5.930000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-1.390515F, 5.930000F, -3.357000F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-1.390515F, -19.070000F, 0.575970F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(0.575970F, -19.070000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-3.357000F, -19.070000F, -1.390515F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            .texOffs(212, 52).addBox(-1.390515F, -19.070000F, -3.357000F, 2.781030F, 0.070000F, 2.781030F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        details.addOrReplaceChild("details_r90", CubeListBuilder.create()
            .texOffs(227, 52).addBox(3.330000F, -33.150000F, -0.220000F, 0.090000F, 0.550000F, 0.440000F, new CubeDeformation(0F))
            .texOffs(232, 52).addBox(3.421000F, -33.010000F, -0.080000F, 0.009000F, 0.270000F, 0.160000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        details.addOrReplaceChild("details_r180", CubeListBuilder.create()
            .texOffs(227, 52).addBox(3.330000F, -33.150000F, -0.220000F, 0.090000F, 0.550000F, 0.440000F, new CubeDeformation(0F))
            .texOffs(232, 52).addBox(3.421000F, -33.010000F, -0.080000F, 0.009000F, 0.270000F, 0.160000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        details.addOrReplaceChild("details_r270", CubeListBuilder.create()
            .texOffs(227, 52).addBox(3.330000F, -33.150000F, -0.220000F, 0.090000F, 0.550000F, 0.440000F, new CubeDeformation(0F))
            .texOffs(232, 52).addBox(3.421000F, -33.010000F, -0.080000F, 0.009000F, 0.270000F, 0.160000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        tail.addOrReplaceChild("tail_r0", CubeListBuilder.create()
            .texOffs(236, 52).addBox(-3.270000F, 40.000000F, -1.354478F, 6.540000F, 0.900000F, 2.708957F, new CubeDeformation(0F))
            .texOffs(258, 52).addBox(-1.354478F, 40.000000F, -3.270000F, 2.708957F, 0.900000F, 6.540000F, new CubeDeformation(0F))
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            .texOffs(311, 52).addBox(-2.640000F, 40.900000F, -1.093524F, 5.280000F, 0.010000F, 2.187048F, new CubeDeformation(0F))
            .texOffs(329, 52).addBox(-1.093524F, 40.900000F, -2.640000F, 2.187048F, 0.010000F, 5.280000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        tail.addOrReplaceChild("tail_r45", CubeListBuilder.create()
            .texOffs(280, 52).addBox(-1.354478F, 40.000000F, 0.561043F, 2.708957F, 0.900000F, 2.708957F, new CubeDeformation(0F))
            .texOffs(280, 52).addBox(0.561043F, 40.000000F, -1.354478F, 2.708957F, 0.900000F, 2.708957F, new CubeDeformation(0F))
            .texOffs(280, 52).addBox(-3.270000F, 40.000000F, -1.354478F, 2.708957F, 0.900000F, 2.708957F, new CubeDeformation(0F))
            .texOffs(280, 52).addBox(-1.354478F, 40.000000F, -3.270000F, 2.708957F, 0.900000F, 2.708957F, new CubeDeformation(0F))
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            .texOffs(347, 52).addBox(-1.093524F, 40.900000F, 0.452952F, 2.187048F, 0.010000F, 2.187048F, new CubeDeformation(0F))
            .texOffs(347, 52).addBox(0.452952F, 40.900000F, -1.093524F, 2.187048F, 0.010000F, 2.187048F, new CubeDeformation(0F))
            .texOffs(347, 52).addBox(-2.640000F, 40.900000F, -1.093524F, 2.187048F, 0.010000F, 2.187048F, new CubeDeformation(0F))
            .texOffs(347, 52).addBox(-1.093524F, 40.900000F, -2.640000F, 2.187048F, 0.010000F, 2.187048F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        tail.addOrReplaceChild("tail_r90", CubeListBuilder.create()
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        tail.addOrReplaceChild("tail_r135", CubeListBuilder.create()
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        tail.addOrReplaceChild("tail_r180", CubeListBuilder.create()
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        tail.addOrReplaceChild("tail_r225", CubeListBuilder.create()
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        tail.addOrReplaceChild("tail_r270", CubeListBuilder.create()
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        tail.addOrReplaceChild("tail_r315", CubeListBuilder.create()
            .texOffs(294, 52).addBox(2.760000F, 40.900000F, -1.250925F, 0.260000F, 2.100000F, 2.501850F, new CubeDeformation(0F))
            .texOffs(303, 52).addBox(2.630000F, 40.890000F, -1.139087F, 0.120000F, 1.910000F, 2.278175F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        stowed_main_1.addOrReplaceChild("stowed_main_1_r0", CubeListBuilder.create()
            .texOffs(359, 52).addBox(3.320000F, -1.500000F, -0.650000F, 0.190000F, 23.500000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(365, 52).addBox(3.490000F, -1.000000F, -0.900000F, 0.190000F, 22.400000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(372, 52).addBox(3.681000F, -0.900000F, -0.900000F, 0.019000F, 22.200000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        stowed_tail_1.addOrReplaceChild("stowed_tail_1_r0", CubeListBuilder.create()
            .texOffs(376, 52).addBox(3.320000F, 29.000000F, -0.650000F, 0.190000F, 11.000000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(382, 52).addBox(3.490000F, 29.500000F, -0.900000F, 0.190000F, 9.900000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(389, 52).addBox(3.681000F, 29.600000F, -0.900000F, 0.019000F, 9.700000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        stowed_main_2.addOrReplaceChild("stowed_main_2_r90", CubeListBuilder.create()
            .texOffs(359, 52).addBox(3.320000F, -1.500000F, -0.650000F, 0.190000F, 23.500000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(365, 52).addBox(3.490000F, -1.000000F, -0.900000F, 0.190000F, 22.400000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(372, 52).addBox(3.681000F, -0.900000F, -0.900000F, 0.019000F, 22.200000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        stowed_tail_2.addOrReplaceChild("stowed_tail_2_r90", CubeListBuilder.create()
            .texOffs(376, 52).addBox(3.320000F, 29.000000F, -0.650000F, 0.190000F, 11.000000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(382, 52).addBox(3.490000F, 29.500000F, -0.900000F, 0.190000F, 9.900000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(389, 52).addBox(3.681000F, 29.600000F, -0.900000F, 0.019000F, 9.700000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        stowed_main_3.addOrReplaceChild("stowed_main_3_r180", CubeListBuilder.create()
            .texOffs(359, 52).addBox(3.320000F, -1.500000F, -0.650000F, 0.190000F, 23.500000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(365, 52).addBox(3.490000F, -1.000000F, -0.900000F, 0.190000F, 22.400000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(372, 52).addBox(3.681000F, -0.900000F, -0.900000F, 0.019000F, 22.200000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        stowed_tail_3.addOrReplaceChild("stowed_tail_3_r180", CubeListBuilder.create()
            .texOffs(376, 52).addBox(3.320000F, 29.000000F, -0.650000F, 0.190000F, 11.000000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(382, 52).addBox(3.490000F, 29.500000F, -0.900000F, 0.190000F, 9.900000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(389, 52).addBox(3.681000F, 29.600000F, -0.900000F, 0.019000F, 9.700000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        stowed_main_4.addOrReplaceChild("stowed_main_4_r270", CubeListBuilder.create()
            .texOffs(359, 52).addBox(3.320000F, -1.500000F, -0.650000F, 0.190000F, 23.500000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(365, 52).addBox(3.490000F, -1.000000F, -0.900000F, 0.190000F, 22.400000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(372, 52).addBox(3.681000F, -0.900000F, -0.900000F, 0.019000F, 22.200000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        stowed_tail_4.addOrReplaceChild("stowed_tail_4_r270", CubeListBuilder.create()
            .texOffs(376, 52).addBox(3.320000F, 29.000000F, -0.650000F, 0.190000F, 11.000000F, 1.300000F, new CubeDeformation(0F))
            .texOffs(382, 52).addBox(3.490000F, 29.500000F, -0.900000F, 0.190000F, 9.900000F, 1.800000F, new CubeDeformation(0F))
            .texOffs(389, 52).addBox(3.681000F, 29.600000F, -0.900000F, 0.019000F, 9.700000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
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
