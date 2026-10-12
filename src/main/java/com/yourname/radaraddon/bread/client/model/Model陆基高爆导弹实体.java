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

// Made with Blockbench 5.0.7
// Exported for Minecraft version 1.17 or later with Mojang mappings
// Paste this class into your mod and generate all required imports
public class Model陆基高爆导弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_lu_ji_gao_bao_dao_dan_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model陆基高爆导弹实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main",
				CubeListBuilder.create().texOffs(0, 51).addBox(-1.65F, -31.525F, -1.7F, 3.3F, 7.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(0, 61).addBox(-1.575F, -31.9F, -1.575F, 3.15F, 0.5F, 3.15F, new CubeDeformation(0.0F)).texOffs(22, 0)
						.addBox(-1.6569F, -27.0F, -4.0F, 3.3137F, 43.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(44, 46).addBox(-4.0F, -27.0F, -1.6569F, 8.0F, 43.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(66, 14)
						.addBox(1.65F, -31.525F, -1.7F, 0.475F, 1.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(66, 18).addBox(-2.125F, -31.525F, -1.7F, 0.475F, 1.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(30, 67)
						.addBox(-1.6931F, -31.527F, 1.6499F, 3.35F, 1.025F, 0.475F, new CubeDeformation(0.0F)).texOffs(24, 67).addBox(-1.6569F, -31.527F, -2.1249F, 3.35F, 1.025F, 0.475F, new CubeDeformation(0.0F)),
				PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(36, 59).addBox(0.0F, 20.825F, 4.0F, 0.0F, 4.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(66, 7).addBox(0.0F, 16.825F, 4.0F, 0.0F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(36, 51)
						.addBox(0.0F, 20.825F, -8.0F, 0.0F, 4.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(66, 0).addBox(0.0F, 16.825F, -7.0F, 0.0F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 54)
						.addBox(-8.0F, 20.825F, 0.0F, 4.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(18, 67).addBox(-7.0F, 16.825F, 0.0F, 3.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(66, 50)
						.addBox(4.0F, 20.825F, 0.0F, 4.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(12, 67).addBox(4.0F, 16.825F, 0.0F, 3.0F, 4.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(44, 0)
						.addBox(-4.0F, -18.175F, -1.6569F, 8.0F, 43.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-1.6569F, -18.175F, -4.0F, 3.3137F, 43.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(6, 65)
						.addBox(0.0F, 1.825F, 4.0F, 0.0F, 6.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 42).addBox(0.0F, -4.175F, 4.0F, 0.0F, 6.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 65)
						.addBox(0.0F, 1.825F, -7.0F, 0.0F, 6.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(66, 34).addBox(0.0F, -4.175F, -6.0F, 0.0F, 6.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(66, 28)
						.addBox(-7.0F, 1.825F, 0.0F, 3.0F, 6.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(66, 64).addBox(-6.0F, -4.175F, 0.0F, 2.0F, 6.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(66, 58)
						.addBox(4.0F, -4.175F, 0.0F, 2.0F, 6.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(66, 22).addBox(4.0F, 1.825F, 0.0F, 3.0F, 6.0F, 0.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -8.825F, 0.0F, 0.0F, -0.7854F, 0.0F));
		PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(24, 51).addBox(-10.6508F, -20.1608F, -1.6932F, 3.0F, 4.9F, 3.35F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -8.825F, 0.0F, 0.0F, 0.0F, 0.3927F));
		PartDefinition cube_r3 = bb_main.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(12, 51).addBox(7.6508F, -20.1608F, -1.6932F, 3.0F, 4.9F, 3.35F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -8.825F, 0.0F, 0.0F, 0.0F, -0.3927F));
		PartDefinition cube_r4 = bb_main.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(24, 59).addBox(-1.6569F, -20.1608F, -10.6508F, 3.35F, 4.9F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -8.825F, 0.0F, -0.3927F, 0.0F, 0.0F));
		PartDefinition cube_r5 = bb_main.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(12, 59).addBox(-1.6931F, -20.1608F, 7.6508F, 3.35F, 4.9F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -8.825F, 0.0F, 0.3927F, 0.0F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
