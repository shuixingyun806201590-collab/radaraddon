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
public class Model高爆火箭弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_gao_bao_huo_jian_dan_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model高爆火箭弹实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition octagon_r1 = bb_main.addOrReplaceChild("octagon_r1",
				CubeListBuilder.create().texOffs(90, 81).addBox(-1.9858F, -0.8142F, 22.825F, 0.3F, 1.6569F, 1.0F, new CubeDeformation(0.0F)).texOffs(90, 75).addBox(1.7142F, -0.8142F, 22.825F, 0.3F, 1.6569F, 1.0F, new CubeDeformation(0.0F))
						.texOffs(90, 69).addBox(-0.8142F, -1.9858F, 22.825F, 1.6569F, 0.3F, 1.0F, new CubeDeformation(0.0F)).texOffs(90, 71).addBox(-0.8142F, 1.7142F, 22.825F, 1.6569F, 0.3F, 1.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0201F, -8.0F, 0.175F, -1.5708F, -0.7854F, 0.0F));
		PartDefinition octagon_r2 = bb_main.addOrReplaceChild("octagon_r2",
				CubeListBuilder.create().texOffs(90, 78).addBox(-1.9799F, -0.8284F, 22.825F, 0.3F, 1.6569F, 1.0F, new CubeDeformation(0.0F)).texOffs(90, 72).addBox(1.7201F, -0.8284F, 22.825F, 0.3F, 1.6569F, 1.0F, new CubeDeformation(0.0F))
						.texOffs(90, 68).addBox(-0.8083F, -2.0F, 22.825F, 1.6569F, 0.3F, 1.0F, new CubeDeformation(0.0F)).texOffs(90, 70).addBox(-0.8083F, 1.7F, 22.825F, 1.6569F, 0.3F, 1.0F, new CubeDeformation(0.0F)).texOffs(90, 6)
						.addBox(-0.7799F, -0.8284F, -21.175F, 1.6F, 1.6569F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 43).addBox(-1.9799F, -0.8284F, -18.175F, 4.0F, 1.6569F, 41.0F, new CubeDeformation(0.0F)).texOffs(86, 86)
						.addBox(-0.8083F, -2.0F, -18.175F, 1.6569F, 4.0F, 41.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0201F, -8.0F, 0.175F, -1.5708F, 0.0F, 0.0F));
		PartDefinition octagon_r3 = bb_main.addOrReplaceChild("octagon_r3",
				CubeListBuilder.create().texOffs(90, 43).addBox(2.0142F, 0.0142F, 18.825F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 55).addBox(2.0142F, 0.0142F, 16.825F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 53)
						.addBox(-2.9858F, 0.0142F, 16.825F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 41).addBox(-3.9858F, 0.0142F, 18.825F, 2.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 63)
						.addBox(-0.0142F, -3.0142F, 16.825F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 49).addBox(-0.0142F, -4.0142F, 18.825F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 60)
						.addBox(-0.0142F, 1.9858F, 16.825F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 45).addBox(-0.0142F, 1.9858F, 18.825F, 0.0F, 2.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(90, 3)
						.addBox(2.0142F, 0.0142F, 20.825F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(90, 0).addBox(-4.9858F, 0.0142F, 20.825F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(90, 35)
						.addBox(-0.0142F, 1.9858F, 20.825F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(90, 29).addBox(-0.0142F, -5.0142F, 20.825F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-1.9858F, -0.8426F, -18.175F, 4.0F, 1.6569F, 41.0F, new CubeDeformation(0.0F)).texOffs(0, 86).addBox(-0.8142F, -2.0142F, -18.175F, 1.6569F, 4.0F, 41.0F, new CubeDeformation(0.0F)).texOffs(90, 57)
						.addBox(-0.3941F, -0.4142F, -24.175F, 0.8167F, 0.8F, 1.7F, new CubeDeformation(0.0F)).texOffs(90, 66).addBox(-0.4941F, -0.5142F, -22.475F, 1.0167F, 1.0F, 1.3F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0201F, -8.0F, 0.175F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition octagon_r4 = bb_main.addOrReplaceChild("octagon_r4", CubeListBuilder.create().texOffs(90, 15).addBox(-0.8083F, 7.703F, -19.0761F, 1.6569F, 1.1F, 3.05F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0201F, -8.0F, 0.175F, -1.9635F, 0.0F, 0.0F));
		PartDefinition octagon_r5 = bb_main.addOrReplaceChild("octagon_r5", CubeListBuilder.create().texOffs(90, 11).addBox(-0.8083F, -8.803F, -19.0761F, 1.6569F, 1.1F, 3.05F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0201F, -8.0F, 0.175F, -1.1781F, 0.0F, 0.0F));
		PartDefinition octagon_r6 = bb_main.addOrReplaceChild("octagon_r6", CubeListBuilder.create().texOffs(90, 19).addBox(-8.7845F, -0.8284F, -19.0838F, 1.1F, 1.6569F, 3.05F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0201F, -8.0F, 0.175F, -1.5708F, 0.0F, 0.3927F));
		PartDefinition octagon_r7 = bb_main.addOrReplaceChild("octagon_r7", CubeListBuilder.create().texOffs(90, 24).addBox(7.7216F, -0.8284F, -19.0685F, 1.1F, 1.6569F, 3.05F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0201F, -8.0F, 0.175F, -1.5708F, 0.0F, -0.3927F));
		return LayerDefinition.create(meshdefinition, 256, 256);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
