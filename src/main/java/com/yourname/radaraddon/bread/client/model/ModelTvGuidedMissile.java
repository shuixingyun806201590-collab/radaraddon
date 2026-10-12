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

public class ModelTvGuidedMissile<T extends Entity> extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(new ResourceLocation("radaraddon", "tv_guided_missile"), "main");
    public final ModelPart TV_guided_missile;
    public final ModelPart wing1;
    public final ModelPart wing2;
    public final ModelPart wing3;
    public final ModelPart wing4;

    public ModelTvGuidedMissile(ModelPart root) {
        this.TV_guided_missile = root.getChild("TV_guided_missile");
        this.wing1 = this.TV_guided_missile.getChild("wing1");
        this.wing2 = this.TV_guided_missile.getChild("wing2");
        this.wing3 = this.TV_guided_missile.getChild("wing3");
        this.wing4 = this.TV_guided_missile.getChild("wing4");
    }

    public static LayerDefinition createBodyLayer() {
            MeshDefinition meshdefinition = new MeshDefinition();
            PartDefinition partdefinition = meshdefinition.getRoot();
    
            PartDefinition TV_guided_missile = partdefinition.addOrReplaceChild("TV_guided_missile", CubeListBuilder.create().texOffs(90, 47).addBox(-4.6097F, -3.1608F, -10.0148F, 1.0F, 4.0F, 34.0F, new CubeDeformation(0.0F))
            .texOffs(66, 131).addBox(-4.6097F, -2.1608F, -17.0148F, 1.0F, 2.0F, 7.0F, new CubeDeformation(0.0F))
            .texOffs(134, 33).addBox(-9.6097F, -2.1608F, -17.0148F, 1.0F, 2.0F, 7.0F, new CubeDeformation(0.0F))
            .texOffs(0, 0).addBox(-8.6097F, -3.1608F, -19.0148F, 4.0F, 4.0F, 43.0F, new CubeDeformation(0.0F))
            .texOffs(150, 33).addBox(-8.6097F, -2.6608F, -20.7148F, 4.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
            .texOffs(90, 85).addBox(-9.6097F, -3.1608F, -10.0148F, 1.0F, 4.0F, 34.0F, new CubeDeformation(0.0F))
            .texOffs(0, 47).addBox(-8.6097F, -4.1608F, -17.0148F, 4.0F, 1.0F, 41.0F, new CubeDeformation(0.0F))
            .texOffs(0, 89).addBox(-8.6097F, 0.8392F, -17.0148F, 4.0F, 1.0F, 41.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-1.1608F, 0.0148F, -6.6097F, 0.0F, 1.5708F, 1.5708F));
    
            PartDefinition cube_r1 = TV_guided_missile.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(66, 156).addBox(-2.0213F, 0.8213F, -11.5F, 1.0F, 1.4F, 32.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-2.3068F, 0.9806F, 3.4852F, 0.0F, 0.0F, 0.7854F));
    
            PartDefinition cube_r2 = TV_guided_missile.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(90, 123).addBox(0.8213F, -2.0213F, -9.5F, 1.4F, 1.0F, 32.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-10.9127F, 0.9806F, 1.4852F, 0.0F, 0.0F, 0.7854F));
    
            PartDefinition cube_r3 = TV_guided_missile.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(0, 131).addBox(-0.5F, -0.7F, -10.5F, 1.0F, 1.4F, 32.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-8.7612F, -3.3022F, 2.4852F, 0.0F, 0.0F, 0.7854F));
    
            PartDefinition cube_r4 = TV_guided_missile.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(94, 0).addBox(-0.9F, -0.5F, -9.5F, 1.4F, 1.0F, 32.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-4.3169F, -3.1608F, 1.4852F, 0.0F, 0.0F, 0.7854F));
    
            PartDefinition cube_r5 = TV_guided_missile.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(66, 146).addBox(-2.025F, -1.5F, -1.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.001F)), PartPose.offsetAndRotation(-6.5847F, 0.2292F, -19.595F, -0.3927F, 0.0F, 0.0F));
    
            PartDefinition cube_r6 = TV_guided_missile.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(66, 140).addBox(-1.975F, -0.5F, -1.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.001F)), PartPose.offsetAndRotation(-6.6347F, -2.5508F, -19.595F, 0.3927F, 0.0F, 0.0F));
    
            PartDefinition cube_r7 = TV_guided_missile.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(94, 36).addBox(-8.5F, 0.0F, -1.5F, 17.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(6.982F, 1.2948F, 5.6239F, 0.0F, -0.3927F, 0.0F));
    
            PartDefinition cube_r8 = TV_guided_missile.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(94, 33).addBox(-8.5F, 0.0F, -1.5F, 17.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-20.2015F, 1.2948F, 5.6239F, 0.0F, 0.3927F, 0.0F));
    
            PartDefinition cube_r9 = TV_guided_missile.addOrReplaceChild("cube_r9", CubeListBuilder.create().texOffs(156, 123).addBox(-2.0F, 0.5F, -4.0F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F))
            .texOffs(112, 39).addBox(-2.0F, 0.5F, -2.0F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-1.9533F, 0.0665F, 1.9852F, 0.0F, 0.0F, 0.3927F));
    
            PartDefinition cube_r10 = TV_guided_missile.addOrReplaceChild("cube_r10", CubeListBuilder.create().texOffs(78, 152).addBox(-1.0F, 0.0F, -3.0F, 3.0F, 1.0F, 2.0F, new CubeDeformation(0.0F))
            .texOffs(94, 39).addBox(-2.0F, 0.0F, -1.0F, 4.0F, 1.0F, 5.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-11.0748F, 0.5285F, 0.9852F, 0.0F, 0.0F, -0.3927F));
    
            PartDefinition wing1 = TV_guided_missile.addOrReplaceChild("wing1", CubeListBuilder.create(), PartPose.offset(1.4537F, 2.7301F, 2.9313F));
    
            PartDefinition cube_r11 = wing1.addOrReplaceChild("cube_r11", CubeListBuilder.create().texOffs(156, 126).addBox(-0.2F, -3.5F, 16.5F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
            .texOffs(82, 131).addBox(-0.2F, -5.5F, 19.5F, 0.0F, 5.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-5.7705F, -5.8908F, -1.446F, 0.0F, 0.0F, 0.7854F));
    
            PartDefinition wing2 = TV_guided_missile.addOrReplaceChild("wing2", CubeListBuilder.create(), PartPose.offset(-2.9907F, 2.5886F, 3.9313F));
    
            PartDefinition cube_r12 = wing2.addOrReplaceChild("cube_r12", CubeListBuilder.create().texOffs(130, 42).addBox(-5.5F, 0.0F, 18.5F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F))
            .texOffs(150, 38).addBox(-3.5F, 0.0F, 15.5F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-5.7705F, -5.8908F, -1.446F, 0.0F, 0.0F, 0.7854F));
    
            PartDefinition wing3 = TV_guided_missile.addOrReplaceChild("wing3", CubeListBuilder.create(), PartPose.offset(-5.1422F, 6.8715F, 2.9313F));
    
            PartDefinition cube_r13 = wing3.addOrReplaceChild("cube_r13", CubeListBuilder.create().texOffs(82, 139).addBox(1.5213F, -1.0213F, 19.5F, 0.0F, 5.0F, 3.0F, new CubeDeformation(0.0F))
            .texOffs(132, 156).addBox(1.5213F, -1.0213F, 16.5F, 0.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-5.7705F, -5.8908F, -1.446F, 0.0F, 0.0F, 0.7854F));
    
            PartDefinition wing4 = TV_guided_missile.addOrReplaceChild("wing4", CubeListBuilder.create(), PartPose.offset(3.4637F, 6.8715F, 4.9313F));
    
            PartDefinition cube_r14 = wing4.addOrReplaceChild("cube_r14", CubeListBuilder.create().texOffs(66, 152).addBox(-1.0213F, 1.5213F, 17.5F, 3.0F, 0.0F, 3.0F, new CubeDeformation(0.0F))
            .texOffs(146, 42).addBox(-1.0213F, 1.5213F, 20.5F, 5.0F, 0.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(-5.7705F, -5.8908F, -4.446F, 0.0F, 0.0F, 0.7854F));
    
            return LayerDefinition.create(meshdefinition, 256, 256);
        }
    
        @Override
        public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    
        }
    
        @Override
        public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
            TV_guided_missile.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
        }
    }
