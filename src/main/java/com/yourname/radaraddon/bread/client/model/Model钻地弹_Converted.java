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
public class Model钻地弹_Converted<T extends Entity> extends EntityModel<T> {
	// This layer location should be baked with EntityRendererProvider.Context in
	// the entity renderer and passed into this model's constructor
	public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_zuan_di_dan_converted"), "main");
	public final ModelPart 航空炸弹1;
	public final ModelPart octagon2;
	public final ModelPart octagon3;
	public final ModelPart octagon;

	public Model钻地弹_Converted(ModelPart root) {
		this.航空炸弹1 = root.getChild("航空炸弹1");
		this.octagon2 = root.getChild("octagon2");
		this.octagon3 = root.getChild("octagon3");
		this.octagon = root.getChild("octagon");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();
		PartDefinition 航空炸弹1 = partdefinition.addOrReplaceChild("航空炸弹1", CubeListBuilder.create(), PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition octagon2 = partdefinition.addOrReplaceChild("octagon2", CubeListBuilder.create(), PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition octagon_r1 = octagon2.addOrReplaceChild("octagon_r1", CubeListBuilder.create().texOffs(108, 24).addBox(-10.2928F, -1.6215F, -20.6001F, 2.3F, 3.3137F, 6.111F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, 0.0F, 0.3927F));
		PartDefinition octagon_r2 = octagon2.addOrReplaceChild("octagon_r2", CubeListBuilder.create().texOffs(108, 33).addBox(8.1582F, -1.6215F, -20.573F, 2.2F, 3.3137F, 6.111F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, 0.0F, -0.3927F));
		PartDefinition octagon_r3 = octagon2.addOrReplaceChild("octagon_r3",
				CubeListBuilder.create().texOffs(112, 72).addBox(-1.1146F, -1.1215F, -23.325F, 2.3F, 2.3137F, 0.3F, new CubeDeformation(0.0F)).texOffs(106, 46).addBox(-1.6146F, -1.6215F, -23.025F, 3.3F, 3.3137F, 5.7F, new CubeDeformation(0.0F))
						.texOffs(0, 37).addBox(-3.9646F, -1.6215F, -17.325F, 8.0F, 3.3137F, 34.0F, new CubeDeformation(0.0F)).texOffs(0, 74).addBox(-1.6215F, -3.9646F, -17.325F, 3.3137F, 8.0F, 34.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, 0.0F, 0.0F));
		PartDefinition octagon_r4 = octagon2.addOrReplaceChild("octagon_r4",
				CubeListBuilder.create().texOffs(74, 74).addBox(-1.6568F, -3.95F, -17.325F, 3.3137F, 8.0F, 34.0F, new CubeDeformation(0.0F)).texOffs(84, 24).addBox(-8.0F, -0.0069F, 6.675F, 4.0F, 0.0137F, 8.0F, new CubeDeformation(0.0F))
						.texOffs(106, 55).addBox(-7.0F, -0.0069F, 2.675F, 3.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F)).texOffs(94, 116).addBox(-6.0F, -0.0069F, -1.325F, 2.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F)).texOffs(84, 16)
						.addBox(4.0F, -0.0069F, 6.675F, 4.0F, 0.0137F, 8.0F, new CubeDeformation(0.0F)).texOffs(98, 69).addBox(4.0F, -0.0069F, 2.675F, 3.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F)).texOffs(82, 116)
						.addBox(4.0F, -0.0069F, -1.325F, 2.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F)).texOffs(100, 73).addBox(-7.0F, -0.0069F, 20.675F, 3.0F, 0.0137F, 1.0F, new CubeDeformation(0.0F)).texOffs(42, 116)
						.addBox(-8.0F, -0.0069F, 21.675F, 4.0F, 0.0137F, 3.0F, new CubeDeformation(0.0F)).texOffs(28, 116).addBox(4.0F, -0.0069F, 21.675F, 4.0F, 0.0137F, 3.0F, new CubeDeformation(0.0F)).texOffs(92, 73)
						.addBox(4.0F, -0.0069F, 20.675F, 3.0F, 0.0137F, 1.0F, new CubeDeformation(0.0F)).texOffs(0, 0).addBox(-4.0F, -1.6068F, -17.325F, 8.0F, 3.3137F, 34.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, -0.7854F, 0.0F));
		PartDefinition octagon_r5 = octagon2.addOrReplaceChild("octagon_r5", CubeListBuilder.create().texOffs(102, 60).addBox(-1.6215F, 7.3582F, -20.5817F, 3.3137F, 3.0F, 6.1197F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.9635F, 0.0F, 0.0F));
		PartDefinition octagon_r6 = octagon2.addOrReplaceChild("octagon_r6", CubeListBuilder.create().texOffs(84, 60).addBox(-1.6215F, -10.2928F, -20.6087F, 3.3137F, 3.0F, 6.1197F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.1781F, 0.0F, 0.0F));
		PartDefinition octagon_r7 = octagon2.addOrReplaceChild("octagon_r7",
				CubeListBuilder.create().texOffs(108, 42).addBox(-7.0F, -0.0069F, 2.675F, 3.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F)).texOffs(106, 116).addBox(-6.0F, -0.0069F, -1.325F, 2.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F))
						.texOffs(84, 8).addBox(-8.0F, -0.0069F, 6.675F, 4.0F, 0.0137F, 8.0F, new CubeDeformation(0.0F)).texOffs(70, 116).addBox(4.0F, -0.0069F, -1.325F, 2.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F)).texOffs(84, 69)
						.addBox(4.0F, -0.0069F, 2.675F, 3.0F, 0.0137F, 4.0F, new CubeDeformation(0.0F)).texOffs(106, 59).addBox(4.0F, -0.0069F, 20.675F, 3.0F, 0.0137F, 1.0F, new CubeDeformation(0.0F)).texOffs(56, 116)
						.addBox(-8.0F, -0.0069F, 21.675F, 4.0F, 0.0137F, 3.0F, new CubeDeformation(0.0F)).texOffs(84, 73).addBox(-7.0F, -0.0069F, 20.675F, 3.0F, 0.0137F, 1.0F, new CubeDeformation(0.0F)).texOffs(112, 69)
						.addBox(4.0F, -0.0069F, 21.675F, 4.0F, 0.0137F, 3.0F, new CubeDeformation(0.0F)).texOffs(84, 0).addBox(4.0F, -0.0069F, 6.675F, 4.0F, 0.0137F, 8.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition octagon3 = partdefinition.addOrReplaceChild("octagon3", CubeListBuilder.create(), PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition octagon_r8 = octagon3.addOrReplaceChild("octagon_r8",
				CubeListBuilder.create().texOffs(84, 53).addBox(-3.4646F, -1.4144F, 16.675F, 7.0F, 2.8995F, 4.0F, new CubeDeformation(0.0F)).texOffs(14, 116).addBox(-1.4144F, -3.4646F, 16.675F, 2.8995F, 7.0F, 4.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, 0.0F, 0.0F));
		PartDefinition octagon_r9 = octagon3.addOrReplaceChild("octagon_r9",
				CubeListBuilder.create().texOffs(84, 46).addBox(-3.45F, -1.4498F, 16.675F, 7.0F, 2.8995F, 4.0F, new CubeDeformation(0.0F)).texOffs(0, 116).addBox(-1.3997F, -3.5F, 16.675F, 2.8995F, 7.0F, 4.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, 0.7854F, 0.0F));
		PartDefinition octagon = partdefinition.addOrReplaceChild("octagon", CubeListBuilder.create(), PartPose.offset(0.0F, 16.0F, 0.0F));
		PartDefinition octagon_r10 = octagon.addOrReplaceChild("octagon_r10",
				CubeListBuilder.create().texOffs(84, 39).addBox(-4.0F, -1.6068F, 20.675F, 8.0F, 3.3137F, 4.0F, new CubeDeformation(0.0F)).texOffs(108, 12).addBox(-1.6568F, -3.95F, 20.675F, 3.3137F, 8.0F, 4.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, -0.7854F, 0.0F));
		PartDefinition octagon_r11 = octagon.addOrReplaceChild("octagon_r11",
				CubeListBuilder.create().texOffs(84, 32).addBox(-3.9646F, -1.6215F, 20.675F, 8.0F, 3.3137F, 4.0F, new CubeDeformation(0.0F)).texOffs(108, 0).addBox(-1.6215F, -3.9646F, 20.675F, 3.3137F, 8.0F, 4.0F, new CubeDeformation(0.0F)),
				PartPose.offsetAndRotation(-0.0354F, -4.0354F, -0.675F, -1.5708F, 0.0F, 0.0F));
		return LayerDefinition.create(meshdefinition, 256, 256);
	}

	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		航空炸弹1.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		octagon2.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		octagon3.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		octagon.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
	}
}
