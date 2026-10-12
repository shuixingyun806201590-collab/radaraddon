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

public class Model中距离空空导弹实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_zhong_ju_chi_kong_kong_dao_dan_shi_ti"), "main");
    public final ModelPart medium_aim_missile;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model中距离空空导弹实体(ModelPart root) {
        this.medium_aim_missile = root.getChild("medium_aim_missile");
        this.wing1 = this.medium_aim_missile.getChild("wing1");
        this.wing2 = this.medium_aim_missile.getChild("wing2");
        this.wing3 = this.medium_aim_missile.getChild("wing3");
        this.wing4 = this.medium_aim_missile.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition medium_aim_missile = partdefinition.addOrReplaceChild("medium_aim_missile", CubeListBuilder.create(), PartPose.offset(-1.0f, 24.0f, -6.0f));
        PartDefinition cube_r1 = medium_aim_missile.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(0, 56).addBox(-1.0f, -1.0f, -23.5f, 2.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(0, 45).addBox(-1.5f, -1.5f, -22.5f, 3.0f, 3.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.0f, -2.0f, -16.5f, 4.0f, 4.0f, 41.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.0f, -24.5f, 6.0f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing1 = medium_aim_missile.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(-8.0f, -8.0f, 0.0f));
        PartDefinition cube_r2 = wing1.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(46, 48).addBox(0.0f, -7.0f, 21.5f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(42, 51).addBox(0.0f, -6.0f, 19.5f, 0.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(6, 56).addBox(0.0f, -4.0f, 17.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(14, 54).addBox(0.0f, -5.0f, -3.5f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(36, 51).addBox(0.0f, -6.0f, -1.5f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(24, 57).addBox(0.0f, -6.0f, 1.5f, 0.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 6.0f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing2 = medium_aim_missile.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(-8.0f, -8.0f, 0.0f));
        PartDefinition cube_r3 = wing2.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(18, 51).addBox(0.0f, 2.0f, 21.5f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(10, 54).addBox(0.0f, 2.0f, 19.5f, 0.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(46, 56).addBox(0.0f, 2.0f, 17.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(32, 55).addBox(0.0f, 2.0f, -3.5f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(52, 47).addBox(0.0f, 2.0f, -1.5f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(26, 57).addBox(0.0f, 4.0f, 1.5f, 0.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 6.0f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing3 = medium_aim_missile.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(-8.0f, -8.0f, 0.0f));
        PartDefinition cube_r4 = wing3.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(18, 45).addBox(2.0f, 0.0f, 21.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(50, 45).addBox(2.0f, 0.0f, 19.5f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(52, 54).addBox(2.0f, 0.0f, 17.5f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(24, 53).addBox(2.0f, 0.0f, -3.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(18, 48).addBox(2.0f, 0.0f, -1.5f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(50, 56).addBox(4.0f, 0.0f, 1.5f, 2.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 6.0f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition wing4 = medium_aim_missile.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(-8.0f, -8.0f, 0.0f));
        PartDefinition cube_r5 = wing4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(34, 45).addBox(-7.0f, 0.0f, 21.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(24, 51).addBox(-6.0f, 0.0f, 19.5f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(24, 55).addBox(-4.0f, 0.0f, 17.5f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(0, 54).addBox(-5.0f, 0.0f, -3.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(32, 48).addBox(-6.0f, 0.0f, -1.5f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(56, 56).addBox(-6.0f, 0.0f, 1.5f, 2.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(9.0f, -16.5f, 6.0f, -1.5708f, 0.7854f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.medium_aim_missile.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
