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

// Made with Blockbench 4.12.6
// Exported for Minecraft version 1.17 or later with Mojang mappings
// Paste this class into your mod and generate all required imports
public class Model中等航空炸弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_zhong_deng_hang_kong_zha_dan_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model中等航空炸弹实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(20, 41).addBox(-1.225F, -1.225F, -18.125F, 2.7F, 2.7F, 0.5F, new CubeDeformation(0.0F)).texOffs(0, 36).addBox(-1.725F, -1.725F, -17.625F, 3.7F, 3.7F, 3.0F, new CubeDeformation(0.0F)).texOffs(22, 25)
						.addBox(-1.925F, -1.925F, -14.625F, 4.1F, 4.1F, 7.0F, new CubeDeformation(0.0F)).texOffs(28, 39).addBox(-3.925F, -0.125F, 14.375F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(28, 41)
						.addBox(-0.125F, 2.175F, 14.375F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(20, 39).addBox(2.175F, -0.125F, 14.375F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(26, 36)
						.addBox(-4.925F, -0.125F, 16.375F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(14, 36).addBox(2.175F, -0.125F, 16.375F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(14, 39)
						.addBox(-0.125F, 2.175F, 16.375F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(32, 41).addBox(-0.125F, -3.925F, 14.375F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(38, 36)
						.addBox(-0.125F, -4.925F, 16.375F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 25).addBox(-1.925F, -1.925F, 12.375F, 4.1F, 4.1F, 7.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-2.125F, -2.125F, -7.625F, 4.5F, 4.5F, 20.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -13.0232F, -0.375F, -1.5708F, 0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 64, 64);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
