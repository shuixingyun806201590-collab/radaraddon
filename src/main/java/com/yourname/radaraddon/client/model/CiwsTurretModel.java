package com.yourname.radaraddon.client.model;

import com.yourname.radaraddon.RadarAddonMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 面包军火库 {@code Model近防炮}：{@code base} 只跟方块朝向，不随跟踪转；
 * {@code yaw} → {@code pitch} → {@code gun}（转管）。
 */
public class CiwsTurretModel {

    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(new ResourceLocation(RadarAddonMod.MOD_ID, "ciws_turret"), "main");

    /** 面包开火动画 0.25s 转 -180° → 每 tick -36° */
    private static final float GUN_SPIN_DEG_PER_TICK = -36f;

    private final ModelPart all;
    private final ModelPart base;
    private final ModelPart yaw;
    private final ModelPart pitch;
    private final ModelPart gun;

    public CiwsTurretModel(ModelPart root) {
        this.all = root.getChild("all");
        this.base = this.all.getChild("base");
        this.yaw = this.all.getChild("yaw");
        this.pitch = this.yaw.getChild("pitch");
        this.gun = this.pitch.getChild("gun");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        PartDefinition all = partdefinition.addOrReplaceChild("all", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));
        all.addOrReplaceChild("base",
                CubeListBuilder.create()
                        .texOffs(0, 75).addBox(-11.0F, -12.0F, -11.0F, 22.0F, 6.0F, 22.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 0).addBox(-16.0F, -6.0F, -16.0F, 32.0F, 6.0F, 32.0F, new CubeDeformation(0.0F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        PartDefinition yaw = all.addOrReplaceChild("yaw",
                CubeListBuilder.create()
                        .texOffs(88, 78).addBox(-15.0F, -30.0F, -9.0F, 4.0F, 18.0F, 18.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 103).addBox(11.0F, -30.0F, -9.0F, 4.0F, 18.0F, 18.0F, new CubeDeformation(0.0F)),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        yaw.addOrReplaceChild("cube_r1",
                CubeListBuilder.create().texOffs(88, 114).addBox(-2.0F, -2.0F, -9.0F, 4.0F, 6.0F, 18.0F, new CubeDeformation(0.0F)),
                PartPose.offsetAndRotation(-12.1716F, -12.0F, 0.0F, 0.0F, 0.0F, -0.7854F));
        yaw.addOrReplaceChild("cube_r2",
                CubeListBuilder.create().texOffs(44, 103).addBox(-2.0F, -3.0F, -9.0F, 4.0F, 6.0F, 18.0F, new CubeDeformation(0.0F)),
                PartPose.offsetAndRotation(11.4645F, -11.2929F, 0.0F, 0.0F, 0.0F, 0.7854F));
        PartDefinition pitch = yaw.addOrReplaceChild("pitch",
                CubeListBuilder.create()
                        .texOffs(132, 134).addBox(-5.0F, -4.5F, -14.0F, 10.0F, 10.0F, 3.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 38).addBox(-9.0F, -6.5F, -11.0F, 18.0F, 14.0F, 23.0F, new CubeDeformation(0.0F))
                        .texOffs(88, 38).addBox(-7.0F, -32.5F, -6.0F, 14.0F, 26.0F, 14.0F, new CubeDeformation(0.0F))
                        .texOffs(44, 127).addBox(-16.0F, -2.5F, -5.0F, 7.0F, 7.0F, 10.0F, new CubeDeformation(0.0F))
                        .texOffs(128, 0).addBox(9.0F, -2.5F, -5.0F, 7.0F, 7.0F, 10.0F, new CubeDeformation(0.0F))
                        .texOffs(128, 17).addBox(-3.5F, -3.0F, -23.0F, 7.0F, 7.0F, 9.0F, new CubeDeformation(0.3F))
                        .texOffs(0, 6).addBox(8.0F, -22.5F, -4.0F, 4.0F, 4.0F, 10.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 6).addBox(8.0F, -16.5F, -4.0F, 4.0F, 4.0F, 10.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 20).addBox(6.5F, -18.5F, -1.0F, 5.0F, 2.0F, 4.0F, new CubeDeformation(0.0F)),
                PartPose.offset(0.0F, -24.5F, 0.0F));
        pitch.addOrReplaceChild("gun",
                CubeListBuilder.create()
                        .texOffs(132, 78).addBox(-2.8F, -2.8F, -5.5833F, 3.0F, 3.0F, 11.0F, new CubeDeformation(-0.5F))
                        .texOffs(132, 78).addBox(-2.8F, -0.2F, -5.5833F, 3.0F, 3.0F, 11.0F, new CubeDeformation(-0.5F))
                        .texOffs(132, 78).addBox(-0.2F, -2.8F, -5.5833F, 3.0F, 3.0F, 11.0F, new CubeDeformation(-0.5F))
                        .texOffs(132, 78).addBox(-0.2F, -0.2F, -5.5833F, 3.0F, 3.0F, 11.0F, new CubeDeformation(-0.5F))
                        .texOffs(168, 97).addBox(-3.5F, -3.5F, -2.5833F, 7.0F, 7.0F, 4.0F, new CubeDeformation(-1.0F))
                        .texOffs(78, 138).addBox(-3.5F, -3.5F, 4.4167F, 7.0F, 7.0F, 5.0F, new CubeDeformation(-0.5F)),
                PartPose.offset(0.0F, 0.5F, -31.4167F));
        return LayerDefinition.create(meshdefinition, 256, 256);
    }

    public void setupAnim(float yawRad, float pitchRad, boolean firing, float fireAge, float facingYawRad) {
        // BER 已 scale(-1,-1,1)（= R_z(180°)）。MobRenderer 是先 R_y(180−yaw) 再 scale；
        // 骨骼 yRot 加在 scale 之后，等价于 R_y(−α)*S，所以 α = yaw−π 才和射击方向同侧。
        // 上一版写成 π−yaw，跟踪时左右是反的，看起来像炮口还反、还要绕远路。
        this.base.yRot = facingYawRad - (float) Math.PI;
        this.yaw.yRot = yawRad - (float) Math.PI;
        this.pitch.xRot = pitchRad;
        this.gun.zRot = firing ? fireAge * Mth.DEG_TO_RAD * GUN_SPIN_DEG_PER_TICK : 0f;
    }

    public void renderToBuffer(PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay,
                               float red, float green, float blue, float alpha) {
        all.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
    }
}
