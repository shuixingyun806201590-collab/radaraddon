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
public class Model反坦克导弹普通实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_fan_tan_ke_dao_dan_pu_tong_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model反坦克导弹普通实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(32, 40).addBox(2.0F, 0.0F, 17.75F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(16, 40).addBox(-7.0F, 0.0F, 17.75F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -7.5858F, -1.75F, -1.5708F, -0.7854F, 0.0F));
		PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(0, 40).addBox(-7.0F, 0.0F, 17.75F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 37).addBox(2.0F, 0.0F, 17.75F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(0, 23)
						.addBox(-2.2F, -2.2F, 11.75F, 4.4F, 4.4F, 10.0F, new CubeDeformation(0.0F)).texOffs(0, 43).addBox(-0.6F, -0.6F, -21.25F, 1.2F, 1.2F, 4.0F, new CubeDeformation(0.0F)).texOffs(28, 33)
						.addBox(-1.6F, -1.6F, -17.25F, 3.2F, 3.2F, 4.0F, new CubeDeformation(0.0F)).texOffs(28, 23).addBox(-1.8F, -1.8F, -13.25F, 3.6F, 3.6F, 6.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-2.0F, -2.0F, -7.25F, 4.0F, 4.0F, 19.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -7.5858F, -1.75F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition cube_r3 = bb_main.addOrReplaceChild("cube_r3",
				CubeListBuilder.create().texOffs(16, 43).addBox(0.0F, 2.0F, -3.25F, 0.0F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(10, 43).addBox(0.0F, -6.0F, -3.25F, 0.0F, 4.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(42, 36)
						.addBox(-6.0F, 0.0F, -3.25F, 4.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)).texOffs(42, 33).addBox(2.0F, 0.0F, -3.25F, 4.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, -7.5858F, -1.75F, -1.5708F, 0.0F, 0.0F));
		return LayerDefinition.create(meshdefinition, 64, 64);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
