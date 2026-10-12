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

public class Model滑翔炸弹实体<T extends Entity> extends EntityModel<T> {
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_hua_xiang_zha_dan_shi_ti"), "main");
	public final ModelPart glide_bomb;

	public Model滑翔炸弹实体(ModelPart root) {
		this.glide_bomb = root.getChild("glide_bomb");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition glide_bomb = partdefinition.addOrReplaceChild("glide_bomb", CubeListBuilder.create(),
				PartPose.offsetAndRotation(0.3849F, 11.1128F, -0.2837F, 0.0F, 1.5708F, 1.5708F));
		PartDefinition cube_r1 = glide_bomb.addOrReplaceChild("cube_r1",
				CubeListBuilder.create().texOffs(0, 37).addBox(3.0849F, 1.2849F, 15.25F, 4.0F, 0.0F, 4.0F, new CubeDeformation(0.0F))
						.texOffs(36, 38).addBox(3.0849F, 1.2849F, 13.25F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
						.texOffs(22, 34).addBox(-4.5151F, 1.2849F, 15.25F, 4.0F, 0.0F, 4.0F, new CubeDeformation(0.0F))
						.texOffs(38, 34).addBox(-3.5151F, 1.2849F, 13.25F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
						.texOffs(28, 38).addBox(1.2849F, 3.0849F, 15.25F, 0.0F, 4.0F, 4.0F, new CubeDeformation(0.0F))
						.texOffs(4, 41).addBox(1.2849F, 3.0849F, 13.25F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
						.texOffs(0, 41).addBox(1.2849F, -3.5151F, 13.25F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
						.texOffs(38, 26).addBox(1.2849F, -4.5151F, 15.25F, 0.0F, 4.0F, 4.0F, new CubeDeformation(0.0F))
						.texOffs(0, 26).addBox(-0.5151F, -0.5151F, 12.25F, 3.6F, 3.6F, 7.0F, new CubeDeformation(0.0F))
						.texOffs(16, 38).addBox(-0.2151F, -0.2151F, -16.75F, 3.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
						.texOffs(36, 40).addBox(0.2849F, 0.2849F, -17.75F, 2.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
						.texOffs(22, 26).addBox(-0.5151F, -0.5151F, -13.75F, 3.6F, 3.6F, 4.0F, new CubeDeformation(0.0F))
						.texOffs(0, 0).addBox(-0.7151F, -0.7151F, -9.75F, 4.0F, 4.0F, 22.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.282F, -1.4151F, -6.3628F, 0.0F, 0.0F, 0.7854F));
		PartDefinition bone = glide_bomb.addOrReplaceChild("bone",
				CubeListBuilder.create().texOffs(16, 46).addBox(-4.9484F, 2.6286F, 0.9213F, 2.0F, 1.0F, 5.0F, new CubeDeformation(0.0F))
						.texOffs(18, 48).addBox(-5.9484F, 2.6286F, 5.9213F, 4.0F, 2.0F, 14.0F, new CubeDeformation(0.0F))
						.texOffs(42, 47).addBox(-4.9484F, 2.6286F, 19.9213F, 2.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)),
				PartPose.offset(3.6664F, -5.2266F, -16.034F));
		PartDefinition wing_right = bone.addOrReplaceChild("wing_right", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));
		wing_right.addOrReplaceChild("cube_r2",
				CubeListBuilder.create().texOffs(37, 1).addBox(-12.7563F, -0.1828F, -3.5026F, 12.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-3.9484F, 3.8114F, 9.6713F, 0.0F, 0.3927F, 0.0F));
		PartDefinition wing_left = bone.addOrReplaceChild("wing_left", CubeListBuilder.create(), PartPose.offset(2.0F, 0.0F, 0.0F));
		wing_left.addOrReplaceChild("cube_r3",
				CubeListBuilder.create().texOffs(37, 8).addBox(0.7563F, -0.1828F, -3.5026F, 12.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-5.9484F, 3.8114F, 9.6713F, 0.0F, -0.3927F, 0.0F));
		PartDefinition small_wing_right = bone.addOrReplaceChild("small_wing_right", CubeListBuilder.create(), PartPose.offset(1.0F, 0.0F, 7.0F));
		small_wing_right.addOrReplaceChild("cube_r4",
				CubeListBuilder.create().texOffs(48, 43).addBox(-2.623F, -0.0828F, 3.9142F, 5.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-4.9484F, 3.8114F, 2.6713F, 0.0F, -0.7854F, 0.0F));
		PartDefinition small_wing_left = bone.addOrReplaceChild("small_wing_left", CubeListBuilder.create(), PartPose.offset(1.0F, 0.0F, 7.0F));
		small_wing_left.addOrReplaceChild("cube_r5",
				CubeListBuilder.create().texOffs(48, 44).addBox(-2.377F, -0.0828F, 3.9142F, 5.0F, 0.0F, 1.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-4.9484F, 3.8114F, 2.6713F, 0.0F, 0.7854F, 0.0F));
		return LayerDefinition.create(meshdefinition, 64, 64);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		glide_bomb.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
