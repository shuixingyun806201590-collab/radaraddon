/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  net.minecraft.client.model.EntityModel
 *  net.minecraft.client.model.geom.ModelLayerLocation
 *  net.minecraft.client.model.geom.ModelPart
 *  net.minecraft.client.model.geom.PartPose
 *  net.minecraft.client.model.geom.builders.CubeDeformation
 *  net.minecraft.client.model.geom.builders.CubeListBuilder
 *  net.minecraft.client.model.geom.builders.LayerDefinition
 *  net.minecraft.client.model.geom.builders.MeshDefinition
 *  net.minecraft.client.model.geom.builders.PartDefinition
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.world.entity.Entity
 */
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

public class ModelGaoBaoYuLei<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_gao_bao_yu_lei_shi_ti"), "main");
    public final ModelPart all;

    public ModelGaoBaoYuLei(ModelPart root) {
        this.all = root.getChild("all");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition all = partdefinition.addOrReplaceChild("all", CubeListBuilder.create(), PartPose.offset(0.0f, 11.0f, 0.0f));
        PartDefinition cube_r1 = all.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(0, 54).addBox(-4.5f, 0.0f, 11.125f, 2.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(14, 52).addBox(2.5f, 0.0f, 15.125f, 3.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(14, 47).addBox(-5.5f, 0.0f, 15.125f, 3.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(50, 53).addBox(2.5f, 0.0f, 11.125f, 2.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(40, 53).addBox(0.0f, 2.5f, 15.125f, 0.0f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(12, 57).addBox(0.0f, 2.5f, 11.125f, 0.0f, 2.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(30, 55).addBox(0.0f, -4.5f, 11.125f, 0.0f, 2.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(30, 47).addBox(0.0f, -5.5f, 15.125f, 0.0f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(22, 36).addBox(-3.5f, -3.5f, 20.125f, 7.0f, 7.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 47).addBox(-1.5f, -1.5f, 20.125f, 3.0f, 3.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 36).addBox(-2.5f, -2.5f, 14.125f, 5.0f, 5.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(44, 36).addBox(-2.5f, -2.5f, -20.875f, 5.0f, 5.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(44, 46).addBox(-2.0f, -2.0f, -23.875f, 4.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-3.0f, -3.0f, -15.875f, 6.0f, 6.0f, 30.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 0.0f, -1.5708f, 0.0f, 0.0f));
        PartDefinition cube_r2 = all.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(40, 47).addBox(8.5625f, -3.3f, 19.9218f, 0.0f, 1.8f, 1.5f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 0.0f, -1.5708f, 0.0f, 0.3927f));
        PartDefinition cube_r3 = all.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(0, 58).addBox(-8.5625f, 1.5f, 19.9218f, 0.0f, 1.8f, 1.5f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 0.0f, -1.5708f, 0.0f, -0.3927f));
        PartDefinition cube_r4 = all.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(50, 57).addBox(-3.3f, -8.5625f, 19.9218f, 1.8f, 0.0f, 1.5f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 0.0f, -1.9635f, 0.0f, 0.0f));
        PartDefinition cube_r5 = all.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(20, 57).addBox(1.5f, 8.5625f, 19.9218f, 1.8f, 0.0f, 1.5f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 0.0f, -1.1781f, 0.0f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.all.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
    public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}

