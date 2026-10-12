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

public class Model近距离格斗导弹_Converted<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_jin_ju_chi_ge_dou_dao_dan_converted"), "main");
    public final ModelPart close_missile1;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model近距离格斗导弹_Converted(ModelPart root) {
        this.close_missile1 = root.getChild("close_missile1");
        this.wing1 = this.close_missile1.getChild("wing1");
        this.wing2 = this.close_missile1.getChild("wing2");
        this.wing3 = this.close_missile1.getChild("wing3");
        this.wing4 = this.close_missile1.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition close_missile1 = partdefinition.addOrReplaceChild("close_missile1", CubeListBuilder.create(), PartPose.offset(-5.5714f, 5.9286f, -7.3571f));
        PartDefinition cube_r1 = close_missile1.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(20, 62).addBox(-1.0f, -1.0f, -21.5f, 2.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(20, 53).addBox(-1.5f, -1.5f, -20.5f, 3.0f, 3.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.0f, -2.0f, -16.5f, 4.0f, 4.0f, 39.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.5714f, -4.4286f, 7.3571f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing1 = close_missile1.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(-3.4286f, 12.0714f, 2.3571f));
        PartDefinition cube_r2 = wing1.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(50, 53).addBox(0.0f, -4.0f, 16.5f, 0.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(46, 59).addBox(0.0f, -5.0f, 17.5f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(50, 56).addBox(0.0f, -7.0f, 19.5f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(62, 56).addBox(0.0f, -4.0f, -5.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(52, 43).addBox(0.0f, -5.0f, -3.5f, 0.0f, 3.0f, 10.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 5.0f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing2 = close_missile1.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(-3.4286f, 12.0714f, 2.3571f));
        PartDefinition cube_r3 = wing2.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(42, 63).addBox(0.0f, 2.0f, 16.5f, 0.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(26, 62).addBox(0.0f, 2.0f, 17.5f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(56, 56).addBox(0.0f, 2.0f, 19.5f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(62, 60).addBox(0.0f, 2.0f, -5.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(0, 53).addBox(0.0f, 2.0f, -3.5f, 0.0f, 3.0f, 10.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 5.0f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing3 = close_missile1.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(-3.4286f, 12.0714f, 2.3571f));
        PartDefinition cube_r4 = wing3.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(30, 63).addBox(2.0f, 0.0f, 16.5f, 2.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(34, 59).addBox(2.0f, 0.0f, 17.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(34, 53).addBox(2.0f, 0.0f, 19.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(30, 61).addBox(2.0f, 0.0f, -5.5f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(0, 43).addBox(2.0f, 0.0f, -3.5f, 3.0f, 0.0f, 10.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 5.0f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing4 = close_missile1.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(-3.4286f, 12.0714f, 2.3571f));
        PartDefinition cube_r5 = wing4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(36, 63).addBox(-4.0f, 0.0f, 16.5f, 2.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(20, 60).addBox(-5.0f, 0.0f, 17.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(34, 56).addBox(-7.0f, 0.0f, 19.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(38, 61).addBox(-4.0f, 0.0f, -5.5f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(26, 43).addBox(-5.0f, 0.0f, -3.5f, 3.0f, 0.0f, 10.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 5.0f, -1.5708f, 0.7854f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.close_missile1.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
