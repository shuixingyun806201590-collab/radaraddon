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

public class Model空对地导弹1_Converted<T extends Entity>
extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "model_kong_dui_di_dao_dan_1_converted"), "main");
    public final ModelPart AGM1;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public Model空对地导弹1_Converted(ModelPart root) {
        this.AGM1 = root.getChild("AGM1");
        this.wing1 = this.AGM1.getChild("wing1");
        this.wing2 = this.AGM1.getChild("wing2");
        this.wing3 = this.AGM1.getChild("wing3");
        this.wing4 = this.AGM1.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition AGM1 = partdefinition.addOrReplaceChild("AGM1", CubeListBuilder.create(), PartPose.offsetAndRotation(-0.1884f, -7.6124f, -1.4238f, -1.5708f, -0.7854f, 0.0f));
        PartDefinition cube_r1 = AGM1.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(100, 21).addBox(-1.0f, 1.5f, -20.75f, 2.0f, 0.5f, 3.0f, new CubeDeformation(0.0f)).texOffs(82, 99).addBox(-1.0f, -2.0f, -20.75f, 2.0f, 0.5f, 3.0f, new CubeDeformation(0.0f)).texOffs(42, 103).addBox(1.5f, -1.0f, -20.75f, 0.5f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(102, 98).addBox(-2.0f, -1.0f, -20.75f, 0.5f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(18, 95).addBox(-2.5f, -1.5f, -17.75f, 1.0f, 3.0f, 8.0f, new CubeDeformation(0.0f)).texOffs(78, 24).addBox(-1.5f, 1.5f, -17.75f, 3.0f, 1.0f, 8.0f, new CubeDeformation(0.0f)).texOffs(0, 95).addBox(1.5f, -1.5f, -17.75f, 1.0f, 3.0f, 8.0f, new CubeDeformation(0.0f)).texOffs(78, 15).addBox(-1.5f, -2.5f, -17.75f, 3.0f, 1.0f, 8.0f, new CubeDeformation(0.0f)).texOffs(20, 106).addBox(-1.0f, -1.0f, -22.75f, 2.0f, 2.0f, 1.0f, new CubeDeformation(0.0f)).texOffs(78, 0).addBox(-1.5f, -1.5f, -21.75f, 3.0f, 3.0f, 12.0f, new CubeDeformation(0.0f)).texOffs(54, 66).addBox(2.5f, -1.5f, -1.75f, 1.0f, 3.0f, 26.0f, new CubeDeformation(0.0f)).texOffs(58, 39).addBox(-1.5f, 2.5f, -1.75f, 3.0f, 1.0f, 26.0f, new CubeDeformation(0.0f)).texOffs(0, 66).addBox(-3.5f, -1.5f, -1.75f, 1.0f, 3.0f, 26.0f, new CubeDeformation(0.0f)).texOffs(0, 39).addBox(-1.5f, -3.5f, -1.75f, 3.0f, 1.0f, 26.0f, new CubeDeformation(0.0f)).texOffs(0, 0).addBox(-2.5f, -2.5f, -9.75f, 5.0f, 5.0f, 34.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(1.14f, -0.8736f, 7.3624f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing1 = AGM1.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(-4.275f, 3.276f, 1.8285f));
        PartDefinition cube_r2 = wing1.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(8, 106).addBox(0.0f, -4.5f, 0.25f, 0.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(102, 103).addBox(0.0f, -5.5f, 3.25f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(50, 103).addBox(0.0f, -6.5f, 6.25f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(100, 25).addBox(0.0f, -7.5f, 9.25f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(92, 95).addBox(0.0f, -8.5f, 12.25f, 0.0f, 5.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(66, 99).addBox(0.0f, -8.5f, 20.25f, 0.0f, 5.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.4149f, -4.1496f, 5.5339f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing2 = AGM1.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(-4.275f, 3.276f, 1.8285f));
        PartDefinition cube_r3 = wing2.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(14, 106).addBox(0.0f, 3.5f, 0.25f, 0.0f, 1.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(88, 105).addBox(0.0f, 3.5f, 3.25f, 0.0f, 2.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(82, 103).addBox(0.0f, 3.5f, 6.25f, 0.0f, 3.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(36, 100).addBox(0.0f, 3.5f, 9.25f, 0.0f, 4.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(56, 99).addBox(0.0f, 3.5f, 12.25f, 0.0f, 5.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(74, 99).addBox(0.0f, 3.5f, 20.25f, 0.0f, 5.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.4149f, -4.1496f, 5.5339f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing3 = AGM1.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(-4.275f, 3.276f, 1.8285f));
        PartDefinition cube_r4 = wing3.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(94, 105).addBox(3.5f, 0.0f, 0.25f, 1.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(42, 100).addBox(3.5f, 0.0f, 3.25f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(100, 15).addBox(3.5f, 0.0f, 6.25f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(98, 33).addBox(3.5f, 0.0f, 9.25f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(78, 33).addBox(3.5f, 0.0f, 12.25f, 5.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(56, 95).addBox(3.5f, 0.0f, 20.25f, 5.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.4149f, -4.1496f, 5.5339f, 0.0f, 0.0f, 1.5708f));
        PartDefinition wing4 = AGM1.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(-4.275f, 3.276f, 1.8285f));
        PartDefinition cube_r5 = wing4.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(0, 106).addBox(-4.5f, 0.0f, 0.25f, 1.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(102, 95).addBox(-5.5f, 0.0f, 3.25f, 2.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(100, 18).addBox(-6.5f, 0.0f, 6.25f, 3.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(98, 36).addBox(-7.5f, 0.0f, 9.25f, 4.0f, 0.0f, 3.0f, new CubeDeformation(0.0f)).texOffs(36, 95).addBox(-8.5f, 0.0f, 12.25f, 5.0f, 0.0f, 5.0f, new CubeDeformation(0.0f)).texOffs(74, 95).addBox(-8.5f, 0.0f, 20.25f, 5.0f, 0.0f, 4.0f, new CubeDeformation(0.0f)), PartPose.offsetAndRotation(5.4149f, -4.1496f, 5.5339f, 0.0f, 0.0f, 1.5708f));
        return LayerDefinition.create(meshdefinition, 128, 128);
    }

    @Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
        this.AGM1.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }

    @Override
	public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }
}
