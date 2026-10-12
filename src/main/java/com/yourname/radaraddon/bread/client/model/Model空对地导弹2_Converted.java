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

public class Model空对地导弹2_Converted<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_kong_dui_di_dao_dan_2_converted"), "main");
    public final ModelPart AGM2;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model空对地导弹2_Converted(ModelPart root) {
        this.AGM2 = root.getChild("AGM2");
        this.wing1 = this.AGM2.getChild("wing1");
        this.wing2 = this.AGM2.getChild("wing2");
        this.wing3 = this.AGM2.getChild("wing3");
        this.wing4 = this.AGM2.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition AGM2 = partdefinition.addOrReplaceChild("AGM2", CubeListBuilder.create(), PartPose.offsetAndRotation(-1.5f, -4.1522f, -16.5711f, -1.5708f, 0.7854f, 0.0f));
        PartDefinition cube_r1 = AGM2.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(34, 92).addBox(-1.0f, 1.5f, -20.0f, 2.0f, 0.5f, 3.0f, new CubeDeformation(0.0f)).texOffs(24, 92).addBox(-1.0f, -2.0f, -20.0f, 2.0f, 0.5f, 3.0f, new CubeDeformation(0.0f)).texOffs(92, 80).addBox(-2.0f, -1.0f, -20.0f, 0.5f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(58, 87).addBox(-2.5f, -1.5f, -17.0f, 1.0f, 3.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(82, 31).addBox(-1.5f, 1.5f, -17.0f, 3.0f, 1.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(44, 84).addBox(1.5f, -1.5f, -17.0f, 1.0f, 3.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(82, 24).addBox(-1.5f, -2.5f, -17.0f, 3.0f, 1.0f, 6.0f, new CubeDeformation(0.0f)).texOffs(92, 38).addBox(-1.0f, -1.0f, -22.0f, 2.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(76, 41).addBox(-1.5f, -1.5f, -21.0f, 3.0f, 3.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(34, 58).addBox(2.5f, -1.5f, -1.0f, 1.0f, 3.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(38, 41).addBox(-1.5f, 2.5f, -1.0f, 3.0f, 1.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(22, 77).addBox(-3.5f, -2.5f, 15.0f, 1.0f, 5.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(68, 69).addBox(-2.5f, 2.5f, 15.0f, 5.0f, 1.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(0, 77).addBox(2.5f, -2.5f, 15.0f, 1.0f, 5.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(68, 58).addBox(-2.5f, -3.5f, 15.0f, 5.0f, 1.0f, 10.0f, new CubeDeformation(0.0f)).texOffs(0, 58).addBox(-3.5f, -1.5f, -1.0f, 1.0f, 3.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(0, 41).addBox(-1.5f, -3.5f, -1.0f, 3.0f, 1.0f, 16.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.5f, -2.5f, -11.0f, 5.0f, 5.0f, 36.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-10.6569f, -12.7782f, 3.1522f, 0.0f, 0.0f, 0.0f));
        PartDefinition cube_r2 = AGM2.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(44, 93).addBox(-0.25f, -1.0f, -1.5f, 0.5f, 2.0f, 3.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-8.9069f, -12.7782f, -15.3478f, 0.0f, 0.0f, -3.1416f));
        PartDefinition wing1 = AGM2.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(0.0f, -2.0711f, -1.8478f));
        PartDefinition cube_r3 = wing1.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(72, 95).addBox(0.0f, -4.5f, 5.0f, 0.0f, 1.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(52, 93).addBox(0.0f, -5.5f, 7.0f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(8, 92).addBox(0.0f, -6.5f, 10.0f, 0.0f, 3.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(86, 91).addBox(0.0f, -7.5f, 14.0f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(82, 0).addBox(0.0f, -8.5f, 18.0f, 0.0f, 5.0f, 7.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-10.6569f, -10.7071f, 5.0f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing2 = AGM2.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(0.0f, -2.0711f, -1.8478f));
        PartDefinition cube_r4 = wing2.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(76, 95).addBox(0.0f, 3.5f, 5.0f, 0.0f, 1.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(94, 91).addBox(0.0f, 3.5f, 7.0f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(16, 92).addBox(0.0f, 3.5f, 10.0f, 0.0f, 3.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 92).addBox(0.0f, 3.5f, 14.0f, 0.0f, 4.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(82, 12).addBox(0.0f, 3.5f, 18.0f, 0.0f, 5.0f, 7.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-10.6569f, -10.7071f, 5.0f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing3 = AGM2.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(0.0f, -2.0711f, -1.8478f));
        PartDefinition cube_r5 = wing3.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(92, 56).addBox(3.5f, 0.0f, 5.0f, 1.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(58, 84).addBox(3.5f, 0.0f, 7.0f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(72, 91).addBox(3.5f, 0.0f, 10.0f, 3.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(72, 87).addBox(3.5f, 0.0f, 14.0f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(68, 80).addBox(3.5f, 0.0f, 18.0f, 5.0f, 0.0f, 7.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-10.6569f, -10.7071f, 5.0f, 0.0f, 0.0f, 0.0f));
        PartDefinition wing4 = AGM2.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(0.0f, -2.0711f, -1.8478f));
        PartDefinition cube_r6 = wing4.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(92, 54).addBox(-4.5f, 0.0f, 5.0f, 1.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(82, 38).addBox(-5.5f, 0.0f, 7.0f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(88, 87).addBox(-6.5f, 0.0f, 10.0f, 3.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(76, 54).addBox(-7.5f, 0.0f, 14.0f, 4.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(44, 77).addBox(-8.5f, 0.0f, 18.0f, 5.0f, 0.0f, 7.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(-10.6569f, -10.7071f, 5.0f, 0.0f, 0.0f, 0.0f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.AGM2.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
