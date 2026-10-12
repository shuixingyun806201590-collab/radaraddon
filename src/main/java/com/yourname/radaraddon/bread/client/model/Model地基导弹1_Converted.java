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
public class Model地基导弹1_Converted<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_di_ji_dao_dan_1_converted"), "main");
	public final ModelPart octagon2;
	public final ModelPart octagon3;
	public final ModelPart octagon4;
	public final ModelPart octagon;

	public Model地基导弹1_Converted(ModelPart root) {
		this.octagon2 = root.getChild("octagon2");
		this.octagon3 = root.getChild("octagon3");
		this.octagon4 = root.getChild("octagon4");
		this.octagon = root.getChild("octagon");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition octagon2 = partdefinition.addOrReplaceChild("octagon2", CubeListBuilder.create(), PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition octagon3 = partdefinition.addOrReplaceChild("octagon3", CubeListBuilder.create(), PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition octagon4 = partdefinition.addOrReplaceChild("octagon4",
				CubeListBuilder.create().texOffs(16, 51).addBox(-1.65F, -23.525F, -1.7F, 3.3F, 7.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(10, 71).addBox(1.65F, -23.525F, -1.7F, 0.475F, 1.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(38, 73)
						.addBox(-2.125F, -23.525F, -1.7F, 0.475F, 1.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(74, 23).addBox(-1.6931F, -23.527F, 1.6499F, 3.35F, 1.025F, 0.475F, new CubeDeformation(0.0F)).texOffs(74, 22)
						.addBox(-1.6569F, -23.527F, -2.1249F, 3.35F, 1.025F, 0.475F, new CubeDeformation(0.0F)).texOffs(66, 56).addBox(-1.575F, -23.9F, -1.575F, 3.15F, 0.5F, 3.15F, new CubeDeformation(0.0F)),
				PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition cube_r1 = octagon4.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(28, 65).addBox(-1.5F, -3.8F, -1.675F, 3.0F, 4.9F, 3.35F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-2.1932F, -19.4422F, -0.0182F, 0.0F, 0.0F, 0.3927F));
		PartDefinition cube_r2 = octagon4.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(16, 61).addBox(-1.5F, -3.8F, -1.675F, 3.0F, 4.9F, 3.35F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(2.1932F, -19.4422F, -0.0182F, 0.0F, 0.0F, -0.3927F));
		PartDefinition cube_r3 = octagon4.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(66, 24).addBox(-1.675F, -3.8F, -1.5F, 3.35F, 4.9F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0182F, -19.4422F, -2.1932F, -0.3927F, 0.0F, 0.0F));
		PartDefinition cube_r4 = octagon4.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(66, 32).addBox(-1.675F, -3.5F, -1.5F, 3.35F, 4.9F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0182F, -19.7194F, 2.0784F, 0.3927F, 0.0F, 0.0F));
		PartDefinition cube_r5 = octagon4.addOrReplaceChild("cube_r5",
				CubeListBuilder.create().texOffs(66, 40).addBox(0.0F, 7.0F, 5.0F, 0.0F, 3.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(74, 4).addBox(0.0F, 10.0F, -8.0F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(74, 9)
						.addBox(0.0F, 10.0F, 5.0F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(74, 74).addBox(-8.0F, 10.0F, 0.0F, 3.0F, 2.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(8, 75)
						.addBox(5.0F, 10.0F, 0.0F, 3.0F, 2.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(40, 65).addBox(0.0F, 3.0F, -7.0F, 0.0F, 4.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(66, 48)
						.addBox(0.0F, 7.0F, -10.0F, 0.0F, 3.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(74, 66).addBox(-7.0F, 3.0F, 0.0F, 2.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(74, 60)
						.addBox(0.0F, 3.0F, 5.0F, 0.0F, 4.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(74, 70).addBox(5.0F, 3.0F, 0.0F, 2.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(0, 71)
						.addBox(5.0F, 7.0F, 0.0F, 5.0F, 3.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(28, 73).addBox(-10.0F, 7.0F, 0.0F, 5.0F, 3.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(74, 18)
						.addBox(4.0F, 22.0F, 0.0F, 3.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(74, 0).addBox(5.0F, 26.0F, 0.0F, 4.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(74, 14)
						.addBox(-7.0F, 22.0F, 0.0F, 3.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(0, 74).addBox(-9.0F, 26.0F, 0.0F, 4.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(22, 69)
						.addBox(0.0F, 22.0F, -7.0F, 0.0F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 68).addBox(0.0F, 26.0F, -9.0F, 0.0F, 4.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(16, 69)
						.addBox(0.0F, 22.0F, 4.0F, 0.0F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 60).addBox(0.0F, 26.0F, 5.0F, 0.0F, 4.0F, 4.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -8.0F, 0.0F, 0.0F, -0.7854F, 0.0F));
		PartDefinition octagon = partdefinition.addOrReplaceChild("octagon",
				CubeListBuilder.create().texOffs(22, 0).addBox(-1.6569F, -19.0F, -4.0F, 3.3137F, 43.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(44, 46).addBox(-4.0F, -19.0F, -1.6569F, 8.0F, 43.0F, 3.3137F, new CubeDeformation(0.0F)),
				PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition octagon_r1 = octagon.addOrReplaceChild("octagon_r1",
				CubeListBuilder.create().texOffs(44, 0).addBox(-4.0F, -19.0F, -1.6569F, 8.0F, 43.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(0, 51).addBox(-5.0F, -8.0F, -0.6569F, 1.0F, 19.0F, 1.3137F, new CubeDeformation(0.0F)).texOffs(28, 51)
						.addBox(-5.0F, 11.0F, -1.6569F, 1.0F, 11.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(4, 51).addBox(4.0F, -8.0F, -0.6569F, 1.0F, 19.0F, 1.3137F, new CubeDeformation(0.0F)).texOffs(36, 51)
						.addBox(4.0F, 11.0F, -1.6569F, 1.0F, 11.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(8, 51).addBox(-0.6569F, -8.0F, 4.0F, 1.3137F, 19.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(66, 0)
						.addBox(-1.6569F, 11.0F, 4.0F, 3.3137F, 11.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(12, 51).addBox(-0.6569F, -8.0F, -5.0F, 1.3137F, 19.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(66, 12)
						.addBox(-1.6569F, 11.0F, -5.0F, 3.3137F, 11.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-1.6569F, -19.0F, -4.0F, 3.3137F, 43.0F, 8.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		octagon2.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		octagon3.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		octagon4.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		octagon.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
