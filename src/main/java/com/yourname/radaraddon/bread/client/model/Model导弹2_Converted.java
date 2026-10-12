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
public class Model导弹2_Converted<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_dao_dan_2_converted"), "main");
	public final ModelPart bone;

	public Model导弹2_Converted(ModelPart root) {
		this.bone = root.getChild("bone");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bone = partdefinition.addOrReplaceChild("bone", CubeListBuilder.create(), PartPose.offset(8.0F, 24.0F, -8.0F));
		PartDefinition cube_r1 = bone.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(58, 58).addBox(-1.0F, -1.0F, -22.25F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(42, 44).addBox(-5.0F, 0.0F, 17.75F, 3.0F, 0.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(52, 55)
						.addBox(2.0F, 0.0F, 14.75F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(52, 58).addBox(0.0F, -4.0F, 14.75F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(10, 54)
						.addBox(-4.0F, 0.0F, 14.75F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(12, 57).addBox(0.0F, 2.0F, 14.75F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(20, 44)
						.addBox(2.0F, 0.0F, 17.75F, 3.0F, 0.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(36, 52).addBox(0.0F, 2.0F, 17.75F, 0.0F, 3.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(20, 52)
						.addBox(0.0F, -5.0F, 17.75F, 0.0F, 3.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(0, 44).addBox(-1.5F, -1.5F, -21.25F, 3.0F, 3.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-2.0F, -2.0F, -14.25F, 4.0F, 4.0F, 40.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -26.0F, 6.25F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition cube_r2 = bone.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(6, 57).addBox(0.0179F, 1.8177F, -10.25F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 57).addBox(0.0179F, -3.7823F, -10.25F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 54)
						.addBox(1.8179F, 0.0177F, -10.25F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 62).addBox(-2.7821F, 0.0177F, -12.25F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(10, 62)
						.addBox(0.0179F, -2.7823F, -12.25F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(58, 61).addBox(1.8179F, 0.0177F, -12.25F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(6, 62)
						.addBox(0.0179F, 1.8177F, -12.25F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(52, 52).addBox(-3.7821F, 0.0177F, -10.25F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -26.0F, 6.25F, -1.5708F, -0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bone.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
