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
public class Model迫击炮弹燃烧实体<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_po_ji_pao_dan_ran_shao_shi_ti"), "main");
	public final ModelPart bb_main;

	public Model迫击炮弹燃烧实体(ModelPart root) {
		this.bb_main = root.getChild("bb_main");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(20, 0).addBox(1.0152F, 0.0F, 6.5F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 20).addBox(-2.0152F, 0.0F, 6.5F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(10, 21)
						.addBox(0.0F, 1.0152F, 6.5F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(6, 21).addBox(0.0F, -2.0152F, 6.5F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(0, 17)
						.addBox(-1.0007F, -1.0007F, -8.0F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).texOffs(14, 10).addBox(-1.0007F, -1.0007F, 4.5F, 2.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(0, 10)
						.addBox(-1.5007F, -1.5007F, 0.5F, 3.0F, 3.0F, 4.0F, new CubeDeformation(0.0F)).texOffs(14, 16).addBox(-1.7007F, -1.7007F, -7.0F, 3.4F, 3.4F, 1.5F, new CubeDeformation(0.0F)).texOffs(0, 0)
						.addBox(-2.0007F, -2.0007F, -5.5F, 4.0F, 4.0F, 6.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0007F, -8.9993F, -0.5F, 0.0F, 1.5708F, 1.5708F));
		PartDefinition cube_r2 = bb_main.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(20, 5).addBox(0.0F, -2.4142F, 6.5F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(6, 19).addBox(1.4152F, 0.0F, 6.5F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(6, 17)
						.addBox(-2.4152F, 0.0F, 6.5F, 1.0F, 0.0F, 2.0F, new CubeDeformation(0.0F)).texOffs(20, 2).addBox(0.0F, 1.4142F, 6.5F, 0.0F, 1.0F, 2.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0007F, -8.9993F, -0.5F, 1.5708F, 0.7854F, -3.1416F));
		return LayerDefinition.create(meshdefinition, 32, 32);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
