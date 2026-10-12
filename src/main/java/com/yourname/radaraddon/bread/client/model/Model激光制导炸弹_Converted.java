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

// Made with Blockbench 4.12.4
// Exported for Minecraft version 1.17 or later with Mojang mappings
// Paste this class into your mod and generate all required imports
public class Model激光制导炸弹_Converted<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_ji_guang_zhi_dao_zha_dan_converted"), "main");
	public final ModelPart bone;

	public Model激光制导炸弹_Converted(ModelPart root) {
		this.bone = root.getChild("bone");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bone = partdefinition.addOrReplaceChild("bone", CubeListBuilder.create(), PartPose.offset(8.0F, 24.0F, -8.0F));
		PartDefinition cube_r1 = bone.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(56, 70).addBox(-1.0F, -1.0F, -22.25F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(44, 62).addBox(-5.0F, 0.0F, 17.75F, 3.0F, 0.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(66, 61)
						.addBox(2.0F, 0.0F, 14.75F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(50, 70).addBox(0.0F, -4.0F, 14.75F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 58)
						.addBox(-4.0F, 0.0F, 14.75F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(44, 70).addBox(0.0F, 2.0F, 14.75F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(44, 54)
						.addBox(2.0F, 0.0F, 17.75F, 3.0F, 0.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(16, 66).addBox(0.0F, 2.0F, 17.75F, 0.0F, 3.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(0, 66)
						.addBox(0.0F, -5.0F, 17.75F, 0.0F, 3.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(44, 44).addBox(-1.5F, -1.5F, -21.25F, 3.0F, 3.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(32, 66)
						.addBox(-2.5F, -2.5F, 12.75F, 5.0F, 5.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(64, 44).addBox(-2.5F, -2.5F, -6.25F, 5.0F, 5.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 44)
						.addBox(-3.0F, -3.0F, -3.25F, 6.0F, 6.0F, 16.0F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-2.0F, -2.0F, -14.25F, 4.0F, 4.0F, 40.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -26.0F, 8.25F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition cube_r2 = bone.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(66, 69).addBox(0.0179F, 1.8177F, -10.25F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 64).addBox(0.0179F, -3.7823F, -10.25F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 55)
						.addBox(1.8179F, 0.0177F, -10.25F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(38, 72).addBox(-2.7821F, 0.0177F, -12.25F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(72, 64)
						.addBox(0.0179F, -2.7823F, -12.25F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(32, 72).addBox(1.8179F, 0.0177F, -12.25F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(62, 70)
						.addBox(0.0179F, 1.8177F, -12.25F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(66, 52).addBox(-3.7821F, 0.0177F, -10.25F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -26.0F, 8.25F, -1.5708F, -0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bone.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
