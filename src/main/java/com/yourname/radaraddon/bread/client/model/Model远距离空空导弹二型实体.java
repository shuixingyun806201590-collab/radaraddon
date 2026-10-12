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

public class Model远距离空空导弹二型实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_yuan_ju_chi_kong_kong_dao_dan_er_xing_shi_ti"), "main");
    public final ModelPart far_missile2;
    public final ModelPart wing4;
    public final ModelPart wing3;
    public final ModelPart wing2;
    public final ModelPart wing1;

    public Model远距离空空导弹二型实体(ModelPart root) {
        this.far_missile2 = root.getChild("far_missile2");
        this.wing4 = this.far_missile2.getChild("wing4");
        this.wing3 = this.far_missile2.getChild("wing3");
        this.wing2 = this.far_missile2.getChild("wing2");
        this.wing1 = this.far_missile2.getChild("wing1");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition far_missile2 = partdefinition.addOrReplaceChild("far_missile2", CubeListBuilder.create(), PartPose.offsetAndRotation(-1.5275f, -1.2177f, -0.1678f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition cube_r1 = far_missile2.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(88, 73).addBox(-1.5f, -1.5f, -23.25f, 3.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(88, 9).addBox(-2.5f, -2.0f, -19.25f, 0.5f, 4.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(50, 82).addBox(-2.0f, 2.0f, -19.25f, 4.0f, 0.5f, 5.0f, new CubeDeformation(0.0f)).texOffs(88, 0).addBox(2.0f, -2.0f, -19.25f, 0.5f, 4.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(32, 82).addBox(-2.0f, -2.5f, -19.25f, 4.0f, 0.5f, 5.0f, new CubeDeformation(0.0f)).texOffs(68, 61).addBox(-2.0f, -2.0f, -22.25f, 4.0f, 4.0f, 8.0f, new CubeDeformation(0.0f)).texOffs(68, 81).addBox(-1.5f, 2.5f, 1.75f, 3.0f, 1.0f, 7.0f, new CubeDeformation(0.0f)).texOffs(42, 44).addBox(-2.5f, 2.5f, 8.75f, 5.0f, 1.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(68, 73).addBox(-1.5f, -3.5f, 1.75f, 3.0f, 1.0f, 7.0f, new CubeDeformation(0.0f)).texOffs(0, 44).addBox(-2.5f, -3.5f, 8.75f, 5.0f, 1.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(16, 82).addBox(-3.5f, -1.5f, 1.75f, 1.0f, 3.0f, 7.0f, new CubeDeformation(0.0f)).texOffs(34, 61).addBox(-3.5f, -2.5f, 8.75f, 1.0f, 5.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(0, 82).addBox(2.5f, -1.5f, 1.75f, 1.0f, 3.0f, 7.0f, new CubeDeformation(0.0f)).texOffs(0, 61).addBox(2.5f, -2.5f, 8.75f, 1.0f, 5.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.5f, -2.5f, -14.25f, 5.0f, 5.0f, 39.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.9614f, -1.1988f, 0.4677f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing4 = far_missile2.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(-3.6052f, 4.4953f, 1.9338f));
        PartDefinition cube_r2 = wing4.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(80, 89).addBox(-4.5f, 0.0f, 4.75f, 1.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(48, 88).addBox(-5.5f, 0.0f, 7.75f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(84, 58).addBox(-6.5f, 0.0f, 10.75f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(84, 44).addBox(-7.5f, 0.0f, 13.75f, 4.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(84, 54).addBox(-7.5f, 0.0f, 20.75f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(4.5666f, -5.6941f, -1.4661f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing3 = far_missile2.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(-3.6052f, 4.4953f, 1.9338f));
        PartDefinition cube_r3 = wing3.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(88, 89).addBox(3.5f, 0.0f, 4.75f, 1.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(58, 88).addBox(3.5f, 0.0f, 7.75f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(88, 40).addBox(3.5f, 0.0f, 10.75f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(84, 49).addBox(3.5f, 0.0f, 13.75f, 4.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(88, 18).addBox(3.5f, 0.0f, 20.75f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(4.5666f, -5.6941f, -1.4661f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing2 = far_missile2.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(-3.6052f, 4.4953f, 1.9338f));
        PartDefinition cube_r4 = wing2.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(48, 91).addBox(0.0f, 3.5f, 4.75f, 0.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(68, 89).addBox(0.0f, 3.5f, 7.75f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(88, 77).addBox(0.0f, 3.5f, 10.75f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(88, 22).addBox(0.0f, 3.5f, 13.75f, 0.0f, 4.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(32, 88).addBox(0.0f, 3.5f, 20.75f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(4.5666f, -5.6941f, -1.4661f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing1 = far_missile2.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(-3.6052f, 4.4953f, 1.9338f));
        PartDefinition cube_r5 = wing1.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(54, 91).addBox(0.0f, -4.5f, 4.75f, 0.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(74, 89).addBox(0.0f, -5.5f, 7.75f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(88, 83).addBox(0.0f, -6.5f, 10.75f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(88, 31).addBox(0.0f, -7.5f, 13.75f, 0.0f, 4.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(40, 88).addBox(0.0f, -7.5f, 20.75f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(4.5666f, -5.6941f, -1.4661f, 0.0f, 0.0f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.far_missile2.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
