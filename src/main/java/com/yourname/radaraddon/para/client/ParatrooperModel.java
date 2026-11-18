package com.yourname.radaraddon.para.client;

import com.yourname.radaraddon.para.ParaCarrierEntity;
import com.yourname.radaraddon.para.ParatrooperEntity;
import net.minecraft.client.model.HumanoidModel;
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
 * PA-1 (card 1-1): our own paratrooper (WW2 airborne look, not the crewman, not the campaign soldier) with a villager's face (the
 * game's own villager head, {@link ParaVillagerHeadLayer}): steel pot helmet with a brim and chin straps, jump jacket with
 * slanted chest pockets, web belt with pouches, trousers with cargo pockets, laced jump boots; the T-5 pack is the PC-7 layer
 * (worn in the chest slot). Humanoid skeleton: walking / looking / riding come from {@link HumanoidModel}. On the cabin carrier
 * (he is its passenger but walks / climbs, not sits) the carrier's walk along the cabin drives the legs (ParaWalkAnim) and
 * its synced action the ladder pose. Texture 128x64
 * painted by tools/ai/para/gen_paratrooper_texture.py, whose UV map must match the boxes here. Client only. Top-level.
 */
public final class ParatrooperModel extends HumanoidModel<ParatrooperEntity> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(new ResourceLocation("radaraddon", "paratrooper"), "main");
    public static final ModelLayerLocation VILLAGER_HEAD = new ModelLayerLocation(new ResourceLocation("radaraddon", "paratrooper"), "villager_head");

    public ParatrooperModel(ModelPart root) {
        super(root);
    }

    @Override
    public void setupAnim(ParatrooperEntity t, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
        byte act = t.getVehicle() instanceof ParaCarrierEntity c ? c.action() : -1;
        if (act >= 0) {
            riding = false;
            // the carrier moves him: the legs swing with the carrier's own walk along the cabin floor (ParatrooperEntity
            // .updateWalkAnimation, user 11-18), still while it stands (queue, door); the ladder has its own pose below
            if (act == ParaCarrierEntity.ACT_CLIMB) limbSwingAmount = 0F;
        }
        super.setupAnim(t, limbSwing, limbSwingAmount, age, headYaw, headPitch);
        if (act == ParaCarrierEntity.ACT_CLIMB) {
            // hand over hand up / down the ladder, the feet stepping with them, head up to the hatch
            float s = Mth.sin(age * 0.55F);
            rightArm.xRot = -2.6F + s * 0.45F;
            leftArm.xRot = -2.6F - s * 0.45F;
            rightArm.zRot = 0.08F;
            leftArm.zRot = -0.08F;
            rightArm.yRot = 0F;
            leftArm.yRot = 0F;
            rightLeg.xRot = -0.55F - s * 0.45F;
            leftLeg.xRot = -0.55F + s * 0.45F;
            head.xRot = -0.25F;
            hat.copyFrom(head);
        }
        ParatrooperPoses.apply(this, t, age);
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        // head = a bare pivot for the helmet parts; the face is the villager head drawn by ParaVillagerHeadLayer
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
        // steel pot: the humanoid "hat" shell (top + upper sides painted, lower part transparent but for the chin straps)
        root.addOrReplaceChild("hat",
                CubeListBuilder.create().texOffs(96, 0).addBox(-4F, -10F, -4F, 8, 10, 8, new CubeDeformation(0.6F)), PartPose.ZERO);
        head.addOrReplaceChild("brim",
                CubeListBuilder.create().texOffs(0, 32).addBox(-5F, -7.4F, -5F, 10, 1, 10), PartPose.ZERO);
        head.addOrReplaceChild("crown",
                CubeListBuilder.create().texOffs(88, 20).addBox(-3.5F, -11.4F, -3.5F, 7, 1, 7), PartPose.ZERO);

        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(16, 16).addBox(-4F, 0F, -2F, 8, 12, 4), PartPose.ZERO);
        body.addOrReplaceChild("pockets", CubeListBuilder.create()
                .texOffs(40, 32).addBox(-3.6F, 2.2F, -2.8F, 3, 3, 1)
                .texOffs(40, 32).mirror().addBox(0.6F, 2.2F, -2.8F, 3, 3, 1), PartPose.ZERO);
        body.addOrReplaceChild("belt",
                CubeListBuilder.create().texOffs(88, 30).addBox(-4F, 9.5F, -2F, 8, 2, 4, new CubeDeformation(0.3F)), PartPose.ZERO);
        body.addOrReplaceChild("pouches", CubeListBuilder.create()
                .texOffs(72, 32).addBox(-3.6F, 9.3F, -3.1F, 2, 2, 1)
                .texOffs(72, 32).addBox(-1F, 9.3F, -3.1F, 2, 2, 1)
                .texOffs(72, 32).addBox(1.6F, 9.3F, -3.1F, 2, 2, 1), PartPose.ZERO);

        root.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(40, 16).addBox(-3F, -2F, -2F, 4, 12, 4), PartPose.offset(-5F, 2F, 0F));
        root.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(32, 48).addBox(-1F, -2F, -2F, 4, 12, 4), PartPose.offset(5F, 2F, 0F));
        PartDefinition rl = root.addOrReplaceChild("right_leg",
                CubeListBuilder.create().texOffs(0, 16).addBox(-2F, 0F, -2F, 4, 12, 4), PartPose.offset(-1.9F, 12F, 0F));
        PartDefinition ll = root.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(16, 48).addBox(-2F, 0F, -2F, 4, 12, 4), PartPose.offset(1.9F, 12F, 0F));
        rl.addOrReplaceChild("cargo", CubeListBuilder.create().texOffs(48, 32).addBox(-2.9F, 3F, -1.5F, 1, 3, 3), PartPose.ZERO);
        ll.addOrReplaceChild("cargo", CubeListBuilder.create().texOffs(48, 32).mirror().addBox(1.9F, 3F, -1.5F, 1, 3, 3), PartPose.ZERO);
        rl.addOrReplaceChild("boot", CubeListBuilder.create().texOffs(56, 32).addBox(-2F, 8F, -2F, 4, 4, 4, new CubeDeformation(0.25F)), PartPose.ZERO);
        ll.addOrReplaceChild("boot", CubeListBuilder.create().texOffs(56, 32).mirror().addBox(-2F, 8F, -2F, 4, 4, 4, new CubeDeformation(0.25F)), PartPose.ZERO);
        return LayerDefinition.create(mesh, 128, 64);
    }

    public static LayerDefinition createVillagerHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition head = mesh.getRoot().addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 0).addBox(-4F, -10F, -4F, 8, 10, 8), PartPose.ZERO);
        head.addOrReplaceChild("nose",
                CubeListBuilder.create().texOffs(24, 0).addBox(-1F, -1F, -6F, 2, 4, 2), PartPose.offset(0F, -2F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }
}
