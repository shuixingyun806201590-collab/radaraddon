package com.yourname.radaraddon.bread.client.model;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** Bread 2.7.0 handheld anti-tank rocket (cube data copied from the jar's Model单兵反坦克火箭弹实体). */
public class Model单兵反坦克火箭弹实体<T extends Entity> extends EntityModel<T> {
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_dan_bing_fan_tan_ke_huo_jian_dan_shi_ti"), "main");
	public final ModelPart ATR;
	public final ModelPart wing;

	public Model单兵反坦克火箭弹实体(ModelPart root) {
		this.ATR = root.getChild("ATR");
		this.wing = this.ATR.getChild("wing");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition ATR = partdefinition.addOrReplaceChild("ATR", CubeListBuilder.create(), PartPose.offset(0.0F, 22.0F, 11.0F));
		ATR.addOrReplaceChild("cube_r1", CubeListBuilder.create()
				.texOffs(0, 24).addBox(-1.0F, -1.0F, -25.0F, 2.0F, 2.0F, 4.0F, new CubeDeformation(0.0F))
				.texOffs(20, 14).addBox(-1.5F, -1.5F, -21.0F, 3.0F, 3.0F, 4.0F, new CubeDeformation(0.0F))
				.texOffs(0, 0).addBox(-2.0F, -2.0F, -17.0F, 4.0F, 4.0F, 10.0F, new CubeDeformation(0.0F))
				.texOffs(20, 21).addBox(-1.5F, -1.5F, -7.0F, 3.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
				.texOffs(0, 14).addBox(-1.0F, -1.0F, -4.0F, 2.0F, 2.0F, 8.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, -1.0F, 0.0F, 0.0F, -0.7854F));
		PartDefinition wing = ATR.addOrReplaceChild("wing", CubeListBuilder.create()
				.texOffs(28, 0).addBox(1.0F, 0.0F, 0.0F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
				.texOffs(12, 29).addBox(0.0F, -4.0F, 0.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
				.texOffs(28, 2).addBox(-4.0F, 0.0F, 0.0F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
				.texOffs(16, 29).addBox(0.0F, 1.0F, 0.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)),
				PartPose.offset(0.0F, 0.0F, 0.0F));
		wing.addOrReplaceChild("cube_r2", CubeListBuilder.create()
				.texOffs(22, 27).addBox(-4.0F, 0.0F, -2.0F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
				.texOffs(12, 27).addBox(1.0F, 0.0F, -2.0F, 3.0F, 0.0F, 2.0F, new CubeDeformation(0.0F))
				.texOffs(28, 9).addBox(0.0F, 1.0F, -2.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
				.texOffs(28, 4).addBox(0.0F, -4.0F, -2.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(0.0F, 0.0F, 2.0F, 0.0F, 0.0F, -0.7854F));
		return LayerDefinition.create(meshdefinition, 64, 64);
	}

	@Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		ATR.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}
}
