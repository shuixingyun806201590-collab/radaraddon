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
public class ModelP800TwinLauncher<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/oniks_twin"), "main");
    private final ModelPart root;
    public ModelP800TwinLauncher(ModelPart bakedRoot) { root = bakedRoot.getChild("twin_launcher"); }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("twin_launcher", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_tube_shell = root.addOrReplaceChild("left_tube_shell", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_tube_seams = root.addOrReplaceChild("left_tube_seams", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_bottom_ring = root.addOrReplaceChild("left_bottom_ring", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_top_ring = root.addOrReplaceChild("left_top_ring", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_tube_details = root.addOrReplaceChild("left_tube_details", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_back_cap = root.addOrReplaceChild("left_back_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_front_cap = root.addOrReplaceChild("left_front_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition left_tube_labels = root.addOrReplaceChild("left_tube_labels", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_tube_shell = root.addOrReplaceChild("right_tube_shell", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_tube_seams = root.addOrReplaceChild("right_tube_seams", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_bottom_ring = root.addOrReplaceChild("right_bottom_ring", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_top_ring = root.addOrReplaceChild("right_top_ring", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_tube_details = root.addOrReplaceChild("right_tube_details", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_back_cap = root.addOrReplaceChild("right_back_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_front_cap = root.addOrReplaceChild("right_front_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition right_tube_labels = root.addOrReplaceChild("right_tube_labels", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_rails = root.addOrReplaceChild("cradle_rails", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_crossbars = root.addOrReplaceChild("cradle_crossbars", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_spine = root.addOrReplaceChild("cradle_spine", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_0_clamps = root.addOrReplaceChild("cradle_0_clamps", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_pads = root.addOrReplaceChild("cradle_pads", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_feet = root.addOrReplaceChild("cradle_feet", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_1_clamps = root.addOrReplaceChild("cradle_1_clamps", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition cradle_pivot = root.addOrReplaceChild("cradle_pivot", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition mount_base = root.addOrReplaceChild("mount_base", CubeListBuilder.create(), PartPose.ZERO);
        left_tube_shell.addOrReplaceChild("left_tube_shell_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-1.950000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(-1.950000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(-1.950000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(-1.950000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_tube_shell.addOrReplaceChild("left_tube_shell_r45", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-0.163351F, 23.000000F, -6.144175F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(-0.163351F, -15.000000F, -6.144175F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(-0.163351F, -39.000000F, -6.144175F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(-0.163351F, -44.300000F, -6.144175F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        left_tube_shell.addOrReplaceChild("left_tube_shell_r90", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -7.930824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -7.930824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -7.930824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -7.930824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        left_tube_shell.addOrReplaceChild("left_tube_shell_r135", CubeListBuilder.create()
            .texOffs(2, 2).addBox(8.463351F, 23.000000F, -6.144175F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(8.463351F, -15.000000F, -6.144175F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(8.463351F, -39.000000F, -6.144175F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(8.463351F, -44.300000F, -6.144175F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        left_tube_shell.addOrReplaceChild("left_tube_shell_r180", CubeListBuilder.create()
            .texOffs(2, 2).addBox(10.250000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(10.250000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(10.250000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(10.250000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        left_tube_shell.addOrReplaceChild("left_tube_shell_r225", CubeListBuilder.create()
            .texOffs(2, 2).addBox(8.463351F, 23.000000F, 2.482527F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(8.463351F, -15.000000F, 2.482527F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(8.463351F, -39.000000F, 2.482527F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(8.463351F, -44.300000F, 2.482527F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        left_tube_shell.addOrReplaceChild("left_tube_shell_r270", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, 4.269176F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, 4.269176F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, 4.269176F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, 4.269176F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        left_tube_shell.addOrReplaceChild("left_tube_shell_r315", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-0.163351F, 23.000000F, 2.482527F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(-0.163351F, -15.000000F, 2.482527F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(-0.163351F, -39.000000F, 2.482527F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(-0.163351F, -44.300000F, 2.482527F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r0", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-1.810000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r45", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-0.023351F, 42.570000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, 22.870000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -15.130000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -39.330000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -43.930000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r90", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r135", CubeListBuilder.create()
            .texOffs(46, 2).addBox(8.603351F, 42.570000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, 22.870000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -15.130000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -39.330000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -43.930000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r180", CubeListBuilder.create()
            .texOffs(46, 2).addBox(10.390000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r225", CubeListBuilder.create()
            .texOffs(46, 2).addBox(8.603351F, 42.570000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, 22.870000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -15.130000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -39.330000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -43.930000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r270", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        left_tube_seams.addOrReplaceChild("left_tube_seams_r315", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-0.023351F, 42.570000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, 22.870000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -15.130000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -39.330000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -43.930000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r0", CubeListBuilder.create()
            .texOffs(57, 2).addBox(-1.830000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r45", CubeListBuilder.create()
            .texOffs(57, 2).addBox(-0.043351F, 44.000000F, -6.210449F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r90", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -7.997098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r135", CubeListBuilder.create()
            .texOffs(57, 2).addBox(8.583351F, 44.000000F, -6.210449F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r180", CubeListBuilder.create()
            .texOffs(57, 2).addBox(10.370000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r225", CubeListBuilder.create()
            .texOffs(57, 2).addBox(8.583351F, 44.000000F, 2.416253F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r270", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, 4.202902F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        left_bottom_ring.addOrReplaceChild("left_bottom_ring_r315", CubeListBuilder.create()
            .texOffs(57, 2).addBox(-0.043351F, 44.000000F, 2.416253F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r0", CubeListBuilder.create()
            .texOffs(69, 2).addBox(-1.830000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r45", CubeListBuilder.create()
            .texOffs(69, 2).addBox(-0.043351F, -44.400000F, -6.210449F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r90", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -7.997098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r135", CubeListBuilder.create()
            .texOffs(69, 2).addBox(8.583351F, -44.400000F, -6.210449F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r180", CubeListBuilder.create()
            .texOffs(69, 2).addBox(10.370000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r225", CubeListBuilder.create()
            .texOffs(69, 2).addBox(8.583351F, -44.400000F, 2.416253F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r270", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, 4.202902F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        left_top_ring.addOrReplaceChild("left_top_ring_r315", CubeListBuilder.create()
            .texOffs(69, 2).addBox(-0.043351F, -44.400000F, 2.416253F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r0", CubeListBuilder.create()
            .texOffs(81, 2).addBox(-1.680000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r45", CubeListBuilder.create()
            .texOffs(81, 2).addBox(0.106649F, -40.720000F, -4.413351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r90", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -6.200000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r135", CubeListBuilder.create()
            .texOffs(81, 2).addBox(8.733351F, -40.720000F, -4.413351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r180", CubeListBuilder.create()
            .texOffs(81, 2).addBox(10.520000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r225", CubeListBuilder.create()
            .texOffs(81, 2).addBox(8.733351F, -40.720000F, 4.213351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r270", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, 6.000000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        left_tube_details.addOrReplaceChild("left_tube_details_r315", CubeListBuilder.create()
            .texOffs(81, 2).addBox(0.106649F, -40.720000F, 4.213351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        left_back_cap.addOrReplaceChild("left_back_cap_r0", CubeListBuilder.create()
            .texOffs(85, 2).addBox(-10.390000F, 44.300000F, -1.776976F, 8.580000F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(113, 2).addBox(-7.876976F, 44.300000F, -4.290000F, 3.553952F, 0.800000F, 8.580000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_back_cap.addOrReplaceChild("left_back_cap_r45", CubeListBuilder.create()
            .texOffs(141, 2).addBox(-6.090328F, 44.300000F, -3.577304F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(-3.577304F, 44.300000F, -6.090328F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(-8.603351F, 44.300000F, -6.090328F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(-6.090328F, 44.300000F, -8.603351F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        left_front_cap.addOrReplaceChild("left_front_cap_r0", CubeListBuilder.create()
            .texOffs(159, 2).addBox(-10.510000F, -44.650000F, -1.826682F, 8.820000F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(187, 2).addBox(-7.926682F, -44.650000F, -4.410000F, 3.653364F, 0.350000F, 8.820000F, new CubeDeformation(0F))
            .texOffs(233, 2).addBox(-10.420000F, -45.150000F, -1.789403F, 8.640000F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(261, 2).addBox(-7.889403F, -45.150000F, -4.320000F, 3.578805F, 0.500000F, 8.640000F, new CubeDeformation(0F))
            .texOffs(307, 2).addBox(-10.130000F, -45.550000F, -1.669281F, 8.060000F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(333, 2).addBox(-7.769281F, -45.550000F, -4.030000F, 3.338561F, 0.400000F, 8.060000F, new CubeDeformation(0F))
            .texOffs(376, 2).addBox(-9.530000F, -45.890000F, -1.420753F, 6.860000F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(399, 2).addBox(-7.520753F, -45.890000F, -3.430000F, 2.841505F, 0.340000F, 6.860000F, new CubeDeformation(0F))
            .texOffs(437, 2).addBox(-8.720000F, -46.120000F, -1.085240F, 5.240000F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(455, 2).addBox(-7.185240F, -46.120000F, -2.620000F, 2.170479F, 0.230000F, 5.240000F, new CubeDeformation(0F))
            .texOffs(485, 2).addBox(-7.500000F, -46.260000F, -0.579899F, 2.800000F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(496, 2).addBox(-6.679899F, -46.260000F, -1.400000F, 1.159798F, 0.140000F, 2.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        left_front_cap.addOrReplaceChild("left_front_cap_r45", CubeListBuilder.create()
            .texOffs(215, 2).addBox(-6.140033F, -44.650000F, -3.556715F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(-3.556715F, -44.650000F, -6.140033F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(-8.723351F, -44.650000F, -6.140033F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(-6.140033F, -44.650000F, -8.723351F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-6.102754F, -45.150000F, -3.572157F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-3.572157F, -45.150000F, -6.102754F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-8.633351F, -45.150000F, -6.102754F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-6.102754F, -45.150000F, -8.633351F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(-5.982632F, -45.550000F, -3.621913F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(-3.621913F, -45.550000F, -5.982632F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(-8.343351F, -45.550000F, -5.982632F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(-5.982632F, -45.550000F, -8.343351F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(-5.734104F, -45.890000F, -3.724856F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(-3.724856F, -45.890000F, -5.734104F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(-7.743351F, -45.890000F, -5.734104F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(-5.734104F, -45.890000F, -7.743351F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(-5.398591F, -46.120000F, -3.863830F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(-3.863830F, -46.120000F, -5.398591F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(-6.933351F, -46.120000F, -5.398591F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(-5.398591F, -46.120000F, -6.933351F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(-4.893250F, -46.260000F, -4.073149F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(-4.073149F, -46.260000F, -4.893250F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(-5.713351F, -46.260000F, -4.893250F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(-4.893250F, -46.260000F, -5.713351F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        left_tube_labels.addOrReplaceChild("left_tube_labels_r0", CubeListBuilder.create()
            .texOffs(10, 47).addBox(-6.680000F, -36.000000F, 4.422000F, 1.160000F, 1.500000F, 0.018000F, new CubeDeformation(0F))
            .texOffs(16, 47).addBox(-6.500000F, -35.180000F, 4.441000F, 0.800000F, 0.130000F, 0.009000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(10.250000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(10.250000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(10.250000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(10.250000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r45", CubeListBuilder.create()
            .texOffs(2, 2).addBox(8.463351F, 23.000000F, 2.482527F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(8.463351F, -15.000000F, 2.482527F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(8.463351F, -39.000000F, 2.482527F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(8.463351F, -44.300000F, 2.482527F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r90", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, 4.269176F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, 4.269176F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, 4.269176F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, 4.269176F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r135", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-0.163351F, 23.000000F, 2.482527F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(-0.163351F, -15.000000F, 2.482527F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(-0.163351F, -39.000000F, 2.482527F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(-0.163351F, -44.300000F, 2.482527F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r180", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-1.950000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(-1.950000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(-1.950000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(-1.950000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r225", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-0.163351F, 23.000000F, -6.144175F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(-0.163351F, -15.000000F, -6.144175F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(-0.163351F, -39.000000F, -6.144175F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(-0.163351F, -44.300000F, -6.144175F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r270", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -7.930824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -7.930824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -7.930824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -7.930824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        right_tube_shell.addOrReplaceChild("right_tube_shell_r315", CubeListBuilder.create()
            .texOffs(2, 2).addBox(8.463351F, 23.000000F, -6.144175F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(8.463351F, -15.000000F, -6.144175F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(8.463351F, -39.000000F, -6.144175F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(8.463351F, -44.300000F, -6.144175F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r0", CubeListBuilder.create()
            .texOffs(46, 2).addBox(10.390000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(10.390000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r45", CubeListBuilder.create()
            .texOffs(46, 2).addBox(8.603351F, 42.570000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, 22.870000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -15.130000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -39.330000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -43.930000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r90", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, 4.256750F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r135", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-0.023351F, 42.570000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, 22.870000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -15.130000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -39.330000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -43.930000F, 2.470101F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r180", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-1.810000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-1.810000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r225", CubeListBuilder.create()
            .texOffs(46, 2).addBox(-0.023351F, 42.570000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, 22.870000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -15.130000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -39.330000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(-0.023351F, -43.930000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r270", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -7.943250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        right_tube_seams.addOrReplaceChild("right_tube_seams_r315", CubeListBuilder.create()
            .texOffs(46, 2).addBox(8.603351F, 42.570000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, 22.870000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -15.130000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -39.330000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(8.603351F, -43.930000F, -6.156602F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r0", CubeListBuilder.create()
            .texOffs(57, 2).addBox(10.370000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r45", CubeListBuilder.create()
            .texOffs(57, 2).addBox(8.583351F, 44.000000F, 2.416253F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r90", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, 4.202902F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r135", CubeListBuilder.create()
            .texOffs(57, 2).addBox(-0.043351F, 44.000000F, 2.416253F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r180", CubeListBuilder.create()
            .texOffs(57, 2).addBox(-1.830000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r225", CubeListBuilder.create()
            .texOffs(57, 2).addBox(-0.043351F, 44.000000F, -6.210449F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r270", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -7.997098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        right_bottom_ring.addOrReplaceChild("right_bottom_ring_r315", CubeListBuilder.create()
            .texOffs(57, 2).addBox(8.583351F, 44.000000F, -6.210449F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r0", CubeListBuilder.create()
            .texOffs(69, 2).addBox(10.370000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r45", CubeListBuilder.create()
            .texOffs(69, 2).addBox(8.583351F, -44.400000F, 2.416253F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r90", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, 4.202902F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r135", CubeListBuilder.create()
            .texOffs(69, 2).addBox(-0.043351F, -44.400000F, 2.416253F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r180", CubeListBuilder.create()
            .texOffs(69, 2).addBox(-1.830000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r225", CubeListBuilder.create()
            .texOffs(69, 2).addBox(-0.043351F, -44.400000F, -6.210449F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r270", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -7.997098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        right_top_ring.addOrReplaceChild("right_top_ring_r315", CubeListBuilder.create()
            .texOffs(69, 2).addBox(8.583351F, -44.400000F, -6.210449F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r0", CubeListBuilder.create()
            .texOffs(81, 2).addBox(10.520000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r45", CubeListBuilder.create()
            .texOffs(81, 2).addBox(8.733351F, -40.720000F, 4.213351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r90", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, 6.000000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r135", CubeListBuilder.create()
            .texOffs(81, 2).addBox(0.106649F, -40.720000F, 4.213351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r180", CubeListBuilder.create()
            .texOffs(81, 2).addBox(-1.680000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r225", CubeListBuilder.create()
            .texOffs(81, 2).addBox(0.106649F, -40.720000F, -4.413351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r270", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -6.200000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        right_tube_details.addOrReplaceChild("right_tube_details_r315", CubeListBuilder.create()
            .texOffs(81, 2).addBox(8.733351F, -40.720000F, -4.413351F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        right_back_cap.addOrReplaceChild("right_back_cap_r0", CubeListBuilder.create()
            .texOffs(85, 2).addBox(1.810000F, 44.300000F, -1.776976F, 8.580000F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(113, 2).addBox(4.323024F, 44.300000F, -4.290000F, 3.553952F, 0.800000F, 8.580000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_back_cap.addOrReplaceChild("right_back_cap_r45", CubeListBuilder.create()
            .texOffs(141, 2).addBox(2.536375F, 44.300000F, 5.049399F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(5.049399F, 44.300000F, 2.536375F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(0.023351F, 44.300000F, 2.536375F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(2.536375F, 44.300000F, 0.023351F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        right_front_cap.addOrReplaceChild("right_front_cap_r0", CubeListBuilder.create()
            .texOffs(159, 2).addBox(1.690000F, -44.650000F, -1.826682F, 8.820000F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(187, 2).addBox(4.273318F, -44.650000F, -4.410000F, 3.653364F, 0.350000F, 8.820000F, new CubeDeformation(0F))
            .texOffs(233, 2).addBox(1.780000F, -45.150000F, -1.789403F, 8.640000F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(261, 2).addBox(4.310597F, -45.150000F, -4.320000F, 3.578805F, 0.500000F, 8.640000F, new CubeDeformation(0F))
            .texOffs(307, 2).addBox(2.070000F, -45.550000F, -1.669281F, 8.060000F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(333, 2).addBox(4.430719F, -45.550000F, -4.030000F, 3.338561F, 0.400000F, 8.060000F, new CubeDeformation(0F))
            .texOffs(376, 2).addBox(2.670000F, -45.890000F, -1.420753F, 6.860000F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(399, 2).addBox(4.679247F, -45.890000F, -3.430000F, 2.841505F, 0.340000F, 6.860000F, new CubeDeformation(0F))
            .texOffs(437, 2).addBox(3.480000F, -46.120000F, -1.085240F, 5.240000F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(455, 2).addBox(5.014760F, -46.120000F, -2.620000F, 2.170479F, 0.230000F, 5.240000F, new CubeDeformation(0F))
            .texOffs(485, 2).addBox(4.700000F, -46.260000F, -0.579899F, 2.800000F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(496, 2).addBox(5.520101F, -46.260000F, -1.400000F, 1.159798F, 0.140000F, 2.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        right_front_cap.addOrReplaceChild("right_front_cap_r45", CubeListBuilder.create()
            .texOffs(215, 2).addBox(2.486670F, -44.650000F, 5.069988F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(5.069988F, -44.650000F, 2.486670F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(-0.096649F, -44.650000F, 2.486670F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(2.486670F, -44.650000F, -0.096649F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(2.523949F, -45.150000F, 5.054546F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(5.054546F, -45.150000F, 2.523949F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-0.006649F, -45.150000F, 2.523949F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(2.523949F, -45.150000F, -0.006649F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(2.644071F, -45.550000F, 5.004790F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(5.004790F, -45.550000F, 2.644071F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(0.283351F, -45.550000F, 2.644071F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(2.644071F, -45.550000F, 0.283351F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(2.892599F, -45.890000F, 4.901846F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(4.901846F, -45.890000F, 2.892599F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(0.883351F, -45.890000F, 2.892599F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(2.892599F, -45.890000F, 0.883351F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(3.228112F, -46.120000F, 4.762872F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(4.762872F, -46.120000F, 3.228112F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(1.693351F, -46.120000F, 3.228112F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(3.228112F, -46.120000F, 1.693351F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(3.733452F, -46.260000F, 4.553553F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(4.553553F, -46.260000F, 3.733452F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(2.913351F, -46.260000F, 3.733452F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(3.733452F, -46.260000F, 2.913351F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        right_tube_labels.addOrReplaceChild("right_tube_labels_r0", CubeListBuilder.create()
            .texOffs(10, 47).addBox(5.520000F, -36.000000F, 4.422000F, 1.160000F, 1.500000F, 0.018000F, new CubeDeformation(0F))
            .texOffs(16, 47).addBox(5.700000F, -35.180000F, 4.441000F, 0.800000F, 0.130000F, 0.009000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_rails.addOrReplaceChild("cradle_rails_r0", CubeListBuilder.create()
            .texOffs(21, 47).addBox(-11.500000F, -3.000000F, -6.500000F, 0.800000F, 46.000000F, 0.850000F, new CubeDeformation(0F))
            .texOffs(21, 47).addBox(10.700000F, -3.000000F, -6.500000F, 0.800000F, 46.000000F, 0.850000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_crossbars.addOrReplaceChild("cradle_crossbars_r0", CubeListBuilder.create()
            .texOffs(28, 47).addBox(-11.500000F, 40.100000F, -6.400000F, 23.000000F, 0.900000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(28, 47).addBox(-11.500000F, 22.100000F, -6.400000F, 23.000000F, 0.900000F, 0.800000F, new CubeDeformation(0F))
            .texOffs(28, 47).addBox(-11.500000F, -1.900000F, -6.400000F, 23.000000F, 0.900000F, 0.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_spine.addOrReplaceChild("cradle_spine_r0", CubeListBuilder.create()
            .texOffs(79, 47).addBox(-0.700000F, -5.000000F, -6.300000F, 1.400000F, 48.000000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(87, 47).addBox(-1.100000F, -2.000000F, -5.500000F, 2.200000F, 10.000000F, 0.400000F, new CubeDeformation(0F))
            .texOffs(96, 47).addBox(-0.770000F, -1.700000F, -5.080000F, 1.540000F, 9.400000F, 0.060000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r0", CubeListBuilder.create()
            .texOffs(103, 47).addBox(-1.680000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(-1.680000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r45", CubeListBuilder.create()
            .texOffs(103, 47).addBox(0.106649F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(0.106649F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r90", CubeListBuilder.create()
            .texOffs(103, 47).addBox(4.420000F, 26.350000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(4.420000F, -0.650000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r135", CubeListBuilder.create()
            .texOffs(103, 47).addBox(8.733351F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(8.733351F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r180", CubeListBuilder.create()
            .texOffs(103, 47).addBox(10.520000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(10.520000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r225", CubeListBuilder.create()
            .texOffs(103, 47).addBox(8.733351F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(8.733351F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r270", CubeListBuilder.create()
            .texOffs(103, 47).addBox(4.420000F, 26.350000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(4.420000F, -0.650000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        cradle_0_clamps.addOrReplaceChild("cradle_0_clamps_r315", CubeListBuilder.create()
            .texOffs(103, 47).addBox(0.106649F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(0.106649F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        cradle_pads.addOrReplaceChild("cradle_pads_r0", CubeListBuilder.create()
            .texOffs(115, 47).addBox(-7.500000F, 26.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            .texOffs(115, 47).addBox(-7.500000F, -1.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            .texOffs(115, 47).addBox(4.700000F, 26.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            .texOffs(115, 47).addBox(4.700000F, -1.000000F, -5.650000F, 2.800000F, 1.250000F, 1.100000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_feet.addOrReplaceChild("cradle_feet_r0", CubeListBuilder.create()
            .texOffs(126, 47).addBox(-10.800000F, 45.100000F, -4.800000F, 9.400000F, 0.700000F, 9.600000F, new CubeDeformation(0F))
            .texOffs(126, 47).addBox(1.400000F, 45.100000F, -4.800000F, 9.400000F, 0.700000F, 9.600000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r0", CubeListBuilder.create()
            .texOffs(103, 47).addBox(10.520000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(10.520000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r45", CubeListBuilder.create()
            .texOffs(103, 47).addBox(8.733351F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(8.733351F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r90", CubeListBuilder.create()
            .texOffs(103, 47).addBox(4.420000F, 26.350000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(4.420000F, -0.650000F, 4.103491F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r135", CubeListBuilder.create()
            .texOffs(103, 47).addBox(0.106649F, 26.350000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(0.106649F, -0.650000F, 2.316842F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r180", CubeListBuilder.create()
            .texOffs(103, 47).addBox(-1.680000F, 26.350000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(-1.680000F, -0.650000F, -1.996509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r225", CubeListBuilder.create()
            .texOffs(103, 47).addBox(0.106649F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(0.106649F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r270", CubeListBuilder.create()
            .texOffs(103, 47).addBox(4.420000F, 26.350000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(4.420000F, -0.650000F, -8.096509F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        cradle_1_clamps.addOrReplaceChild("cradle_1_clamps_r315", CubeListBuilder.create()
            .texOffs(103, 47).addBox(8.733351F, 26.350000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            .texOffs(103, 47).addBox(8.733351F, -0.650000F, -6.309861F, 0.400000F, 0.650000F, 3.993019F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        cradle_pivot.addOrReplaceChild("cradle_pivot_r0", CubeListBuilder.create()
            .texOffs(167, 47).addBox(-12.200000F, 43.200000F, -6.800000F, 24.400000F, 4.300000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(221, 47).addBox(-12.200000F, 41.700000F, -7.500000F, 1.300000F, 5.700000F, 2.800000F, new CubeDeformation(0F))
            .texOffs(221, 47).addBox(10.900000F, 41.700000F, -7.500000F, 1.300000F, 5.700000F, 2.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        mount_base.addOrReplaceChild("mount_base_r0", CubeListBuilder.create()
            .texOffs(233, 47).addBox(-13.100000F, 47.500000F, -9.000000F, 26.200000F, 1.500000F, 15.500000F, new CubeDeformation(0F))
            .texOffs(320, 47).addBox(-11.900000F, 47.250000F, -7.700000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(320, 47).addBox(-11.900000F, 47.250000F, 4.800000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(320, 47).addBox(10.900000F, 47.250000F, -7.700000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
            .texOffs(320, 47).addBox(10.900000F, 47.250000F, 4.800000F, 1.000000F, 0.250000F, 1.000000F, new CubeDeformation(0F))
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
