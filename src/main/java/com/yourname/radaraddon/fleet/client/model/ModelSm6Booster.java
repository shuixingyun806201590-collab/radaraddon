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
public class ModelSm6Booster<T extends Entity> extends EntityModel<T> implements FleetGeometry {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
        new ResourceLocation("radaraddon", "fleet/sm6_booster"), "main");
    private final ModelPart root;
    @Override public ModelPart fleetRoot() { return root; }
    public ModelSm6Booster(ModelPart bakedRoot) { root = bakedRoot.getChild("sm6_booster"); }
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot().addOrReplaceChild("sm6_booster", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition booster = root.addOrReplaceChild("booster", CubeListBuilder.create(), PartPose.ZERO);
        booster.addOrReplaceChild("booster_r0", CubeListBuilder.create()
            .texOffs(2, 2).addBox(-4.171813F, -9.120000F, -1.728021F, 8.343625F, 0.420000F, 3.456043F, new CubeDeformation(0F))
            .texOffs(29, 2).addBox(-1.728021F, -9.120000F, -4.171813F, 3.456043F, 0.420000F, 8.343625F, new CubeDeformation(0F))
            .texOffs(73, 2).addBox(-3.981438F, -9.540000F, -1.649165F, 7.962875F, 0.420000F, 3.298331F, new CubeDeformation(0F))
            .texOffs(99, 2).addBox(-1.649165F, -9.540000F, -3.981438F, 3.298331F, 0.420000F, 7.962875F, new CubeDeformation(0F))
            .texOffs(142, 2).addBox(-3.791063F, -9.960000F, -1.570310F, 7.582125F, 0.420000F, 3.140619F, new CubeDeformation(0F))
            .texOffs(167, 2).addBox(-1.570310F, -9.960000F, -3.791063F, 3.140619F, 0.420000F, 7.582125F, new CubeDeformation(0F))
            .texOffs(208, 2).addBox(-3.600688F, -10.380000F, -1.491454F, 7.201375F, 0.420000F, 2.982907F, new CubeDeformation(0F))
            .texOffs(232, 2).addBox(-1.491454F, -10.380000F, -3.600688F, 2.982907F, 0.420000F, 7.201375F, new CubeDeformation(0F))
            .texOffs(271, 2).addBox(-3.410313F, -10.800000F, -1.412598F, 6.820625F, 0.420000F, 2.825195F, new CubeDeformation(0F))
            .texOffs(294, 2).addBox(-1.412598F, -10.800000F, -3.410313F, 2.825195F, 0.420000F, 6.820625F, new CubeDeformation(0F))
            .texOffs(332, 2).addBox(-3.219938F, -11.220000F, -1.333742F, 6.439875F, 0.420000F, 2.667484F, new CubeDeformation(0F))
            .texOffs(354, 2).addBox(-1.333742F, -11.220000F, -3.219938F, 2.667484F, 0.420000F, 6.439875F, new CubeDeformation(0F))
            .texOffs(390, 2).addBox(-3.029562F, -11.640000F, -1.254886F, 6.059125F, 0.420000F, 2.509772F, new CubeDeformation(0F))
            .texOffs(411, 2).addBox(-1.254886F, -11.640000F, -3.029562F, 2.509772F, 0.420000F, 6.059125F, new CubeDeformation(0F))
            .texOffs(446, 2).addBox(-2.839188F, -12.060000F, -1.176030F, 5.678375F, 0.420000F, 2.352060F, new CubeDeformation(0F))
            .texOffs(466, 2).addBox(-1.176030F, -12.060000F, -2.839188F, 2.352060F, 0.420000F, 5.678375F, new CubeDeformation(0F))
            .texOffs(2, 14).addBox(-4.267000F, -8.700000F, -1.767449F, 8.534000F, 19.300000F, 3.534899F, new CubeDeformation(0F))
            .texOffs(30, 14).addBox(-1.767449F, -8.700000F, -4.267000F, 3.534899F, 19.300000F, 8.534000F, new CubeDeformation(0F))
            .texOffs(76, 14).addBox(-4.270000F, 10.600000F, -1.768692F, 8.540000F, 0.800000F, 3.537384F, new CubeDeformation(0F))
            .texOffs(104, 14).addBox(-1.768692F, 10.600000F, -4.270000F, 3.537384F, 0.800000F, 8.540000F, new CubeDeformation(0F))
            .texOffs(150, 14).addBox(-3.150000F, 11.400000F, -1.304773F, 6.300000F, 0.800000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(171, 14).addBox(-1.304773F, 11.400000F, -3.150000F, 2.609545F, 0.800000F, 6.300000F, new CubeDeformation(0F))
            .texOffs(206, 14).addBox(-2.550000F, 12.190000F, -1.056245F, 5.100000F, 0.012000F, 2.112489F, new CubeDeformation(0F))
            .texOffs(224, 14).addBox(-1.056245F, 12.190000F, -2.550000F, 2.112489F, 0.012000F, 5.100000F, new CubeDeformation(0F))
            .texOffs(254, 14).addBox(4.180000F, -7.200000F, -0.200000F, 0.260000F, 16.400000F, 0.400000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.000000F, 0F));
        booster.addOrReplaceChild("booster_r45", CubeListBuilder.create()
            .texOffs(56, 2).addBox(-1.728021F, -9.120000F, 0.715770F, 3.456043F, 0.420000F, 3.456043F, new CubeDeformation(0F))
            .texOffs(56, 2).addBox(0.715770F, -9.120000F, -1.728021F, 3.456043F, 0.420000F, 3.456043F, new CubeDeformation(0F))
            .texOffs(56, 2).addBox(-4.171813F, -9.120000F, -1.728021F, 3.456043F, 0.420000F, 3.456043F, new CubeDeformation(0F))
            .texOffs(56, 2).addBox(-1.728021F, -9.120000F, -4.171813F, 3.456043F, 0.420000F, 3.456043F, new CubeDeformation(0F))
            .texOffs(125, 2).addBox(-1.649165F, -9.540000F, 0.683107F, 3.298331F, 0.420000F, 3.298331F, new CubeDeformation(0F))
            .texOffs(125, 2).addBox(0.683107F, -9.540000F, -1.649165F, 3.298331F, 0.420000F, 3.298331F, new CubeDeformation(0F))
            .texOffs(125, 2).addBox(-3.981438F, -9.540000F, -1.649165F, 3.298331F, 0.420000F, 3.298331F, new CubeDeformation(0F))
            .texOffs(125, 2).addBox(-1.649165F, -9.540000F, -3.981438F, 3.298331F, 0.420000F, 3.298331F, new CubeDeformation(0F))
            .texOffs(192, 2).addBox(-1.570310F, -9.960000F, 0.650443F, 3.140619F, 0.420000F, 3.140619F, new CubeDeformation(0F))
            .texOffs(192, 2).addBox(0.650443F, -9.960000F, -1.570310F, 3.140619F, 0.420000F, 3.140619F, new CubeDeformation(0F))
            .texOffs(192, 2).addBox(-3.791063F, -9.960000F, -1.570310F, 3.140619F, 0.420000F, 3.140619F, new CubeDeformation(0F))
            .texOffs(192, 2).addBox(-1.570310F, -9.960000F, -3.791063F, 3.140619F, 0.420000F, 3.140619F, new CubeDeformation(0F))
            .texOffs(256, 2).addBox(-1.491454F, -10.380000F, 0.617780F, 2.982907F, 0.420000F, 2.982907F, new CubeDeformation(0F))
            .texOffs(256, 2).addBox(0.617780F, -10.380000F, -1.491454F, 2.982907F, 0.420000F, 2.982907F, new CubeDeformation(0F))
            .texOffs(256, 2).addBox(-3.600688F, -10.380000F, -1.491454F, 2.982907F, 0.420000F, 2.982907F, new CubeDeformation(0F))
            .texOffs(256, 2).addBox(-1.491454F, -10.380000F, -3.600688F, 2.982907F, 0.420000F, 2.982907F, new CubeDeformation(0F))
            .texOffs(317, 2).addBox(-1.412598F, -10.800000F, 0.585117F, 2.825195F, 0.420000F, 2.825195F, new CubeDeformation(0F))
            .texOffs(317, 2).addBox(0.585117F, -10.800000F, -1.412598F, 2.825195F, 0.420000F, 2.825195F, new CubeDeformation(0F))
            .texOffs(317, 2).addBox(-3.410313F, -10.800000F, -1.412598F, 2.825195F, 0.420000F, 2.825195F, new CubeDeformation(0F))
            .texOffs(317, 2).addBox(-1.412598F, -10.800000F, -3.410313F, 2.825195F, 0.420000F, 2.825195F, new CubeDeformation(0F))
            .texOffs(376, 2).addBox(-1.333742F, -11.220000F, 0.552454F, 2.667484F, 0.420000F, 2.667484F, new CubeDeformation(0F))
            .texOffs(376, 2).addBox(0.552454F, -11.220000F, -1.333742F, 2.667484F, 0.420000F, 2.667484F, new CubeDeformation(0F))
            .texOffs(376, 2).addBox(-3.219938F, -11.220000F, -1.333742F, 2.667484F, 0.420000F, 2.667484F, new CubeDeformation(0F))
            .texOffs(376, 2).addBox(-1.333742F, -11.220000F, -3.219938F, 2.667484F, 0.420000F, 2.667484F, new CubeDeformation(0F))
            .texOffs(432, 2).addBox(-1.254886F, -11.640000F, 0.519791F, 2.509772F, 0.420000F, 2.509772F, new CubeDeformation(0F))
            .texOffs(432, 2).addBox(0.519791F, -11.640000F, -1.254886F, 2.509772F, 0.420000F, 2.509772F, new CubeDeformation(0F))
            .texOffs(432, 2).addBox(-3.029562F, -11.640000F, -1.254886F, 2.509772F, 0.420000F, 2.509772F, new CubeDeformation(0F))
            .texOffs(432, 2).addBox(-1.254886F, -11.640000F, -3.029562F, 2.509772F, 0.420000F, 2.509772F, new CubeDeformation(0F))
            .texOffs(486, 2).addBox(-1.176030F, -12.060000F, 0.487128F, 2.352060F, 0.420000F, 2.352060F, new CubeDeformation(0F))
            .texOffs(486, 2).addBox(0.487128F, -12.060000F, -1.176030F, 2.352060F, 0.420000F, 2.352060F, new CubeDeformation(0F))
            .texOffs(486, 2).addBox(-2.839188F, -12.060000F, -1.176030F, 2.352060F, 0.420000F, 2.352060F, new CubeDeformation(0F))
            .texOffs(486, 2).addBox(-1.176030F, -12.060000F, -2.839188F, 2.352060F, 0.420000F, 2.352060F, new CubeDeformation(0F))
            .texOffs(58, 14).addBox(-1.767449F, -8.700000F, 0.732101F, 3.534899F, 19.300000F, 3.534899F, new CubeDeformation(0F))
            .texOffs(58, 14).addBox(0.732101F, -8.700000F, -1.767449F, 3.534899F, 19.300000F, 3.534899F, new CubeDeformation(0F))
            .texOffs(58, 14).addBox(-4.267000F, -8.700000F, -1.767449F, 3.534899F, 19.300000F, 3.534899F, new CubeDeformation(0F))
            .texOffs(58, 14).addBox(-1.767449F, -8.700000F, -4.267000F, 3.534899F, 19.300000F, 3.534899F, new CubeDeformation(0F))
            .texOffs(132, 14).addBox(-1.768692F, 10.600000F, 0.732616F, 3.537384F, 0.800000F, 3.537384F, new CubeDeformation(0F))
            .texOffs(132, 14).addBox(0.732616F, 10.600000F, -1.768692F, 3.537384F, 0.800000F, 3.537384F, new CubeDeformation(0F))
            .texOffs(132, 14).addBox(-4.270000F, 10.600000F, -1.768692F, 3.537384F, 0.800000F, 3.537384F, new CubeDeformation(0F))
            .texOffs(132, 14).addBox(-1.768692F, 10.600000F, -4.270000F, 3.537384F, 0.800000F, 3.537384F, new CubeDeformation(0F))
            .texOffs(192, 14).addBox(-1.304773F, 11.400000F, 0.540455F, 2.609545F, 0.800000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(192, 14).addBox(0.540455F, 11.400000F, -1.304773F, 2.609545F, 0.800000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(192, 14).addBox(-3.150000F, 11.400000F, -1.304773F, 2.609545F, 0.800000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(192, 14).addBox(-1.304773F, 11.400000F, -3.150000F, 2.609545F, 0.800000F, 2.609545F, new CubeDeformation(0F))
            .texOffs(242, 14).addBox(-1.056245F, 12.190000F, 0.437511F, 2.112489F, 0.012000F, 2.112489F, new CubeDeformation(0F))
            .texOffs(242, 14).addBox(0.437511F, 12.190000F, -1.056245F, 2.112489F, 0.012000F, 2.112489F, new CubeDeformation(0F))
            .texOffs(242, 14).addBox(-2.550000F, 12.190000F, -1.056245F, 2.112489F, 0.012000F, 2.112489F, new CubeDeformation(0F))
            .texOffs(242, 14).addBox(-1.056245F, 12.190000F, -2.550000F, 2.112489F, 0.012000F, 2.112489F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 0.785398F, 0F));
        booster.addOrReplaceChild("booster_r90", CubeListBuilder.create()
            .texOffs(254, 14).addBox(4.180000F, -7.200000F, -0.200000F, 0.260000F, 16.400000F, 0.400000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 1.570796F, 0F));
        booster.addOrReplaceChild("booster_r180", CubeListBuilder.create()
            .texOffs(254, 14).addBox(4.180000F, -7.200000F, -0.200000F, 0.260000F, 16.400000F, 0.400000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 3.141593F, 0F));
        booster.addOrReplaceChild("booster_r270", CubeListBuilder.create()
            .texOffs(254, 14).addBox(4.180000F, -7.200000F, -0.200000F, 0.260000F, 16.400000F, 0.400000F, new CubeDeformation(0F))
            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, 4.712389F, 0F));
        return LayerDefinition.create(mesh, 512, 512);
    }
    @Override public void setupAnim(T entity, float a, float b, float c, float yaw, float pitch) {}
    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {
        root.render(pose, buffer, light, overlay, r, g, b, a);
    }
}
