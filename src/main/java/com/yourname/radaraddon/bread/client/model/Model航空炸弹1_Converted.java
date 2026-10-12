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
public class Model航空炸弹1_Converted<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_hang_kong_zha_dan_1_converted"), "main");
	public final ModelPart bone;

	public Model航空炸弹1_Converted(ModelPart root) {
		this.bone = root.getChild("bone");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bone = partdefinition.addOrReplaceChild("bone", CubeListBuilder.create(), PartPose.offset(8.0F, 24.0F, -8.0F));
		PartDefinition cube_r1 = bone.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(10, 60).addBox(-1.5F, -1.5F, -20.225F, 2.9F, 3.0F, 1.3F, new CubeDeformation(0.0F)).texOffs(20, 48).addBox(-2.5F, -2.5F, -18.925F, 4.9F, 5.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(20, 56)
						.addBox(-3.0F, -3.0F, 14.075F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(60, 38).addBox(-2.0F, -3.0F, 19.075F, 4.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(50, 55)
						.addBox(2.0F, -3.0F, 14.075F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(34, 62).addBox(-3.0F, -2.0F, 19.075F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(60, 40)
						.addBox(2.0F, -2.0F, 19.075F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(36, 55).addBox(-3.0F, 2.0F, 14.075F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(60, 36)
						.addBox(-2.0F, 2.0F, 19.075F, 4.0F, 1.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(50, 48).addBox(2.0F, 2.0F, 14.075F, 1.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)).texOffs(0, 60)
						.addBox(-2.0F, -2.0F, 16.075F, 4.0F, 4.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(36, 48).addBox(-2.5F, -2.5F, 14.075F, 5.0F, 5.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-3.0F, -3.0F, -15.925F, 6.0F, 6.0F, 30.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -20.0F, 6.925F, -1.5708F, 0.0F, 0.0F));
		PartDefinition cube_r2 = bone.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(0, 48).addBox(0.0F, 3.7426F, 11.075F, 0.0F, 3.0F, 9.0F, new CubeDeformation(0.0F)).texOffs(0, 36).addBox(0.0F, -6.7426F, 11.075F, 0.0F, 3.0F, 9.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -20.0F, 6.925F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition cube_r3 = bone.addOrReplaceChild("cube_r3",
				CubeListBuilder.create().texOffs(40, 36).addBox(0.0F, 3.7426F, 11.075F, 0.0F, 3.0F, 9.0F, new CubeDeformation(0.0F)).texOffs(20, 36).addBox(0.0F, -6.7426F, 11.075F, 0.0F, 3.0F, 9.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -20.0F, 6.925F, -1.5708F, -0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bone.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
