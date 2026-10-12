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

public class Model激光制导导弹二型实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_ji_guang_zhi_dao_dao_dan_er_xing_shi_ti"), "main");
    public final ModelPart laser_guided_missile2;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model激光制导导弹二型实体(ModelPart root) {
        this.laser_guided_missile2 = root.getChild("laser_guided_missile2");
        this.wing1 = this.laser_guided_missile2.getChild("wing1");
        this.wing2 = this.laser_guided_missile2.getChild("wing2");
        this.wing3 = this.laser_guided_missile2.getChild("wing3");
        this.wing4 = this.laser_guided_missile2.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition laser_guided_missile2 = partdefinition.addOrReplaceChild("laser_guided_missile2", CubeListBuilder.create(), PartPose.offsetAndRotation(-0.2489f, -11.8333f, -5.1498f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition cube_r1 = laser_guided_missile2.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(54, 49).addBox(-2.001f, -2.0f, -22.25f, 4.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.501f, -2.5f, -20.25f, 5.0f, 5.0f, 44.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.4648f, -3.8167f, 12.0833f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing1 = laser_guided_missile2.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(1.7327f, 1.9087f, -1.1667f));
        PartDefinition cube_r2 = wing1.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(24, 58).addBox(0.0f, -6.5f, 14.75f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(40, 63).addBox(0.0f, -5.5f, 11.75f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(52, 63).addBox(0.0f, -5.5f, -12.25f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(10, 61).addBox(0.0f, -6.5f, -10.25f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(44, 49).addBox(0.0f, -8.5f, 18.75f, 0.0f, 6.0f, 5.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-5.1975f, -5.7254f, 13.25f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing2 = laser_guided_missile2.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(1.7327f, 1.9087f, -1.1667f));
        PartDefinition cube_r3 = wing2.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(32, 58).addBox(0.0f, 2.5f, 14.75f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(46, 63).addBox(0.0f, 2.5f, 11.75f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(56, 63).addBox(0.0f, 2.5f, -12.25f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(16, 61).addBox(0.0f, 2.5f, -10.25f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(0, 54).addBox(0.0f, 2.5f, 18.75f, 0.0f, 6.0f, 5.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-5.1975f, -5.7254f, 13.25f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing3 = laser_guided_missile2.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(1.7327f, 1.9087f, -1.1667f));
        PartDefinition cube_r4 = wing3.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(10, 54).addBox(2.5f, 0.0f, 14.75f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(54, 58).addBox(2.5f, 0.0f, 11.75f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(52, 61).addBox(2.5f, 0.0f, -12.25f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(54, 55).addBox(2.5f, 0.0f, -10.25f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(0, 49).addBox(2.5f, 0.0f, 18.75f, 6.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-5.1975f, -5.7254f, 13.25f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing4 = laser_guided_missile2.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(1.7327f, 1.9087f, -1.1667f));
        PartDefinition cube_r5 = wing4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(26, 54).addBox(-6.5f, 0.0f, 14.75f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(40, 60).addBox(-5.5f, 0.0f, 11.75f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(62, 61).addBox(-5.5f, 0.0f, -12.25f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(10, 58).addBox(-6.5f, 0.0f, -10.25f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(22, 49).addBox(-8.5f, 0.0f, 18.75f, 6.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-5.1975f, -5.7254f, 13.25f, 0.0f, 0.0f, 1.5708f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.laser_guided_missile2.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
