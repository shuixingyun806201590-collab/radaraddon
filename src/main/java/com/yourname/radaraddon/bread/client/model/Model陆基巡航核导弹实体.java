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
public class Model陆基巡航核导弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_lu_ji_xun_hang_he_dao_dan_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model陆基巡航核导弹实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main",
				CubeListBuilder.create().texOffs(22, 0).addBox(-1.6568F, -27.0F, -4.0F, 3.3137F, 34.0F, 8.0F, new CubeDeformation(0.0F)).texOffs(22, 42).addBox(-4.0F, -27.0F, -1.6568F, 8.0F, 34.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(76, 72)
						.addBox(-1.65F, -31.525F, -1.7F, 3.3F, 7.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(80, 46).addBox(1.65F, -31.525F, -1.7F, 0.475F, 1.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(80, 50)
						.addBox(-2.125F, -31.525F, -1.7F, 0.475F, 1.025F, 3.35F, new CubeDeformation(0.0F)).texOffs(80, 55).addBox(-1.6931F, -31.527F, 1.6499F, 3.35F, 1.025F, 0.475F, new CubeDeformation(0.0F)).texOffs(80, 54)
						.addBox(-1.6568F, -31.527F, -2.1248F, 3.35F, 1.025F, 0.475F, new CubeDeformation(0.0F)).texOffs(80, 12).addBox(-1.575F, -31.9F, -1.575F, 3.15F, 0.5F, 3.15F, new CubeDeformation(0.0F)).texOffs(72, 40)
						.addBox(-1.6568F, -8.0F, -5.0F, 3.3137F, 15.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(76, 56).addBox(-1.6568F, -8.0F, 4.0F, 3.3137F, 15.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(72, 4)
						.addBox(-5.0F, -8.0F, -1.6568F, 1.0F, 15.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(72, 22).addBox(4.0F, -8.0F, -1.6568F, 1.0F, 15.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(44, 0)
						.addBox(-2.0711F, 7.0F, -5.0F, 4.1421F, 9.0F, 10.0F, new CubeDeformation(0.0F)).texOffs(44, 38).addBox(-5.0F, 7.0F, -2.0711F, 10.0F, 9.0F, 4.1421F, new CubeDeformation(0.0F)).texOffs(44, 64)
						.addBox(5.0F, -5.0F, 0.6569F, 15.0F, 2.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(72, 2).addBox(5.0F, -6.0F, 0.6569F, 13.0F, 1.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(44, 66)
						.addBox(-20.0F, -5.0F, 0.6569F, 15.0F, 2.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(72, 3).addBox(-18.0F, -6.0F, 0.6569F, 13.0F, 1.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(72, 0)
						.addBox(5.0F, -3.0F, 0.6569F, 14.0F, 1.0F, 0.0F, new CubeDeformation(0.0F)).texOffs(72, 1).addBox(-19.0F, -3.0F, 0.6569F, 14.0F, 1.0F, 0.0F, new CubeDeformation(0.0F)),
				PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition octagon_r1 = bb_main.addOrReplaceChild("octagon_r1",
				CubeListBuilder.create().texOffs(80, 42).addBox(5.0F, 29.0F, 0.0432F, 4.0F, 4.0F, 0.0137F, new CubeDeformation(0.0F)).texOffs(82, 82).addBox(5.0F, 25.0F, 0.0432F, 3.0F, 4.0F, 0.0137F, new CubeDeformation(0.0F)).texOffs(84, 61)
						.addBox(5.0F, 22.0F, 0.0432F, 2.0F, 3.0F, 0.0137F, new CubeDeformation(0.0F)).texOffs(80, 16).addBox(-0.0568F, 29.0F, 5.0F, 0.0137F, 4.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(80, 31)
						.addBox(-0.0568F, 25.0F, 5.0F, 0.0137F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(84, 56).addBox(-0.0568F, 22.0F, 5.0F, 0.0137F, 3.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(80, 24)
						.addBox(-0.0568F, 25.0F, -8.0F, 0.0137F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(72, 56).addBox(-0.0568F, 22.0F, -7.0F, 0.0137F, 3.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(72, 61)
						.addBox(-7.0F, 22.0F, 0.0432F, 2.0F, 3.0F, 0.0137F, new CubeDeformation(0.0F)).texOffs(76, 82).addBox(-8.0F, 25.0F, 0.0432F, 3.0F, 4.0F, 0.0137F, new CubeDeformation(0.0F)).texOffs(36, 79)
						.addBox(-0.0568F, 29.0F, -9.0F, 0.0137F, 4.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(80, 38).addBox(-9.0F, 29.0F, 0.0432F, 4.0F, 4.0F, 0.0137F, new CubeDeformation(0.0F)).texOffs(68, 68)
						.addBox(-1.6568F, 4.0F, 4.0F, 3.3137F, 20.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(60, 68).addBox(-1.6568F, 4.0F, -5.0F, 3.3137F, 20.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(52, 68)
						.addBox(4.0F, 4.0F, -1.6568F, 1.0F, 20.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(44, 68).addBox(-5.0F, 4.0F, -1.6568F, 1.0F, 20.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(0, 42)
						.addBox(-4.0F, -10.0F, -1.6568F, 8.0F, 34.0F, 3.3137F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-1.6568F, -10.0F, -4.0F, 3.3137F, 34.0F, 8.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -17.0F, 0.0F, 0.0F, -0.7854F, 0.0F));
		PartDefinition octagon_r2 = bb_main.addOrReplaceChild("octagon_r2",
				CubeListBuilder.create().texOffs(44, 51).addBox(-5.0F, -1.0F, -2.0711F, 10.0F, 9.0F, 4.1421F, new CubeDeformation(0.0F)).texOffs(44, 19).addBox(-2.0711F, -1.0F, -5.0F, 4.1421F, 9.0F, 10.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 8.0F, 0.0F, 0.0F, 0.7854F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(12, 79).addBox(-1.5F, -3.8F, -1.675F, 3.0F, 4.9F, 3.35F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-2.1932F, -27.4422F, -0.0181F, 0.0F, 0.0F, 0.3927F));
		PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 79).addBox(-1.5F, -3.8F, -1.675F, 3.0F, 4.9F, 3.35F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(2.1932F, -27.4422F, -0.0181F, 0.0F, 0.0F, -0.3927F));
		PartDefinition cube_r3 = bb_main.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(24, 79).addBox(-1.675F, -3.8F, -1.5F, 3.35F, 4.9F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0181F, -27.4422F, -2.1932F, -0.3927F, 0.0F, 0.0F));
		PartDefinition cube_r4 = bb_main.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(80, 4).addBox(-1.675F, -3.5F, -1.5F, 3.35F, 4.9F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0181F, -27.7194F, 2.0784F, 0.3927F, 0.0F, 0.0F));
		return LayerDefinition.create(meshdefinition, 128, 128);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
