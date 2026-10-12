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

public class Model\u767d\u78f7\u5f39\u70b8\u5f39\u5b9e\u4f53<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_bai_lin_dan_zha_dan_shi_ti"), "main");
    public final ModelPart White_phosphorus_bomb;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model\u767d\u78f7\u5f39\u70b8\u5f39\u5b9e\u4f53(ModelPart root) {
        this.White_phosphorus_bomb = root.getChild("White_phosphorus_bomb");
        this.wing1 = this.White_phosphorus_bomb.getChild("wing1");
        this.wing2 = this.White_phosphorus_bomb.getChild("wing2");
        this.wing3 = this.White_phosphorus_bomb.getChild("wing3");
        this.wing4 = this.White_phosphorus_bomb.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition White_phosphorus_bomb = partdefinition.addOrReplaceChild("White_phosphorus_bomb", CubeListBuilder.create(), PartPose.offsetAndRotation(0.7145f, 14.6111f, -2.9427f, -1.5708f, -0.7854f, 0.0f));
        PartDefinition cube_r1 = White_phosphorus_bomb.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(22, 61).addBox(-2.0f, -2.0f, -21.5f, 4.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(44, 57).addBox(-3.0f, -3.0f, 10.5f, 1.0f, 1.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(40, 61).addBox(-3.0f, -2.0f, 19.5f, 1.0f, 4.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(0, 61).addBox(-3.0f, 2.0f, 10.5f, 1.0f, 1.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(32, 68).addBox(-2.0f, -3.0f, 19.5f, 4.0f, 1.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(44, 46).addBox(2.0f, -3.0f, 10.5f, 1.0f, 1.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(22, 68).addBox(-2.0f, -2.0f, 10.5f, 4.0f, 4.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(42, 68).addBox(-2.0f, 2.0f, 19.5f, 4.0f, 1.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(36, 61).addBox(2.0f, -2.0f, 19.5f, 1.0f, 4.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(60, 35).addBox(2.0f, 2.0f, 10.5f, 1.0f, 1.0f, 10.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5756f, -2.586f, -11.1111f, 0.0f, 0.0f, 1.5708f));
        PartDefinition cube_r2 = White_phosphorus_bomb.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0f, -3.0f, -18.5f, 6.0f, 6.0f, 29.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5756f, -2.586f, -11.1111f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing1 = White_phosphorus_bomb.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(-4.3328f, 7.1116f, -1.6944f));
        PartDefinition cube_r3 = wing1.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(66, 56).addBox(0.0f, -5.0f, 4.5f, 0.0f, 2.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(0, 46).addBox(0.0f, -7.0f, 9.5f, 0.0f, 4.0f, 11.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.9084f, -9.6976f, -9.4167f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing2 = White_phosphorus_bomb.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(-4.3328f, 7.1116f, -1.6944f));
        PartDefinition cube_r4 = wing2.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(66, 51).addBox(3.0f, 0.0f, 4.5f, 2.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(30, 35).addBox(3.0f, 0.0f, 9.5f, 4.0f, 0.0f, 11.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.9084f, -9.6976f, -9.4167f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing3 = White_phosphorus_bomb.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(-4.3328f, 7.1116f, -1.6944f));
        PartDefinition cube_r5 = wing3.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(66, 46).addBox(-5.0f, 0.0f, 4.5f, 2.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(0, 35).addBox(-7.0f, 0.0f, 9.5f, 4.0f, 0.0f, 11.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.9084f, -9.6976f, -9.4167f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing4 = White_phosphorus_bomb.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(-4.3328f, 7.1116f, -1.6944f));
        PartDefinition cube_r6 = wing4.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(66, 63).addBox(0.0f, 3.0f, 4.5f, 0.0f, 2.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(22, 46).addBox(0.0f, 3.0f, 9.5f, 0.0f, 4.0f, 11.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.9084f, -9.6976f, -9.4167f, 0.0f, 0.0f, 1.5708f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.White_phosphorus_bomb.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}

