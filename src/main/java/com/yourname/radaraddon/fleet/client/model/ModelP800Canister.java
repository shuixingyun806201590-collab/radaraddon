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
public class ModelP800Canister<T extends Entity> extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/oniks_tube"), "main");
    private final ModelPart root;
    public ModelP800Canister(ModelPart bakedRoot) { root = bakedRoot.getChild("canister"); }
    public ModelPart fleetRoot() { return root; }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("canister", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tube_shell = root.addOrReplaceChild("tube_shell", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tube_seams = root.addOrReplaceChild("tube_seams", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition bottom_ring = root.addOrReplaceChild("bottom_ring", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition top_ring = root.addOrReplaceChild("top_ring", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tube_details = root.addOrReplaceChild("tube_details", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition back_cap = root.addOrReplaceChild("back_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition front_cap = root.addOrReplaceChild("front_cap", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition tube_labels = root.addOrReplaceChild("tube_labels", CubeListBuilder.create(), PartPose.ZERO);
        tube_shell.addOrReplaceChild("tube_shell_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        tube_shell.addOrReplaceChild("tube_shell_r45", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        tube_shell.addOrReplaceChild("tube_shell_r90", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        tube_shell.addOrReplaceChild("tube_shell_r135", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        tube_shell.addOrReplaceChild("tube_shell_r180", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        tube_shell.addOrReplaceChild("tube_shell_r225", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        tube_shell.addOrReplaceChild("tube_shell_r270", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        tube_shell.addOrReplaceChild("tube_shell_r315", CubeListBuilder.create()
            .texOffs(2, 2).addBox(4.150000F, 23.000000F, -1.830824F, 0.270000F, 21.300000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(13, 2).addBox(4.150000F, -15.000000F, -1.830824F, 0.270000F, 38.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(24, 2).addBox(4.150000F, -39.000000F, -1.830824F, 0.270000F, 24.000000F, 3.661648F, new CubeDeformation(0F))
            .texOffs(35, 2).addBox(4.150000F, -44.300000F, -1.830824F, 0.270000F, 5.300000F, 3.661648F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r0", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r45", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r90", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r135", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r180", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r225", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r270", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        tube_seams.addOrReplaceChild("tube_seams_r315", CubeListBuilder.create()
            .texOffs(46, 2).addBox(4.290000F, 42.570000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, 22.870000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -15.130000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -39.330000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            .texOffs(46, 2).addBox(4.290000F, -43.930000F, -1.843250F, 0.160000F, 0.130000F, 3.686501F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r0", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r45", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r90", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r135", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r180", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r225", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r270", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        bottom_ring.addOrReplaceChild("bottom_ring_r315", CubeListBuilder.create()
            .texOffs(57, 2).addBox(4.270000F, 44.000000F, -1.897098F, 0.310000F, 0.700000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        top_ring.addOrReplaceChild("top_ring_r0", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        top_ring.addOrReplaceChild("top_ring_r45", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        top_ring.addOrReplaceChild("top_ring_r90", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        top_ring.addOrReplaceChild("top_ring_r135", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        top_ring.addOrReplaceChild("top_ring_r180", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        top_ring.addOrReplaceChild("top_ring_r225", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        top_ring.addOrReplaceChild("top_ring_r270", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        top_ring.addOrReplaceChild("top_ring_r315", CubeListBuilder.create()
            .texOffs(69, 2).addBox(4.270000F, -44.400000F, -1.897098F, 0.310000F, 0.500000F, 3.794196F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        tube_details.addOrReplaceChild("tube_details_r0", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        tube_details.addOrReplaceChild("tube_details_r45", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        tube_details.addOrReplaceChild("tube_details_r90", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        tube_details.addOrReplaceChild("tube_details_r135", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 2.356194F, 0F));
        tube_details.addOrReplaceChild("tube_details_r180", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        tube_details.addOrReplaceChild("tube_details_r225", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.926991F, 0F));
        tube_details.addOrReplaceChild("tube_details_r270", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        tube_details.addOrReplaceChild("tube_details_r315", CubeListBuilder.create()
            .texOffs(81, 2).addBox(4.420000F, -40.720000F, -0.100000F, 0.070000F, 0.220000F, 0.200000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 5.497787F, 0F));
        back_cap.addOrReplaceChild("back_cap_r0", CubeListBuilder.create()
            .texOffs(85, 2).addBox(-4.290000F, 44.300000F, -1.776976F, 8.580000F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(113, 2).addBox(-1.776976F, 44.300000F, -4.290000F, 3.553952F, 0.800000F, 8.580000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        back_cap.addOrReplaceChild("back_cap_r45", CubeListBuilder.create()
            .texOffs(141, 2).addBox(-1.776976F, 44.300000F, 0.736048F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(0.736048F, 44.300000F, -1.776976F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(-4.290000F, 44.300000F, -1.776976F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            .texOffs(141, 2).addBox(-1.776976F, 44.300000F, -4.290000F, 3.553952F, 0.800000F, 3.553952F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        front_cap.addOrReplaceChild("front_cap_r0", CubeListBuilder.create()
            .texOffs(159, 2).addBox(-4.410000F, -44.650000F, -1.826682F, 8.820000F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(187, 2).addBox(-1.826682F, -44.650000F, -4.410000F, 3.653364F, 0.350000F, 8.820000F, new CubeDeformation(0F))
            .texOffs(233, 2).addBox(-4.320000F, -45.150000F, -1.789403F, 8.640000F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(261, 2).addBox(-1.789403F, -45.150000F, -4.320000F, 3.578805F, 0.500000F, 8.640000F, new CubeDeformation(0F))
            .texOffs(307, 2).addBox(-4.030000F, -45.550000F, -1.669281F, 8.060000F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(333, 2).addBox(-1.669281F, -45.550000F, -4.030000F, 3.338561F, 0.400000F, 8.060000F, new CubeDeformation(0F))
            .texOffs(376, 2).addBox(-3.430000F, -45.890000F, -1.420753F, 6.860000F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(399, 2).addBox(-1.420753F, -45.890000F, -3.430000F, 2.841505F, 0.340000F, 6.860000F, new CubeDeformation(0F))
            .texOffs(437, 2).addBox(-2.620000F, -46.120000F, -1.085240F, 5.240000F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(455, 2).addBox(-1.085240F, -46.120000F, -2.620000F, 2.170479F, 0.230000F, 5.240000F, new CubeDeformation(0F))
            .texOffs(485, 2).addBox(-1.400000F, -46.260000F, -0.579899F, 2.800000F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(496, 2).addBox(-0.579899F, -46.260000F, -1.400000F, 1.159798F, 0.140000F, 2.800000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        front_cap.addOrReplaceChild("front_cap_r45", CubeListBuilder.create()
            .texOffs(215, 2).addBox(-1.826682F, -44.650000F, 0.756636F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(0.756636F, -44.650000F, -1.826682F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(-4.410000F, -44.650000F, -1.826682F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(215, 2).addBox(-1.826682F, -44.650000F, -4.410000F, 3.653364F, 0.350000F, 3.653364F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-1.789403F, -45.150000F, 0.741195F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(0.741195F, -45.150000F, -1.789403F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-4.320000F, -45.150000F, -1.789403F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(289, 2).addBox(-1.789403F, -45.150000F, -4.320000F, 3.578805F, 0.500000F, 3.578805F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(-1.669281F, -45.550000F, 0.691439F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(0.691439F, -45.550000F, -1.669281F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(-4.030000F, -45.550000F, -1.669281F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(359, 2).addBox(-1.669281F, -45.550000F, -4.030000F, 3.338561F, 0.400000F, 3.338561F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(-1.420753F, -45.890000F, 0.588495F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(0.588495F, -45.890000F, -1.420753F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(-3.430000F, -45.890000F, -1.420753F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(422, 2).addBox(-1.420753F, -45.890000F, -3.430000F, 2.841505F, 0.340000F, 2.841505F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(-1.085240F, -46.120000F, 0.449521F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(0.449521F, -46.120000F, -1.085240F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(-2.620000F, -46.120000F, -1.085240F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(473, 2).addBox(-1.085240F, -46.120000F, -2.620000F, 2.170479F, 0.230000F, 2.170479F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(-0.579899F, -46.260000F, 0.240202F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(0.240202F, -46.260000F, -0.579899F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(-1.400000F, -46.260000F, -0.579899F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            .texOffs(2, 47).addBox(-0.579899F, -46.260000F, -1.400000F, 1.159798F, 0.140000F, 1.159798F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        tube_labels.addOrReplaceChild("tube_labels_r0", CubeListBuilder.create()
            .texOffs(10, 47).addBox(-0.580000F, -36.000000F, 4.422000F, 1.160000F, 1.500000F, 0.018000F, new CubeDeformation(0F))
            .texOffs(16, 47).addBox(-0.400000F, -35.180000F, 4.441000F, 0.800000F, 0.130000F, 0.009000F, new CubeDeformation(0F))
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
