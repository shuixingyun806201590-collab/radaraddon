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
public class Model火箭弹_Converted<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_huo_jian_dan_converted"), "main");
	public final ModelPart bone;

	public Model火箭弹_Converted(ModelPart root) {
		this.bone = root.getChild("bone");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bone = partdefinition.addOrReplaceChild("bone", CubeListBuilder.create(), PartPose.offset(8.0F, 24.0F, -8.0F));
		PartDefinition cube_r1 = bone.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(0, 27).addBox(-0.4009F, -0.4009F, -14.875F, 0.8F, 0.8F, 4.0F, new CubeDeformation(0.0F)).texOffs(10, 27).addBox(-0.2009F, 0.5991F, 11.125F, 0.4F, 1.0F, 3.5F, new CubeDeformation(0.0F)).texOffs(16, 32)
						.addBox(-0.1009F, -1.3009F, -1.825F, 0.2F, 0.7F, 2.5F, new CubeDeformation(0.0F)).texOffs(8, 32).addBox(-0.1009F, 0.5991F, -1.825F, 0.2F, 0.7F, 2.5F, new CubeDeformation(0.0F)).texOffs(26, 27)
						.addBox(-0.2009F, -1.6009F, 11.125F, 0.4F, 1.0F, 3.5F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-0.6009F, -0.6009F, -10.875F, 1.2F, 1.2F, 25.5F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -14.6552F, 7.775F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition cube_r2 = bone.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(18, 27).addBox(-0.2134F, 0.5884F, 11.125F, 0.4F, 1.0F, 3.5F, new CubeDeformation(0.0F)).texOffs(0, 32).addBox(-0.2134F, -1.5866F, 11.125F, 0.4F, 1.0F, 3.5F, new CubeDeformation(0.0F)).texOffs(12, 32)
						.addBox(-0.1134F, 0.5884F, -1.825F, 0.2F, 0.7F, 2.5F, new CubeDeformation(0.0F)).texOffs(20, 32).addBox(-0.1134F, -1.2866F, -1.825F, 0.2F, 0.7F, 2.5F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-8.0F, -14.6552F, 7.775F, -1.5708F, -0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 64, 64);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bone.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
