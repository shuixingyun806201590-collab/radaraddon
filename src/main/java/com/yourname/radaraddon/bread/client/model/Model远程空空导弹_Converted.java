package com.yourname.radaraddon.bread.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

public class Model远程空空导弹_Converted<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_yuan_cheng_kong_kong_dao_dan_converted"), "main");
    public final ModelPart far_missile1;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model远程空空导弹_Converted(ModelPart root) {
        this.far_missile1 = root.getChild("far_missile1");
        this.wing1 = this.far_missile1.getChild("wing1");
        this.wing2 = this.far_missile1.getChild("wing2");
        this.wing3 = this.far_missile1.getChild("wing3");
        this.wing4 = this.far_missile1.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition far_missile1 = partdefinition.addOrReplaceChild("far_missile1", CubeListBuilder.create(), PartPose.offset(-1.5f, 16.4714f, -17.3333f));
        PartDefinition cube_r1 = far_missile1.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(38, 47).addBox(2.0f, -1.5f, -16.5f, 0.5f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(26, 47).addBox(-2.5f, -1.5f, -16.5f, 0.5f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(42, 41).addBox(-1.5f, 2.0f, -16.5f, 3.0f, 0.5f, 5.0f, new CubeDeformation(0.0f)).texOffs(26, 41).addBox(-1.5f, -2.5f, -16.5f, 3.0f, 0.5f, 5.0f, new CubeDeformation(0.0f)).texOffs(14, 54).addBox(-1.5f, -1.5f, -22.5f, 3.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(12, 59).addBox(-1.0f, -1.0f, -23.5f, 2.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(0, 41).addBox(-2.0f, -2.0f, -20.5f, 4.0f, 4.0f, 9.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.5f, -2.5f, -11.5f, 5.0f, 5.0f, 36.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5f, -16.9714f, 17.3333f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing1 = far_missile1.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(0.0f, -0.4714f, 4.8333f));
        PartDefinition cube_r2 = wing1.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(50, 58).addBox(0.0f, -5.5f, 16.5f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(0, 57).addBox(0.0f, -6.5f, 18.5f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(36, 55).addBox(0.0f, -7.5f, 21.5f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(30, 59).addBox(0.0f, -4.5f, 0.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(42, 58).addBox(0.0f, -6.5f, 2.5f, 0.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(34, 57).addBox(0.0f, -5.5f, 4.5f, 0.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5f, -16.5f, 12.5f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing2 = far_missile1.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(0.0f, -0.4714f, 4.8333f));
        PartDefinition cube_r3 = wing2.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(18, 59).addBox(0.0f, 2.5f, 16.5f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(6, 57).addBox(0.0f, 2.5f, 18.5f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(54, 56).addBox(0.0f, 2.5f, 21.5f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(22, 60).addBox(0.0f, 2.5f, 0.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(46, 58).addBox(0.0f, 2.5f, 2.5f, 0.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(26, 60).addBox(0.0f, 2.5f, 4.5f, 0.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5f, -16.5f, 12.5f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing3 = far_missile1.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(0.0f, -0.4714f, 4.8333f));
        PartDefinition cube_r4 = wing3.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(24, 57).addBox(2.5f, 0.0f, 16.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(50, 53).addBox(2.5f, 0.0f, 18.5f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(50, 47).addBox(2.5f, 0.0f, 21.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(58, 43).addBox(2.5f, 0.0f, 0.5f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(24, 55).addBox(2.5f, 0.0f, 2.5f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(42, 55).addBox(2.5f, 0.0f, 4.5f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5f, -16.5f, 12.5f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing4 = far_missile1.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(0.0f, -0.4714f, 4.8333f));
        PartDefinition cube_r5 = wing4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(58, 41).addBox(-5.5f, 0.0f, 16.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(0, 54).addBox(-6.5f, 0.0f, 18.5f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(50, 50).addBox(-7.5f, 0.0f, 21.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(58, 45).addBox(-4.5f, 0.0f, 0.5f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(42, 56).addBox(-6.5f, 0.0f, 2.5f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(22, 59).addBox(-5.5f, 0.0f, 4.5f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.5f, -16.5f, 12.5f, -1.5708f, 0.7854f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.far_missile1.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
