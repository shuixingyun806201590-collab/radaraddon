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

/** Blockbench export: 反辐射导弹实体 */
public class ModelArmMissile<T extends Entity> extends EntityModel<T> {
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
			new ResourceLocation("radaraddon", "model_arm_missile"), "main");
	private final ModelPart ARM;

	public ModelArmMissile(ModelPart root) {
		this.ARM = root.getChild("ARM");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();

		PartDefinition ARM = partdefinition.addOrReplaceChild("ARM", CubeListBuilder.create().texOffs(0, 0).addBox(-1.0018F, -10.3558F, -18.0018F, 4.0F, 4.0F, 47.0F, new CubeDeformation(0.0F))
		.texOffs(158, 37).addBox(-0.5018F, -9.8558F, -19.0018F, 3.0F, 3.0F, 1.0F, new CubeDeformation(0.0F))
		.texOffs(0, 90).addBox(-2.0018F, -10.3558F, -9.0018F, 1.0F, 4.0F, 38.0F, new CubeDeformation(0.0F))
		.texOffs(78, 90).addBox(2.9982F, -10.3558F, -9.0018F, 1.0F, 4.0F, 38.0F, new CubeDeformation(0.0F))
		.texOffs(120, 42).addBox(-2.0018F, -9.8558F, -15.0018F, 1.0F, 3.0F, 6.0F, new CubeDeformation(0.0F))
		.texOffs(102, 37).addBox(-0.5018F, -6.3558F, -15.0018F, 3.0F, 1.0F, 6.0F, new CubeDeformation(0.0F))
		.texOffs(102, 44).addBox(-0.5018F, -11.3558F, -15.0018F, 3.0F, 1.0F, 6.0F, new CubeDeformation(0.0F))
		.texOffs(134, 42).addBox(2.9982F, -9.8558F, -15.0018F, 1.0F, 3.0F, 6.0F, new CubeDeformation(0.0F))
		.texOffs(0, 51).addBox(-1.0018F, -11.3558F, -9.0018F, 4.0F, 1.0F, 38.0F, new CubeDeformation(0.0F))
		.texOffs(84, 51).addBox(-1.0018F, -6.3558F, -9.0018F, 4.0F, 1.0F, 38.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-0.9982F, -4.9982F, -8.3558F, -1.5708F, 0.0F, 0.0F));

		PartDefinition cube_r1 = ARM.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(156, 103).addBox(-2.0F, 1.3145F, -0.7484F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.4982F, -8.3558F, -16.1963F, -0.3927F, 0.0F, 0.0F));

		PartDefinition cube_r2 = ARM.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(156, 124).addBox(1.3145F, -1.0F, -0.7484F, 1.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.9982F, -8.8558F, -16.1963F, 0.0F, 0.3927F, 0.0F));

		PartDefinition cube_r3 = ARM.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(156, 118).addBox(1.3145F, -1.0F, -0.7484F, 1.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-2.3546F, -8.8558F, -17.5851F, 0.0F, -0.3927F, 0.0F));

		PartDefinition cube_r4 = ARM.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(156, 99).addBox(-2.0F, -2.3145F, -0.7484F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.4982F, -8.3558F, -16.1963F, 0.3927F, 0.0F, 0.0F));

		PartDefinition cube_r5 = ARM.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(148, 132).addBox(-3.5355F, -0.7F, 5.5F, 1.0F, 1.4F, 36.0F, new CubeDeformation(0.0F))
		.texOffs(74, 132).addBox(2.5355F, -0.7F, 5.5F, 1.0F, 1.4F, 36.0F, new CubeDeformation(0.0F))
		.texOffs(0, 132).addBox(-0.7F, 2.5355F, 5.5F, 1.4F, 1.0F, 36.0F, new CubeDeformation(0.0F))
		.texOffs(102, 0).addBox(-0.7F, -3.5355F, 5.5F, 1.4F, 1.0F, 36.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0032F, -8.3508F, -12.5018F, 0.0F, 0.0F, 0.7854F));

		PartDefinition wing1 = ARM.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(0.0032F, 0.0032F, 8.8558F));

		PartDefinition cube_r6 = wing1.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(156, 130).addBox(3.5355F, 0.0F, 13.5F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(148, 49).addBox(3.5355F, 0.0F, 15.5F, 5.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(158, 41).addBox(3.5355F, 0.0F, 17.5F, 4.0F, 0.0F, 1.0F, new CubeDeformation(0.0F))
		.texOffs(156, 109).addBox(3.5355F, 0.0F, 33.5F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F))
		.texOffs(140, 37).addBox(3.5355F, 0.0F, 36.5F, 4.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, -8.354F, -21.3576F, 0.0F, 0.0F, 0.7854F));

		PartDefinition cube_r7 = wing1.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(140, 37).addBox(3.5355F, 0.0F, 15.5F, 4.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, -8.354F, -0.3576F, 0.0F, 0.0F, 2.3562F));

		PartDefinition wing2 = ARM.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(0.0032F, 0.0032F, 8.8558F));

		PartDefinition cube_r8 = wing2.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(166, 42).addBox(0.0F, -6.5355F, 13.5F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(166, 90).addBox(0.0F, -8.5355F, 15.5F, 0.0F, 5.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(166, 126).addBox(0.0F, -7.5355F, 17.5F, 0.0F, 4.0F, 1.0F, new CubeDeformation(0.0F))
		.texOffs(164, 118).addBox(0.0F, -6.5355F, 33.5F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
		.texOffs(156, 90).addBox(0.0F, -7.5355F, 36.5F, 0.0F, 4.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, -8.354F, -21.3576F, 0.0F, 0.0F, -0.7854F));

		PartDefinition wing3 = ARM.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(0.0032F, 0.0032F, 8.8558F));

		PartDefinition cube_r9 = wing3.addOrReplaceChild("cube_r9", CubeListBuilder.create().texOffs(162, 47).addBox(3.5355F, 0.0F, -13.75F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(156, 107).addBox(3.5355F, 0.0F, -11.75F, 5.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(164, 124).addBox(3.5355F, 0.0F, -9.75F, 4.0F, 0.0F, 1.0F, new CubeDeformation(0.0F))
		.texOffs(156, 112).addBox(3.5355F, 0.0F, 6.25F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F))
		.texOffs(148, 42).addBox(3.5355F, 0.0F, 9.25F, 4.0F, 0.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, -8.354F, 5.8924F, 0.0F, 0.0F, -0.7854F));

		PartDefinition wing4 = ARM.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(0.0032F, 0.0032F, 8.8558F));

		PartDefinition cube_r10 = wing4.addOrReplaceChild("cube_r10", CubeListBuilder.create().texOffs(162, 49).addBox(-6.5355F, 0.0F, -13.75F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(148, 47).addBox(-8.5355F, 0.0F, -11.75F, 5.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
		.texOffs(164, 125).addBox(-7.5355F, 0.0F, -9.75F, 4.0F, 0.0F, 1.0F, new CubeDeformation(0.0F))
		.texOffs(156, 115).addBox(-6.5355F, 0.0F, 6.25F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(1.0F, -8.354F, 5.8924F, 0.0F, 0.0F, -0.7854F));

		return LayerDefinition.create(meshdefinition, 256, 256);
	}

	@Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		ARM.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}
}
