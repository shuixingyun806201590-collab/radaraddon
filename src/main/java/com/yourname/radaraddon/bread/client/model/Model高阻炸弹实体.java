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

// Made with Blockbench 4.12.5
// Exported for Minecraft version 1.17 or later with Mojang mappings
// Paste this class into your mod and generate all required imports
public class Model高阻炸弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_gao_zu_zha_dan_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model高阻炸弹实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(0, 56).addBox(-0.5F, -2.8835F, -8.2414F, 1.0F, 1.0F, 9.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 13.836F, -0.1957F, 0.5672F, -0.7854F, 0.0F));
		PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(52, 54).addBox(-0.5F, -2.8835F, -0.7586F, 1.0F, 1.0F, 9.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 13.836F, -0.1957F, -0.5672F, -0.7854F, 0.0F));
		PartDefinition cube_r3 = bb_main.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(32, 54).addBox(-0.5F, -2.8835F, -0.7586F, 1.0F, 1.0F, 9.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 13.836F, -0.1957F, -0.5672F, 0.7854F, 0.0F));
		PartDefinition cube_r4 = bb_main.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(52, 14).addBox(-0.5F, -2.8835F, -8.2414F, 1.0F, 1.0F, 9.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 13.836F, -0.1957F, 0.5672F, 0.7854F, 0.0F));
		PartDefinition cube_r5 = bb_main.addOrReplaceChild("cube_r5",
				CubeListBuilder.create().texOffs(74, 77).addBox(0.1F, -3.0F, -15.5F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(72, 48).addBox(-0.5F, 1.0F, -14.5F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(0, 73)
						.addBox(0.1F, -1.0F, -12.5F, 0.0F, 1.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(18, 74).addBox(0.1F, -2.9F, -7.5F, 0.0F, 3.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(16, 81)
						.addBox(0.1F, -1.9F, -3.5F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(52, 0).addBox(-1.5F, 0.0F, -15.5F, 3.0F, 1.0F, 13.0F, new CubeDeformation(0.0F)).texOffs(64, 40)
						.addBox(-1.5F, 1.0F, -8.5F, 3.0F, 1.0F, 7.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 17.8321F, -0.1957F, 0.0F, -0.7854F, -3.1416F));
		PartDefinition cube_r6 = bb_main.addOrReplaceChild("cube_r6",
				CubeListBuilder.create().texOffs(40, 72).addBox(-0.5F, -2.0F, -14.5F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(0, 42).addBox(-1.5F, -1.0F, -15.5F, 3.0F, 1.0F, 13.0F, new CubeDeformation(0.0F)).texOffs(64, 72)
						.addBox(0.1F, -0.2F, -12.5F, 0.0F, 1.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(34, 74).addBox(0.1F, -0.2F, -15.5F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(76, 61)
						.addBox(0.1F, -0.3F, -7.5F, 0.0F, 3.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(40, 64).addBox(-1.5F, -2.0F, -8.5F, 3.0F, 1.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(24, 81)
						.addBox(0.1F, -0.3F, -3.5F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 17.8321F, -0.1957F, -3.1416F, -0.7854F, 3.1416F));
		PartDefinition cube_r7 = bb_main.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(20, 56).addBox(-2.6F, -2.7F, 23.125F, 5.0F, 5.0F, 1.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.2828F, -6.2929F, -0.2664F, -1.5708F, -0.7854F, 0.0F));
		PartDefinition cube_r8 = bb_main.addOrReplaceChild("cube_r8",
				CubeListBuilder.create().texOffs(72, 14).addBox(-0.5F, -2.0F, -14.5F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(64, 32).addBox(-1.5F, -2.0F, -8.5F, 3.0F, 1.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(64, 48)
						.addBox(0.1F, -0.2F, -15.5F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(32, 26).addBox(-1.5F, -1.0F, -15.5F, 3.0F, 1.0F, 13.0F, new CubeDeformation(0.0F)).texOffs(20, 81)
						.addBox(0.1F, -0.3F, -3.5F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(26, 74).addBox(0.1F, -0.3F, -7.5F, 0.0F, 3.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(72, 55)
						.addBox(0.1F, -0.2F, -12.5F, 0.0F, 1.0F, 5.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 17.8321F, -0.1957F, 0.0F, -0.7854F, 0.0F));
		PartDefinition cube_r9 = bb_main.addOrReplaceChild("cube_r9",
				CubeListBuilder.create().texOffs(0, 66).addBox(-0.5F, 1.0F, -14.5F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(64, 24).addBox(-1.5F, 1.0F, -8.5F, 3.0F, 1.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(14, 66)
						.addBox(0.1F, -3.0F, -15.5F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(32, 40).addBox(-1.5F, 0.0F, -15.5F, 3.0F, 1.0F, 13.0F, new CubeDeformation(0.0F)).texOffs(80, 77)
						.addBox(0.1F, -1.9F, -3.5F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(10, 73).addBox(0.1F, -2.9F, -7.5F, 0.0F, 3.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(54, 72)
						.addBox(0.1F, -1.0F, -12.5F, 0.0F, 1.0F, 5.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, 17.8321F, -0.1957F, 3.1416F, -0.7854F, 0.0F));
		PartDefinition cube_r10 = bb_main.addOrReplaceChild("cube_r10",
				CubeListBuilder.create().texOffs(72, 61).addBox(-0.7F, -0.7F, -23.375F, 1.4F, 1.4F, 0.5F, new CubeDeformation(0.0F)).texOffs(34, 80).addBox(-0.5F, -0.5F, -23.875F, 1.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(74, 72)
						.addBox(-1.5F, -1.5F, -21.875F, 3.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(60, 64).addBox(-2.0F, -2.0F, -19.875F, 4.0F, 4.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(20, 64)
						.addBox(-2.4F, -2.4F, -15.875F, 4.8F, 4.8F, 5.0F, new CubeDeformation(0.0F)).texOffs(0, 26).addBox(-1.5F, -1.4F, 10.125F, 3.0F, 3.0F, 13.0F, new CubeDeformation(0.0F)).texOffs(6, 80)
						.addBox(0.0F, 2.4F, 2.125F, 0.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(40, 79).addBox(0.0F, 2.4F, 5.125F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(46, 79)
						.addBox(0.0F, -3.4F, 2.125F, 0.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 79).addBox(0.0F, -4.4F, 5.125F, 0.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(20, 62)
						.addBox(2.4F, 0.0F, 8.125F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(62, 78).addBox(2.4F, 0.0F, 2.125F, 1.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(76, 68)
						.addBox(2.4F, 0.0F, 5.125F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(54, 78).addBox(-3.4F, 0.0F, 2.125F, 1.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(72, 21)
						.addBox(-4.4F, 0.0F, 5.125F, 2.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(52, 24).addBox(-5.4F, 0.0F, 8.125F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(12, 80)
						.addBox(0.0F, 2.4F, 8.125F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(70, 78).addBox(0.0F, -5.4F, 8.125F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-2.5F, -2.5F, -10.875F, 5.0F, 5.0F, 21.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -6.2929F, -0.125F, -1.5708F, -0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
