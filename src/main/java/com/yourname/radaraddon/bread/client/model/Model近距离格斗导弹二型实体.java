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

public class Model近距离格斗导弹二型实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_jin_ju_chi_ge_dou_dao_dan_er_xing_shi_ti"), "main");
    public final ModelPart close_missile_2;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model近距离格斗导弹二型实体(ModelPart root) {
        this.close_missile_2 = root.getChild("close_missile_2");
        this.wing1 = this.close_missile_2.getChild("wing1");
        this.wing2 = this.close_missile_2.getChild("wing2");
        this.wing3 = this.close_missile_2.getChild("wing3");
        this.wing4 = this.close_missile_2.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition close_missile_2 = partdefinition.addOrReplaceChild("close_missile_2", CubeListBuilder.create(), PartPose.offsetAndRotation(0.0f, -7.0f, 0.0f, -1.5708f, 0.0f, 0.0f));
        PartDefinition cube_r1 = close_missile_2.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(8, 52).addBox(-1.0f, -1.0f, -15.0f, 2.0f, 2.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(40, 41).addBox(-1.5f, -1.5f, -13.0f, 3.0f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.0f, -2.0f, -8.0f, 4.0f, 4.0f, 37.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 2.0f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing1 = close_missile_2.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 2.0f));
        PartDefinition cube_r2 = wing1.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(32, 45).addBox(0.0f, -8.0f, 25.0f, 0.0f, 6.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(20, 48).addBox(0.0f, -7.0f, 22.0f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(52, 53).addBox(0.0f, -5.0f, 20.0f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(16, 52).addBox(0.0f, -6.0f, -4.0f, 0.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(44, 53).addBox(0.0f, -5.0f, -6.0f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing2 = close_missile_2.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 2.0f));
        PartDefinition cube_r3 = wing2.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(0, 48).addBox(0.0f, 2.0f, 25.0f, 0.0f, 6.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(26, 48).addBox(0.0f, 2.0f, 22.0f, 0.0f, 5.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(32, 55).addBox(0.0f, 2.0f, 20.0f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(40, 53).addBox(0.0f, 2.0f, -4.0f, 0.0f, 4.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(48, 53).addBox(0.0f, 2.0f, -6.0f, 0.0f, 3.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing3 = close_missile_2.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 2.0f));
        PartDefinition cube_r4 = wing3.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(0, 41).addBox(-8.0f, 0.0f, 14.5f, 6.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(0, 45).addBox(-7.0f, 0.0f, 11.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(52, 49).addBox(-5.0f, 0.0f, 9.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(40, 49).addBox(-6.0f, 0.0f, -14.5f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(40, 51).addBox(-5.0f, 0.0f, -16.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 10.5f, 0.0f, 0.0f, 0.7854f));
        PartDefinition wing4 = close_missile_2.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(0.0f, 0.0f, 2.0f));
        PartDefinition cube_r5 = wing4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(20, 41).addBox(2.0f, 0.0f, 14.5f, 6.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)).texOffs(16, 45).addBox(2.0f, 0.0f, 11.5f, 5.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(50, 51).addBox(2.0f, 0.0f, 9.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(8, 48).addBox(2.0f, 0.0f, -14.5f, 4.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)).texOffs(8, 50).addBox(2.0f, 0.0f, -16.5f, 3.0f, 0.0f, 2.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, 0.0f, 10.5f, 0.0f, 0.0f, 0.7854f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.close_missile_2.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
