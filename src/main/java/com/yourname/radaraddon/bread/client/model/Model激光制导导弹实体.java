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

public class Model激光制导导弹实体<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_ji_guang_zhi_dao_dao_dan_shi_ti"), "main");
    public final ModelPart bb_main;

    public Model激光制导导弹实体(ModelPart root) {
        this.bb_main = root.getChild("bb_main");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition bb_main = partdefinition.addOrReplaceChild("bb_main", CubeListBuilder.create(), PartPose.offset(0.0f, 24.0f, 0.0f));
        PartDefinition cube_r1 = bb_main.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(50, 54).addBox(-1.7f, -1.7f, -21.125f, 3.4f, 3.4f, 0.5f, new CubeDeformation(0.0f)).texOffs(38, 0).addBox(-2.2f, -2.2f, -20.625f, 4.4f, 4.4f, 9.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.6f, -2.6f, 11.375f, 5.2f, 5.2f, 14.0f, new CubeDeformation(0.0f)).texOffs(0, 38).addBox(-2.3f, -2.3f, -11.625f, 4.6f, 4.6f, 9.0f, new CubeDeformation(0.0f)).texOffs(38, 22).addBox(-6.5f, 0.0f, 16.375f, 4.0f, 0.0f, 9.0f, new CubeDeformation(0.0f)).texOffs(46, 49).addBox(-5.5f, 0.0f, 11.375f, 3.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(38, 13).addBox(2.5f, 0.0f, 16.375f, 4.0f, 0.0f, 9.0f, new CubeDeformation(0.0f)).texOffs(46, 44).addBox(2.5f, 0.0f, 11.375f, 3.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(0, 52).addBox(0.0f, 2.5f, 11.375f, 0.0f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(46, 31).addBox(0.0f, 2.5f, 16.375f, 0.0f, 4.0f, 9.0f, new CubeDeformation(0.0f)).texOffs(44, 34).addBox(0.0f, -4.3f, -8.625f, 0.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(22, 52).addBox(0.0f, 2.3f, -7.625f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(38, 51).addBox(-4.3f, 0.0f, -8.625f, 2.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(38, 54).addBox(-5.3f, 0.0f, -7.625f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(10, 52).addBox(2.3f, 0.0f, -7.625f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(38, 37).addBox(2.3f, 0.0f, -8.625f, 2.0f, 0.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(44, 31).addBox(0.0f, 2.3f, -8.625f, 0.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(38, 31).addBox(0.0f, -5.3f, -7.625f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(28, 51).addBox(0.0f, -5.5f, 11.375f, 0.0f, 3.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(28, 38).addBox(0.0f, -6.5f, 16.375f, 0.0f, 4.0f, 9.0f, new CubeDeformation(0.0f)).texOffs(0, 19).addBox(-2.5f, -2.5f, -2.625f, 5.0f, 5.0f, 14.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(0.0f, -7.2929f, -0.375f, -1.5708f, 0.7854f, 0.0f));
        return LayerDefinition.create(meshdefinition, 64, 64);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.bb_main.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
