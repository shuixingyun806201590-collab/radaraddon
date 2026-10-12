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
public class Model复合制导炸弹_Converted<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_fu_he_zhi_dao_zha_dan_converted"), "main");
	public final ModelPart bone;

	public Model复合制导炸弹_Converted(ModelPart root) {
		this.bone = root.getChild("bone");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bone = partdefinition.addOrReplaceChild("bone", CubeListBuilder.create(), PartPose.offset(8.0F, 24.0F, -8.0F));
		PartDefinition cube_r1 = bone.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(54, 38).addBox(-1.0F, -1.0F, -22.875F, 2.0F, 2.0F, 0.5F, new CubeDeformation(0.0F)).texOffs(50, 0).addBox(0.0F, -9.5F, 20.125F, 0.0F, 7.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(0, 46)
						.addBox(-9.5F, 0.0F, 20.125F, 7.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(0, 41).addBox(2.5F, 0.0F, 20.125F, 7.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(50, 15)
						.addBox(2.5F, 0.0F, 17.125F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(50, 12).addBox(-7.5F, 0.0F, 17.125F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 51)
						.addBox(0.0F, -7.5F, 17.125F, 0.0F, 5.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(24, 41).addBox(0.0F, 2.5F, 17.125F, 0.0F, 5.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(54, 44)
						.addBox(0.0F, -3.0F, -19.875F, 0.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(30, 47).addBox(0.0F, 2.0F, -19.875F, 0.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(54, 41)
						.addBox(2.0F, 0.0F, -18.875F, 2.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(54, 43).addBox(2.0F, 0.0F, -19.875F, 1.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(54, 42)
						.addBox(-3.0F, 0.0F, -19.875F, 1.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(50, 24).addBox(-4.0F, 0.0F, -18.875F, 2.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(6, 53)
						.addBox(-5.0F, 0.0F, -17.875F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(6, 51).addBox(2.0F, 0.0F, -17.875F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(30, 44)
						.addBox(0.0F, -4.0F, -18.875F, 0.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(30, 41).addBox(0.0F, 2.0F, -18.875F, 0.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(20, 51)
						.addBox(0.0F, -5.0F, -17.875F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(16, 51).addBox(0.0F, 2.0F, -17.875F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(40, 49)
						.addBox(0.0F, 2.5F, 20.125F, 0.0F, 7.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(0, 25).addBox(-2.5F, -2.5F, 14.125F, 5.0F, 5.0F, 11.0F, new CubeDeformation(0.0F)).texOffs(50, 49)
						.addBox(-1.5F, -1.5F, -22.375F, 3.0F, 3.0F, 2.5F, new CubeDeformation(0.0F)).texOffs(32, 38).addBox(-2.0F, -2.0F, -19.875F, 4.0F, 4.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(50, 18)
						.addBox(-2.5F, -2.5F, -13.875F, 5.0F, 5.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(32, 25).addBox(-3.0F, -3.0F, -12.875F, 6.0F, 6.0F, 7.0F, new CubeDeformation(0.0F)).texOffs(24, 49)
						.addBox(-3.2F, -3.2F, 12.125F, 6.3F, 6.4F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-3.5F, -3.5F, -5.875F, 7.0F, 7.0F, 18.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -9.2929F, 6.875F, -1.5708F, 0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bone.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
