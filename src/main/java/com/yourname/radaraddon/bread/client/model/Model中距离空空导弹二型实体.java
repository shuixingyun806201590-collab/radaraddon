package com.yourname.radaraddon.bread.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

public class Model中距离空空导弹二型实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_zhong_ju_chi_kong_kong_dao_dan_er_xing_shi_ti"), "main");
    public final ModelPart medium_AA_missile2;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model中距离空空导弹二型实体(ModelPart root) {
        this.medium_AA_missile2 = root.getChild("medium_AA_missile2");
        this.wing1 = this.medium_AA_missile2.getChild("wing1");
        this.wing2 = this.medium_AA_missile2.getChild("wing2");
        this.wing3 = this.medium_AA_missile2.getChild("wing3");
        this.wing4 = this.medium_AA_missile2.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition medium_AA_missile2 = partdefinition.addOrReplaceChild("medium_AA_missile2", CubeListBuilder.create(), PartPose.offsetAndRotation(-0.5714f, -9.9388f, -3.3469f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition cube_r1 = medium_AA_missile2.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(0, 46).addBox(-1.5f, -1.5f, -22.5f, 3.0f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(24, 53).addBox(-1.0f, -1.0f, -23.5f, 2.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.0f, -2.0f, -17.5f, 4.0f, 4.0f, 42.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-1.9626f, -2.7707f, 9.4388f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing1 = medium_AA_missile2.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(1.4719f, 2.078f, 2.7959f));
        PartDefinition cube_r2 = wing1.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 54).addBox(0.0f, -6.0f, -9.5f, 0.0f, 4.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(8, 54).addBox(0.0f, -5.0f, -12.5f, 0.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(6, 54).addBox(0.0f, -5.0f, 19.5f, 0.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(30, 53).addBox(0.0f, -7.0f, 20.5f, 0.0f, 5.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(40, 51).addBox(0.0f, -7.0f, -11.5f, 0.0f, 5.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(44, 49).addBox(0.0f, -8.0f, 21.5f, 0.0f, 6.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.4345f, -4.8487f, 6.6429f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing2 = medium_AA_missile2.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(1.4719f, 2.078f, 2.7959f));
        PartDefinition cube_r3 = wing2.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(34, 53).addBox(0.0f, 2.0f, -9.5f, 0.0f, 4.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(4, 54).addBox(0.0f, 2.0f, -12.5f, 0.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(2, 54).addBox(0.0f, 2.0f, 19.5f, 0.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(32, 53).addBox(0.0f, 2.0f, 20.5f, 0.0f, 5.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(36, 52).addBox(0.0f, 2.0f, -11.5f, 0.0f, 5.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(50, 49).addBox(0.0f, 2.0f, 21.5f, 0.0f, 6.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.4345f, -4.8487f, 6.6429f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing3 = medium_AA_missile2.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(1.4719f, 2.078f, 2.7959f));
        PartDefinition cube_r4 = wing3.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(16, 52).addBox(2.0f, 0.0f, -9.5f, 4.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(52, 47).addBox(2.0f, 0.0f, -12.5f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(52, 46).addBox(2.0f, 0.0f, 19.5f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(16, 51).addBox(2.0f, 0.0f, 20.5f, 5.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(16, 49).addBox(2.0f, 0.0f, -11.5f, 5.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(16, 46).addBox(2.0f, 0.0f, 21.5f, 6.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.4345f, -4.8487f, 6.6429f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing4 = medium_AA_missile2.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(1.4719f, 2.078f, 2.7959f));
        PartDefinition cube_r5 = wing4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(26, 52).addBox(-6.0f, 0.0f, -9.5f, 4.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(16, 53).addBox(-5.0f, 0.0f, -12.5f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(52, 48).addBox(-5.0f, 0.0f, 19.5f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(28, 51).addBox(-7.0f, 0.0f, 20.5f, 5.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(30, 49).addBox(-7.0f, 0.0f, -11.5f, 5.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(34, 46).addBox(-8.0f, 0.0f, 21.5f, 6.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.4345f, -4.8487f, 6.6429f, 0.0f, 0.0f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.medium_AA_missile2.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
