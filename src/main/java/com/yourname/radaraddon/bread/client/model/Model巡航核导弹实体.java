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
public class Model巡航核导弹实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_xun_hang_he_dao_dan_shi_ti"), "main");
	public final ModelPart nuclear_cruise_missile;

	public Model巡航核导弹实体(ModelPart root) {
		this.nuclear_cruise_missile = root.getChild("nuclear_cruise_missile");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition nuclear_cruise_missile = partdefinition.addOrReplaceChild("nuclear_cruise_missile", CubeListBuilder.create(), PartPose.offset(-0.2597F, 11.7895F, 0.3462F));
		PartDefinition cube_r1 = nuclear_cruise_missile
				.addOrReplaceChild(
						"cube_r1", CubeListBuilder.create().texOffs(148, 76).addBox(5.431F, 3.2105F, 0.1662F, 14.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(148, 75)
								.addBox(4.431F, 3.2105F, -2.8338F, 14.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(128, 135).addBox(5.431F, 3.2105F, -1.8338F, 15.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)),
						PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.309F, 1.5708F));
		PartDefinition cube_r2 = nuclear_cruise_missile
				.addOrReplaceChild(
						"cube_r2", CubeListBuilder.create().texOffs(148, 74).addBox(-19.0271F, 3.2105F, -2.4752F, 15.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(148, 73)
								.addBox(-20.0271F, 3.2105F, 0.5248F, 15.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(128, 133).addBox(-21.0271F, 3.2105F, -1.4752F, 16.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)),
						PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 3.1416F, 1.309F, -1.5708F));
		PartDefinition cube_r3 = nuclear_cruise_missile.addOrReplaceChild("cube_r3",
				CubeListBuilder.create().texOffs(142, 148).addBox(-6.4101F, 0.6686F, 9.6538F, 2.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(148, 91).addBox(-7.4101F, 0.6686F, 14.6538F, 3.0F, 0.0F, 5.0F, new CubeDeformation(0.0F))
						.texOffs(70, 133).addBox(-4.4101F, -1.4624F, 5.6538F, 0.5F, 4.256F, 14.0F, new CubeDeformation(0.0F)).texOffs(120, 150).addBox(-3.9101F, -1.4624F, 19.6538F, 2.1F, 4.256F, 1.0F, new CubeDeformation(0.0F)).texOffs(88, 0)
						.addBox(-3.9101F, -1.4624F, -14.3462F, 2.1F, 4.256F, 34.0F, new CubeDeformation(0.0F)).texOffs(66, 145).addBox(4.9894F, -1.4488F, 19.6538F, 1.0F, 1.414F, 1.0F, new CubeDeformation(0.0F)).texOffs(84, 38)
						.addBox(4.9894F, -1.4488F, -14.3462F, 1.0F, 1.414F, 34.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 1.5708F, 0.7854F, 3.1416F));
		PartDefinition cube_r4 = nuclear_cruise_missile.addOrReplaceChild("cube_r4",
				CubeListBuilder.create().texOffs(128, 148).addBox(4.7774F, 1.03F, 9.6538F, 2.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(148, 86).addBox(4.7774F, 1.03F, 14.6538F, 3.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)).texOffs(99, 132)
						.addBox(4.2774F, -1.095F, 5.6538F, 0.5F, 4.256F, 14.0F, new CubeDeformation(0.0F)).texOffs(114, 150).addBox(2.1774F, -1.095F, 19.6538F, 2.1F, 4.256F, 1.0F, new CubeDeformation(0.0F)).texOffs(76, 73)
						.addBox(2.1774F, -1.095F, -14.3462F, 2.1F, 4.256F, 34.0F, new CubeDeformation(0.0F)).texOffs(66, 147).addBox(-5.6221F, -1.0815F, 19.6538F, 1.0F, 1.414F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 110)
						.addBox(-5.6221F, -1.0815F, -14.3462F, 1.0F, 1.414F, 34.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition cube_r5 = nuclear_cruise_missile.addOrReplaceChild("cube_r5",
				CubeListBuilder.create().texOffs(148, 108).addBox(-1.7403F, -3.7895F, 19.6538F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 73).addBox(-1.7403F, -3.7895F, -14.3462F, 4.0F, 3.0F, 34.0F, new CubeDeformation(0.0F))
						.texOffs(148, 77).addBox(-1.7403F, 3.2105F, -19.1462F, 4.0F, 1.0F, 4.8F, new CubeDeformation(0.0F)).texOffs(0, 145).addBox(-1.7403F, -0.7895F, -21.5462F, 4.0F, 4.0F, 7.2F, new CubeDeformation(0.0F)).texOffs(148, 83)
						.addBox(-3.7403F, 2.2105F, 19.6538F, 8.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 38).addBox(-3.7403F, 3.2105F, -14.3462F, 8.0F, 1.0F, 34.0F, new CubeDeformation(0.0F)).texOffs(112, 111)
						.addBox(-5.2403F, 1.2105F, -7.3462F, 0.5F, 2.0F, 20.0F, new CubeDeformation(0.0F)).texOffs(70, 111).addBox(5.2597F, 1.2105F, -7.3462F, 0.5F, 2.0F, 20.0F, new CubeDeformation(0.0F)).texOffs(72, 151)
						.addBox(-4.7403F, -0.7895F, 19.6538F, 2.0F, 4.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(66, 151).addBox(3.2597F, -0.7895F, 19.6538F, 2.0F, 4.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-4.7403F, -0.7895F, -14.3462F, 10.0F, 4.0F, 34.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.5708F, 1.5708F));
		PartDefinition cube_r6 = nuclear_cruise_missile.addOrReplaceChild("cube_r6",
				CubeListBuilder.create().texOffs(44, 145).addBox(-9.8695F, -0.7895F, -19.2401F, 3.0F, 4.0F, 7.8F, new CubeDeformation(0.0F)).texOffs(148, 102).addBox(-8.9347F, 3.2105F, -17.0228F, 1.9F, 1.0F, 5.2F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.1781F, 1.5708F));
		PartDefinition cube_r7 = nuclear_cruise_missile.addOrReplaceChild("cube_r7",
				CubeListBuilder.create().texOffs(22, 145).addBox(7.3494F, -0.7895F, -19.0413F, 3.0F, 4.0F, 7.8F, new CubeDeformation(0.0F)).texOffs(148, 96).addBox(7.5147F, 3.2105F, -16.824F, 1.9F, 1.0F, 5.2F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 3.1416F, 1.1781F, -1.5708F));
		PartDefinition cube_r8 = nuclear_cruise_missile.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(128, 137).addBox(-1.7403F, -8.9911F, -19.604F, 4.0F, 3.0F, 7.8F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.5708F, 1.1781F));
		PartDefinition cube_r9 = nuclear_cruise_missile.addOrReplaceChild("cube_r9", CubeListBuilder.create().texOffs(100, 150).addBox(-1.7403F, 10.2115F, -18.6775F, 4.0F, 1.0F, 2.6F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 1.5708F, 1.9635F));
		return LayerDefinition.create(meshdefinition, 256, 256);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		nuclear_cruise_missile.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
