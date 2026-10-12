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

public class Model空对地导弹攻顶二型实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_kong_dui_di_dao_dan_gong_ding_er_xing_shi_ti"), "main");
    public final ModelPart AGM4;
    public final ModelPart wing4;
    public final ModelPart wing3;
    public final ModelPart wing2;
    public final ModelPart wing1;

    public Model空对地导弹攻顶二型实体(ModelPart root) {
        this.AGM4 = root.getChild("AGM4");
        this.wing4 = this.AGM4.getChild("wing4");
        this.wing3 = this.AGM4.getChild("wing3");
        this.wing2 = this.AGM4.getChild("wing2");
        this.wing1 = this.AGM4.getChild("wing1");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition AGM4 = partdefinition.addOrReplaceChild("AGM4", CubeListBuilder.create().texOffs(144, 46).addBox(-0.8251f, -17.8081f, -10.7264f, 3.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(168, 97).addBox(-0.8251f, -12.8081f, -10.7264f, 3.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(176, 123).addBox(-0.8251f, -16.3081f, -14.7264f, 3.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-1.3251f, -16.8081f, -13.7264f, 4.0f, 4.0f, 47.0f, new CubeDeformation(0.0f)).texOffs(168, 122).addBox(2.6749f, -16.3081f, -10.7264f, 1.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(0, 93).addBox(2.6749f, -16.8081f, -7.7264f, 1.0f, 4.0f, 41.0f, new CubeDeformation(0.0f)).texOffs(84, 93).addBox(-2.3251f, -16.8081f, -7.7264f, 1.0f, 4.0f, 41.0f, new CubeDeformation(0.0f)).texOffs(0, 51).addBox(-1.3251f, -17.8081f, -7.7264f, 4.0f, 1.0f, 41.0f, new CubeDeformation(0.0f)).texOffs(90, 51).addBox(-1.3251f, -12.8081f, -7.7264f, 4.0f, 1.0f, 41.0f, new CubeDeformation(0.0f)).texOffs(168, 128).addBox(-2.3251f, -16.3081f, -10.7264f, 1.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-0.6749f, -9.2736f, -14.8081f, -1.5708f, 0.0f, 0.0f));
        PartDefinition cube_r1 = AGM4.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(160, 138).addBox(-2.0213f, 0.8213f, -18.5f, 1.0f, 1.4f, 39.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(4.9779f, -12.6667f, 12.7736f, 0.0f, 0.0f, 0.7854f));
        PartDefinition cube_r2 = AGM4.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 138).addBox(0.8213f, -2.0213f, -16.5f, 1.4f, 1.0f, 39.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-3.628f, -12.6667f, 10.7736f, 0.0f, 0.0f, 0.7854f));
        PartDefinition cube_r3 = AGM4.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(80, 138).addBox(-0.5f, -0.7f, -17.5f, 1.0f, 1.4f, 39.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-1.4765f, -16.9495f, 11.7736f, 0.0f, 0.0f, 0.7854f));
        PartDefinition cube_r4 = AGM4.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(102, 0).addBox(-0.9f, -0.5f, -16.5f, 1.4f, 1.0f, 39.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.9678f, -16.8081f, 10.7736f, 0.0f, 0.0f, 0.7854f));
        PartDefinition cube_r5 = AGM4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(168, 116).addBox(-0.5f, -1.5f, -1.5f, 1.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-1.2891f, -14.8081f, -11.9208f, 0.0f, -0.3927f, 0.0f));
        PartDefinition cube_r6 = AGM4.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(168, 110).addBox(-0.5f, -1.5f, -1.5f, 1.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.639f, -14.8081f, -11.9208f, 0.0f, 0.3927f, 0.0f));
        PartDefinition cube_r7 = AGM4.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(168, 93).addBox(-1.5f, -0.5f, -1.5f, 3.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.6749f, -12.844f, -11.9208f, -0.3927f, 0.0f, 0.0f));
        PartDefinition cube_r8 = AGM4.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(156, 46).addBox(-2.0f, -0.5f, -2.0f, 3.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.1749f, -16.9635f, -11.4589f, 0.3927f, 0.0f, 0.0f));
        PartDefinition wing4 = AGM4.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(1.4628f, -1.2314f, -6.6919f));
        PartDefinition cube_r9 = wing4.addOrReplaceChild("cube_r9", CubeListBuilder.create().texOffs(102, 40).addBox(-8.5355f, -0.0066f, 15.75f, 5.0f, 0.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(102, 46).addBox(-7.5355f, -0.0066f, 12.75f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(168, 101).addBox(-6.5355f, -0.0066f, 9.75f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(168, 134).addBox(-5.5355f, -0.0066f, 6.75f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(30, 178).addBox(-4.5355f, -0.0066f, 4.75f, 1.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(102, 49).addBox(-6.5355f, -0.0066f, -11.25f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(140, 49).addBox(-4.5355f, -0.0066f, -14.25f, 1.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(132, 49).addBox(-5.5355f, -0.0066f, -13.25f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-0.7875f, -13.5763f, 18.2156f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing3 = AGM4.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(1.4628f, -1.2314f, -6.6919f));
        PartDefinition cube_r10 = wing3.addOrReplaceChild("cube_r10", CubeListBuilder.create().texOffs(124, 40).addBox(3.5355f, 0.0066f, 15.75f, 5.0f, 0.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(116, 46).addBox(3.5355f, 0.0066f, 12.75f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(168, 104).addBox(3.5355f, 0.0066f, 9.75f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(176, 110).addBox(3.5355f, 0.0066f, 6.75f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(36, 178).addBox(3.5355f, 0.0066f, 4.75f, 1.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(112, 49).addBox(3.5355f, 0.0066f, -11.25f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(140, 50).addBox(3.5355f, 0.0066f, -14.25f, 1.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(6, 178).addBox(3.5355f, 0.0066f, -13.25f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-0.7875f, -13.5763f, 18.2156f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing2 = AGM4.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(1.4628f, -1.2314f, -6.6919f));
        PartDefinition cube_r11 = wing2.addOrReplaceChild("cube_r11", CubeListBuilder.create().texOffs(146, 40).addBox(-3.8536f, 0.6964f, 15.75f, 5.0f, 0.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(130, 46).addBox(-2.8536f, 0.6964f, 12.75f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(168, 107).addBox(-1.8536f, 0.6964f, 9.75f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(176, 113).addBox(-0.8536f, 0.6964f, 6.75f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(42, 178).addBox(0.1464f, 0.6964f, 4.75f, 1.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(122, 49).addBox(-1.8536f, 0.6964f, -11.25f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(144, 50).addBox(0.1464f, 0.6964f, -14.25f, 1.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(14, 178).addBox(-0.8536f, 0.6964f, -13.25f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-4.5953f, -10.7628f, 18.2156f, 0.0f, 0.0f, -0.7854f));
        PartDefinition wing1 = AGM4.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(1.4628f, -1.2314f, -6.6919f));
        PartDefinition cube_r12 = wing1.addOrReplaceChild("cube_r12", CubeListBuilder.create().texOffs(168, 40).addBox(-0.2f, -5.5f, 16.5f, 0.0f, 5.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(176, 116).addBox(-0.2f, -4.5f, 13.5f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(176, 127).addBox(-0.2f, -3.5f, 10.5f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(0, 178).addBox(-0.2f, -2.5f, 7.5f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(48, 178).addBox(-0.2f, -1.5f, 5.5f, 0.0f, 1.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(22, 178).addBox(-0.2f, -3.5f, -10.5f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(52, 178).addBox(-0.2f, -1.5f, -13.5f, 0.0f, 1.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(26, 178).addBox(-0.2f, -2.5f, -12.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.505f, -15.5767f, 17.4656f, 0.0f, 0.0f, 0.7854f));
        return LayerDefinition.create(meshdefinition, 256, 256);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.AGM4.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
