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
public class Model反导导弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_fan_dao_dao_dan_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model反导导弹实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(54, 12).addBox(-4.2F, 0.0F, -13.25F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(32, 43).addBox(-3.2F, 0.0F, -14.25F, 1.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(12, 54)
						.addBox(2.2F, 0.0F, -13.25F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(32, 42).addBox(2.2F, 0.0F, -14.25F, 1.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, -7.3636F, 0.25F, -1.5708F, -0.7854F, 0.0F));
		PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(32, 41).addBox(2.3F, 0.1F, -14.25F, 1.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(54, 10).addBox(2.3F, 0.1F, -13.25F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(32, 40)
						.addBox(-3.3F, 0.1F, -14.25F, 1.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(54, 14).addBox(-4.3F, 0.1F, -13.25F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(42, 0)
						.addBox(2.5F, 0.1F, 18.75F, 4.0F, 0.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(0, 46).addBox(2.5F, 0.1F, 13.75F, 3.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(0, 51)
						.addBox(2.5F, 0.1F, 9.75F, 2.0F, 0.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(0, 40).addBox(-6.5F, 0.1F, 18.75F, 4.0F, 0.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(42, 16)
						.addBox(-5.5F, 0.1F, 13.75F, 3.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(16, 50).addBox(-4.5F, 0.1F, 9.75F, 2.0F, 0.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(52, 46)
						.addBox(0.0F, 2.4F, 9.75F, 0.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(32, 46).addBox(0.0F, 2.4F, 13.75F, 0.0F, 3.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(20, 40)
						.addBox(0.0F, 2.4F, 18.75F, 0.0F, 4.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(52, 52).addBox(0.0F, -4.6F, 9.75F, 0.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(42, 46)
						.addBox(0.0F, -5.6F, 13.75F, 0.0F, 3.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(42, 6).addBox(0.0F, -6.6F, 18.75F, 0.0F, 4.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(54, 6)
						.addBox(-1.5F, -1.4F, -22.25F, 3.0F, 3.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-2.7F, -2.6F, 8.75F, 5.4F, 5.4F, 16.0F, new CubeDeformation(0.0F)).texOffs(38, 35)
						.addBox(-2.0F, -1.9F, -21.25F, 4.0F, 4.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(38, 21).addBox(-2.3F, -2.2F, -14.25F, 4.6F, 4.6F, 9.0F, new CubeDeformation(0.0F)).texOffs(0, 21)
						.addBox(-2.5F, -2.4F, -5.25F, 5.0F, 5.0F, 14.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0707F, -7.3636F, 0.25F, -1.5708F, 0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
