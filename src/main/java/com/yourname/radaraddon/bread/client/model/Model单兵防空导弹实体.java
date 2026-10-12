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
public class Model单兵防空导弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_dan_bing_fang_kong_dao_dan_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model单兵防空导弹实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(14, 38).addBox(0.0F, 2.1F, -8.25F, 0.0F, 2.4F, 1.0F, new CubeDeformation(0.0F)).texOffs(38, 24).addBox(0.0F, -4.5F, -8.25F, 0.0F, 2.4F, 1.0F, new CubeDeformation(0.0F)).texOffs(22, 38)
						.addBox(-4.5F, 0.0F, -8.25F, 2.4F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(8, 38).addBox(2.1F, 0.0F, -8.25F, 2.4F, 0.0F, 1.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -11.2929F, -0.75F, -1.5708F, 0.0F, 0.0F));
		PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(38, 27).addBox(1.2F, 0.0F, 13.75F, 1.0F, 0.0F, 0.5F, new CubeDeformation(0.0F)).texOffs(28, 38).addBox(-2.2F, 0.0F, 13.75F, 1.0F, 0.0F, 0.5F, new CubeDeformation(0.0F)).texOffs(38, 28)
						.addBox(0.0F, 1.2F, 13.75F, 0.0F, 1.0F, 0.5F, new CubeDeformation(0.0F)).texOffs(22, 36).addBox(0.0F, -2.2F, 13.75F, 0.0F, 1.0F, 0.5F, new CubeDeformation(0.0F)).texOffs(8, 36)
						.addBox(1.2F, 0.0F, 14.25F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 36).addBox(-3.2F, 0.0F, 14.25F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(4, 38)
						.addBox(0.0F, 1.2F, 14.25F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 38).addBox(0.0F, -3.2F, 14.25F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(24, 31)
						.addBox(-1.3F, -1.3F, 16.75F, 2.6F, 2.6F, 4.0F, new CubeDeformation(0.0F)).texOffs(24, 24).addBox(-1.2F, -1.2F, 11.75F, 2.4F, 2.4F, 5.0F, new CubeDeformation(0.0F)).texOffs(16, 36)
						.addBox(-1.1F, -1.1F, -19.25F, 2.2F, 2.2F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 24).addBox(-1.3F, -1.3F, -18.25F, 2.6F, 2.6F, 9.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-1.5F, -1.5F, -9.25F, 3.0F, 3.0F, 21.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -11.2929F, -0.75F, -1.5708F, 0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 64, 64);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
