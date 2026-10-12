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

public class Model空对地导弹二型实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_kong_dui_di_dao_dan_er_xing_shi_ti"), "main");
    public final ModelPart AGM_second;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model空对地导弹二型实体(ModelPart root) {
        this.AGM_second = root.getChild("AGM_second");
        this.wing1 = this.AGM_second.getChild("wing1");
        this.wing2 = this.AGM_second.getChild("wing2");
        this.wing3 = this.AGM_second.getChild("wing3");
        this.wing4 = this.AGM_second.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition AGM_second = partdefinition.addOrReplaceChild("AGM_second", CubeListBuilder.create().texOffs(0, 0).addBox(-0.0018f, -13.9945f, -17.0018f, 4.0f, 4.0f, 47.0f, new CubeDeformation(0.0f)).texOffs(170, 47).addBox(0.4982f, -13.4945f, -18.0018f, 3.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(0, 92).addBox(-1.0018f, -13.9945f, -10.0018f, 1.0f, 4.0f, 40.0f, new CubeDeformation(0.0f)).texOffs(82, 92).addBox(3.9982f, -13.9945f, -10.0018f, 1.0f, 4.0f, 40.0f, new CubeDeformation(0.0f)).texOffs(162, 40).addBox(-1.0018f, -13.4945f, -14.0018f, 1.0f, 3.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(118, 44).addBox(0.4982f, -9.9945f, -14.0018f, 3.0f, 1.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(132, 44).addBox(0.4982f, -14.9945f, -14.0018f, 3.0f, 1.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(164, 92).addBox(3.9982f, -13.4945f, -14.0018f, 1.0f, 3.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 51).addBox(-0.0018f, -14.9945f, -10.0018f, 4.0f, 1.0f, 40.0f, new CubeDeformation(0.0f)).texOffs(88, 51).addBox(-0.0018f, -9.9945f, -10.0018f, 4.0f, 1.0f, 40.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-1.9982f, -5.9982f, -11.9945f, -1.5708f, 0.0f, 0.0f));
        PartDefinition cube_r1 = AGM_second.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(158, 47).addBox(-2.0f, 1.3145f, -0.7484f, 3.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.4982f, -11.9945f, -15.1963f, -0.3927f, 0.0f, 0.0f));
        PartDefinition cube_r2 = AGM_second.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(164, 121).addBox(1.3145f, -1.0f, -0.7484f, 1.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.9982f, -12.4945f, -15.1963f, 0.0f, 0.3927f, 0.0f));
        PartDefinition cube_r3 = AGM_second.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(164, 115).addBox(1.3145f, -1.0f, -0.7484f, 1.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-1.3546f, -12.4945f, -16.5851f, 0.0f, -0.3927f, 0.0f));
        PartDefinition cube_r4 = AGM_second.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(146, 46).addBox(-2.0f, -2.3145f, -0.7484f, 3.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.4982f, -11.9945f, -15.1963f, 0.3927f, 0.0f, 0.0f));
        PartDefinition cube_r5 = AGM_second.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(160, 136).addBox(-3.5355f, -0.7f, 2.5f, 1.0f, 1.4f, 39.0f, new CubeDeformation(0.0f)).texOffs(80, 136).addBox(2.5355f, -0.7f, 2.5f, 1.0f, 1.4f, 39.0f, new CubeDeformation(0.0f)).texOffs(0, 136).addBox(-0.7f, 2.5355f, 2.5f, 1.4f, 1.0f, 39.0f, new CubeDeformation(0.0f)).texOffs(102, 0).addBox(-0.7f, -3.5355f, 2.5f, 1.4f, 1.0f, 39.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.0032f, -11.9894f, -11.5018f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing1 = AGM_second.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(0.0032f, 0.0032f, 9.4945f));
        PartDefinition cube_r6 = wing1.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(170, 112).addBox(3.5355f, 0.0f, 13.5f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(102, 40).addBox(3.5355f, 0.0f, 15.5f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(134, 43).addBox(3.5355f, 0.0f, 19.5f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(164, 127).addBox(3.5355f, 0.0f, 33.5f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(118, 49).addBox(3.5355f, 0.0f, 36.5f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(102, 48).addBox(3.5355f, 0.0f, 38.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.0f, -11.9926f, -20.9963f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing2 = AGM_second.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(0.0032f, 0.0032f, 9.4945f));
        PartDefinition cube_r7 = wing2.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(172, 103).addBox(0.0f, -5.5355f, 13.5f, 0.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(164, 99).addBox(0.0f, -7.5355f, 15.5f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(172, 114).addBox(0.0f, -6.5355f, 19.5f, 0.0f, 3.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(170, 107).addBox(0.0f, -5.5355f, 33.5f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(172, 40).addBox(0.0f, -7.5355f, 36.5f, 0.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(164, 107).addBox(0.0f, -8.5355f, 38.5f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.0f, -11.9926f, -20.9963f, 0.0f, 0.0f, -0.7854f));
        PartDefinition wing3 = AGM_second.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(0.0032f, 0.0032f, 9.4945f));
        PartDefinition cube_r8 = wing3.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(172, 99).addBox(3.5355f, 0.0f, -13.75f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(102, 44).addBox(3.5355f, 0.0f, -11.75f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(142, 50).addBox(3.5355f, 0.0f, -7.75f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(164, 130).addBox(3.5355f, 0.0f, 6.25f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(130, 49).addBox(3.5355f, 0.0f, 9.25f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(134, 40).addBox(3.5355f, 0.0f, 11.25f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.0f, -11.9926f, 6.2537f, 0.0f, 0.0f, -0.7854f));
        PartDefinition wing4 = AGM_second.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(0.0032f, 0.0032f, 9.4945f));
        PartDefinition cube_r9 = wing4.addOrReplaceChild("cube_r9", CubeListBuilder.create().texOffs(172, 101).addBox(-5.5355f, 0.0f, -13.75f, 2.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(118, 40).addBox(-7.5355f, 0.0f, -11.75f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(150, 42).addBox(-6.5355f, 0.0f, -7.75f, 3.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(164, 133).addBox(-5.5355f, 0.0f, 6.25f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(150, 40).addBox(-7.5355f, 0.0f, 9.25f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(146, 43).addBox(-8.5355f, 0.0f, 11.25f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(2.0f, -11.9926f, 6.2537f, 0.0f, 0.0f, -0.7854f));
        return LayerDefinition.create(meshdefinition, 256, 256);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.AGM_second.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
