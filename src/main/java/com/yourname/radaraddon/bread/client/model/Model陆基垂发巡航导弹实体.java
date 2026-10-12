package com.yourname.radaraddon.bread.client.model;

import net.minecraft.world.entity.Entity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.EntityModel;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Model\u9646\u57fa\u5782\u53d1\u5de1\u822a\u5bfc\u5f39\u5b9e\u4f53<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_lu_ji_chui_fa_xun_hang_dao_dan_shi_ti"), "main");
    public final ModelPart ground_cruise_missile;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model\u9646\u57fa\u5782\u53d1\u5de1\u822a\u5bfc\u5f39\u5b9e\u4f53(ModelPart root) {
        this.ground_cruise_missile = root.getChild("ground_cruise_missile");
        this.wing1 = this.ground_cruise_missile.getChild("wing1");
        this.wing2 = this.ground_cruise_missile.getChild("wing2");
        this.wing3 = this.ground_cruise_missile.getChild("wing3");
        this.wing4 = this.ground_cruise_missile.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition ground_cruise_missile = partdefinition.addOrReplaceChild("ground_cruise_missile", CubeListBuilder.create().texOffs(48, 48).addBox(-3.0f, -27.0f, -3.0f, 6.0f, 10.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(76, 53).addBox(-2.0f, -33.0f, -2.0f, 4.0f, 5.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-3.0f, -20.0f, -4.0f, 6.0f, 35.0f, 8.0f, new CubeDeformation(0.0f)).texOffs(12, 84).addBox(-2.0f, -28.0f, -4.0f, 4.0f, 8.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(28, 80).addBox(-4.0f, -28.0f, -2.0f, 2.0f, 8.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(84, 62).addBox(-2.0f, -28.0f, 2.0f, 4.0f, 8.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(0, 84).addBox(2.0f, -28.0f, -2.0f, 2.0f, 8.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 43).addBox(-4.0f, -20.0f, -3.0f, 1.0f, 35.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(28, 48).addBox(-5.0f, -13.0f, -2.0f, 1.0f, 28.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(38, 48).addBox(4.0f, -13.0f, -2.0f, 1.0f, 28.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(52, 64).addBox(-2.0f, -13.0f, -5.0f, 4.0f, 28.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(62, 64).addBox(-2.0f, -13.0f, 4.0f, 4.0f, 28.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(14, 43).addBox(3.0f, -20.0f, -3.0f, 1.0f, 35.0f, 6.0f, new CubeDeformation(0.0f)), PartPose.offset(0.0f, 25.0f, 0.0f));
        PartDefinition cube_r1 = ground_cruise_missile.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(88, 0).addBox(3.0f, -8.5f, -1.5f, 2.0f, 7.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(76, 0).addBox(3.0f, -1.5f, -2.0f, 2.0f, 15.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(72, 87).addBox(-5.0f, -8.5f, -1.5f, 2.0f, 7.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(72, 68).addBox(-5.0f, -1.5f, -2.0f, 2.0f, 15.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(82, 90).addBox(-1.5f, -8.5f, 3.0f, 3.0f, 7.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(76, 36).addBox(-2.0f, -1.5f, 3.0f, 4.0f, 15.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(88, 44).addBox(-1.5f, -8.5f, -5.0f, 3.0f, 7.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(76, 19).addBox(-2.0f, -1.5f, -5.0f, 4.0f, 15.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.5f, 0.0f, 0.0f, -0.7854f, 0.0f));
        PartDefinition cube_r2 = ground_cruise_missile.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(28, 24).addBox(0.0f, 2.0f, -10.0f, 0.0f, 4.0f, 20.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, -8.0f, 15.0f, -0.3927f, 0.0f, 0.0f));
        PartDefinition cube_r3 = ground_cruise_missile.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(28, 0).addBox(0.0f, 2.0f, -10.0f, 0.0f, 4.0f, 20.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, -8.0f, -15.0f, 0.3927f, 0.0f, 0.0f));
        PartDefinition cube_r4 = ground_cruise_missile.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(88, 37).addBox(-2.0f, -2.6675f, -1.0f, 4.0f, 5.3349f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, -30.0817f, 2.0553f, 0.3927f, 0.0f, 0.0f));
        PartDefinition cube_r5 = ground_cruise_missile.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(88, 30).addBox(-2.0f, -2.6675f, -1.0f, 4.0f, 5.3349f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, -30.0817f, -2.0553f, -0.3927f, 0.0f, 0.0f));
        PartDefinition cube_r6 = ground_cruise_missile.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(84, 72).addBox(-1.0f, -1.2261f, -2.0f, 2.0f, 5.3349f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5037f, -31.4134f, 0.0f, 0.0f, 0.0f, -0.3927f));
        PartDefinition cube_r7 = ground_cruise_missile.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(96, 81).addBox(-1.0f, -3.3349f, -2.0f, 2.0f, 5.3349f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-2.3108f, -29.4651f, 0.0f, 0.0f, 0.0f, 0.3927f));
        PartDefinition cube_r8 = ground_cruise_missile.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(72, 34).addBox(-0.9f, -17.0f, -0.5f, 1.4f, 33.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.0f, -1.0f, -3.2929f, 0.0f, 0.7854f, 0.0f));
        PartDefinition cube_r9 = ground_cruise_missile.addOrReplaceChild("cube_r9", CubeListBuilder.create().texOffs(72, 0).addBox(-0.5f, -17.0f, -0.5f, 1.4f, 33.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(3.0f, -1.0f, -3.2929f, 0.0f, -0.7854f, 0.0f));
        PartDefinition cube_r10 = ground_cruise_missile.addOrReplaceChild("cube_r10", CubeListBuilder.create().texOffs(48, 64).addBox(5.5f, -16.5f, -0.7f, 1.0f, 33.0f, 1.4f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(7.3841f, -1.5f, 7.3941f, -3.1416f, 0.7854f, 3.1416f));
        PartDefinition cube_r11 = ground_cruise_missile.addOrReplaceChild("cube_r11", CubeListBuilder.create().texOffs(68, 0).addBox(-0.9f, -17.0f, -0.5f, 1.4f, 33.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.0f, -1.0f, 3.2929f, 0.0f, -0.7854f, 0.0f));
        PartDefinition wing1 = ground_cruise_missile.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 0.0f));
        PartDefinition cube_r12 = wing1.addOrReplaceChild("cube_r12", CubeListBuilder.create().texOffs(24, 92).addBox(-10.0f, 8.5f, 0.0f, 5.0f, 5.0f, 0.0f, new CubeDeformation(0.0f)).texOffs(76, 62).addBox(-9.0f, 4.5f, 0.0f, 4.0f, 4.0f, 0.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.5f, 0.0f, 0.0f, -0.7854f, 0.0f));
        PartDefinition wing2 = ground_cruise_missile.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 0.0f));
        PartDefinition cube_r13 = wing2.addOrReplaceChild("cube_r13", CubeListBuilder.create().texOffs(92, 53).addBox(5.0f, 8.5f, 0.0f, 5.0f, 5.0f, 0.0f, new CubeDeformation(0.0f)).texOffs(92, 58).addBox(5.0f, 4.5f, 0.0f, 4.0f, 4.0f, 0.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.5f, 0.0f, 0.0f, -0.7854f, 0.0f));
        PartDefinition wing3 = ground_cruise_missile.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 0.0f));
        PartDefinition cube_r14 = wing3.addOrReplaceChild("cube_r14", CubeListBuilder.create().texOffs(88, 10).addBox(0.0f, 8.5f, -10.0f, 0.0f, 5.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(40, 80).addBox(0.0f, 4.5f, -9.0f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.5f, 0.0f, 0.0f, -0.7854f, 0.0f));
        PartDefinition wing4 = ground_cruise_missile.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 0.0f));
        PartDefinition cube_r15 = wing4.addOrReplaceChild("cube_r15", CubeListBuilder.create().texOffs(88, 20).addBox(0.0f, 8.5f, 5.0f, 0.0f, 5.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(40, 88).addBox(0.0f, 4.5f, 5.0f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.5f, 0.0f, 0.0f, -0.7854f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.ground_cruise_missile.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}

