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

public class Model\u51dd\u56fa\u6c7d\u6cb9\u5f39\u5b9e\u4f53<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_ning_gu_qi_you_dan_shi_ti"), "main");
    public final ModelPart bb_main;

    public Model\u51dd\u56fa\u6c7d\u6cb9\u5f39\u5b9e\u4f53(ModelPart root) {
        this.bb_main = root.getChild("bb_main");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0f, 24.0f, 0.0f));
        PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(14, 47).addBox(-0.4827f, -0.4813f, -17.325f, 1.0f, 1.0f, 0.6f, new CubeDeformation(0.0f)).texOffs(34, 42).addBox(-1.9827f, -1.9813f, -16.725f, 4.0f, 4.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(36, 34).addBox(-2.7827f, -3.1813f, 15.775f, 5.6f, 0.4f, 2.5f, new CubeDeformation(0.0f)).texOffs(36, 31).addBox(-2.7827f, 2.8187f, 15.775f, 5.6f, 0.4f, 2.5f, new CubeDeformation(0.0f)).texOffs(44, 42).addBox(2.8173f, -3.1813f, 15.775f, 0.4f, 6.4f, 2.5f, new CubeDeformation(0.0f)).texOffs(10, 45).addBox(2.8173f, 2.8187f, 14.275f, 0.4f, 0.4f, 1.5f, new CubeDeformation(0.0f)).texOffs(10, 47).addBox(-3.1827f, 2.8187f, 14.275f, 0.4f, 0.4f, 1.5f, new CubeDeformation(0.0f)).texOffs(6, 45).addBox(2.8173f, -3.1813f, 14.275f, 0.4f, 0.4f, 1.5f, new CubeDeformation(0.0f)).texOffs(6, 47).addBox(-3.1827f, -3.1813f, 14.275f, 0.4f, 0.4f, 1.5f, new CubeDeformation(0.0f)).texOffs(0, 45).addBox(-3.1827f, -3.1813f, 15.775f, 0.4f, 6.4f, 2.5f, new CubeDeformation(0.0f)).texOffs(0, 31).addBox(-3.1827f, -3.1813f, 11.275f, 6.4f, 6.4f, 3.0f, new CubeDeformation(0.0f)).texOffs(18, 31).addBox(-2.9827f, -2.9813f, -15.725f, 6.0f, 6.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-3.4827f, -3.4813f, -12.725f, 7.0f, 7.0f, 24.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-0.0173f, -12.5187f, -0.275f, -1.5708f, 0.0f, 0.0f));
        PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 40).addBox(4.5f, 0.0f, 13.275f, 2.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(36, 37).addBox(-6.5f, 0.0f, 13.275f, 2.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(14, 40).addBox(0.0f, 4.5f, 13.275f, 0.0f, 2.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(24, 40).addBox(0.0f, -6.5f, 13.275f, 0.0f, 2.0f, 5.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-0.0173f, -12.5187f, -0.275f, -1.5708f, -0.7854f, 0.0f));
        return LayerDefinition.create(meshdefinition, 64, 64);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}

