package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.CrewMember;
import net.minecraft.client.model.HumanoidModel;
import com.yourname.radaraddon.crew.CrewMoves;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

/**
 * CREW-P1: our own vehicle crewman (own model and art, not the campaign soldier) with a villager's face: the head is the game's
 * own villager head and texture, read at run time from the game (not copied into our jar); ours is a padded crew helmet with
 * three ribs over it, headset
 * cups, goggles pushed up on the brow, one-piece coverall with belt, holster and chest radio. A humanoid skeleton, so walking,
 * looking and the seated (riding) pose come from {@link HumanoidModel}. Our texture 128x64 painted by
 * tools/ai/crew/gen_crew_member_texture.py, whose UV map must match the boxes here. Client only. Top-level.
 */
public final class CrewMemberModel extends HumanoidModel<CrewMember> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(new ResourceLocation("radaraddon", "crew_member"), "main");

    /** The vanilla villager head + nose with the vanilla UV layout (64x64 villager texture), posed from {@link #head}. */
    public static final ModelLayerLocation VILLAGER_HEAD = new ModelLayerLocation(new ResourceLocation("radaraddon", "crew_member"), "villager_head");

    public CrewMemberModel(ModelPart root) {
        super(root);
    }

    /**
     * CREW-P1b 3.6 poses (user 11-17: Soviet crew drill): reach up for the grab rails (hand over hand), pull up (arms down, knees
     * tucked), kneel on the roof, sit on the hatch rim (legs in), push up out of the hatch, jump, attention (arms straight down,
     * still), a hand on the hatch. CREW-P1c: a foot up on the track / fender with the hands going for the rails; looking down at
     * the hands while pulling up (the body leans in: {@link CrewMemberRenderer}); the salute (right hand to the helmet's brim).
     * Vanilla walking / looking / riding otherwise.
     */
    @Override
    public void setupAnim(CrewMember m, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
        super.setupAnim(m, limbSwing, limbSwingAmount, age, headYaw, headPitch);
        if (m.isPassenger()) {
            CrewPoseBlend.forget(m);
            return;
        }
        poseTarget(m, limbSwingAmount, age);
        // CREW-P1c: ease into the new pose over 4 ticks instead of snapping (state noted by the renderer this frame)
        CrewPoseBlend b = CrewPoseBlend.of(m);
        b.frame(m.routeAct(), age);
        b.limbs(head, hat, rightArm, leftArm, rightLeg, leftLeg, age);
    }

    private void poseTarget(CrewMember m, float limbSwingAmount, float age) {
        float swing = net.minecraft.util.Mth.sin(age * 0.6F) * 0.35F;
        switch (m.routeAct()) {
            case CrewMoves.P_REACH -> {
                arms(-2.7F + swing, -2.7F - swing, 0.1F);
                legs(-swing * 0.8F, swing * 0.8F);
            }
            case CrewMoves.P_PULL -> {
                arms(-1.5F, -1.5F, 0.25F);
                legs(-1.2F, -0.5F);
                head.xRot = 0.55F;
                hat.copyFrom(head);
            }
            case CrewMoves.P_STEP -> {
                arms(-1.9F, -1.6F, 0.15F);
                legs(-1.3F, 0.25F);
                head.xRot = 0.35F;
                hat.copyFrom(head);
            }
            case CrewMoves.P_REACH_R -> {                         // right hand up on the rail first, left still low
                arms(-2.8F + swing * 0.3F, -1.1F, 0.1F);
                legs(-0.7F, 0.15F);
                head.xRot = -0.35F;
                hat.copyFrom(head);
            }
            case CrewMoves.P_CROUCH -> {                          // crouched at an edge / rim (drawn lower by the renderer)
                arms(-0.7F, -0.6F, 0.25F);
                legs(-1.25F, -0.95F);
                head.xRot = 0.3F;
                hat.copyFrom(head);
            }
            case CrewMoves.P_HANG -> {                            // hanging by the hands from the rim, legs loose
                arms(-3.0F, -3.0F, 0.12F);
                legs(0.12F + swing * 0.3F, -0.1F - swing * 0.3F);
                head.xRot = -0.25F;
                hat.copyFrom(head);
            }
            case CrewMoves.P_RISE -> {                            // coming up from a knee: one foot forward, hands on the thigh
                arms(-0.45F, -0.25F, 0.2F);
                legs(-0.9F, 0.35F);
            }
            case CrewMoves.P_LAND -> {                            // deep landing, arms out for balance
                arms(-1.0F, -1.0F, 0.6F);
                legs(-1.4F, -1.3F);
                head.xRot = 0.2F;
                hat.copyFrom(head);
            }
            case CrewMoves.P_SALUTE -> {
                if (limbSwingAmount < 0.05F) {
                    arms(0F, 0F, 0.04F);
                    rightArm.xRot = -2.35F;
                    rightArm.yRot = -0.6F;
                    legs(0F, 0F);
                    head.xRot = 0F;
                    hat.xRot = 0F;
                }
            }
            case CrewMoves.P_KNEEL -> {
                arms(-0.5F, -0.3F, 0.15F);
                legs(-1.5F, 0.9F);
            }
            case CrewMoves.P_RIM_SIT -> {
                arms(-0.25F, -0.25F, 0.7F);
                legs(-1.45F, -1.35F);
            }
            case CrewMoves.P_RIM_PUSH -> {
                arms(0.15F, 0.15F, 0.75F);
                legs(0F, 0F);
            }
            case CrewMoves.P_JUMP -> {
                arms(-2.2F, -2.0F, 0.3F);
                legs(-0.8F, 0.5F);
            }
            case CrewMoves.P_ATTENTION -> {
                if (limbSwingAmount < 0.05F) {
                    arms(0F, 0F, 0.04F);
                    legs(0F, 0F);
                    head.xRot = 0F;
                    hat.xRot = 0F;
                }
            }
            case CrewMoves.P_HATCH -> {
                arms(-2.9F, -0.4F, 0.1F);
            }
            default -> { }
        }
    }

    private void arms(float right, float left, float spread) {
        rightArm.xRot = right;
        leftArm.xRot = left;
        rightArm.yRot = 0F;
        leftArm.yRot = 0F;
        rightArm.zRot = spread;
        leftArm.zRot = -spread;
    }

    private void legs(float right, float left) {
        rightLeg.xRot = right;
        leftLeg.xRot = left;
        rightLeg.zRot = 0F;
        leftLeg.zRot = 0F;
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        // head = a bare pivot: the face is the game's own villager head, drawn by CrewVillagerHeadLayer (VILLAGER_HEAD below)
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
        // helmet shell = the humanoid "hat" layer (follows the head); the face is left open in the texture
        root.addOrReplaceChild("hat",
                CubeListBuilder.create().texOffs(96, 0).addBox(-4F, -10F, -4F, 8, 10, 8, new CubeDeformation(0.5F)), PartPose.ZERO);
        head.addOrReplaceChild("helmet_ribs", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-3.5F, -11.5F, -4.5F, 1, 1, 9)
                .texOffs(0, 32).addBox(-0.5F, -11.5F, -4.5F, 1, 1, 9)
                .texOffs(0, 32).addBox(2.5F, -11.5F, -4.5F, 1, 1, 9), PartPose.ZERO);
        head.addOrReplaceChild("headset", CubeListBuilder.create()
                .texOffs(24, 32).addBox(-5.6F, -6F, -1.5F, 1, 3, 3)
                .texOffs(24, 32).mirror().addBox(4.6F, -6F, -1.5F, 1, 3, 3), PartPose.ZERO);
        head.addOrReplaceChild("goggles",
                CubeListBuilder.create().texOffs(32, 32).addBox(-4F, -10.2F, -5.1F, 8, 2, 1), PartPose.ZERO);

        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(16, 16).addBox(-4F, 0F, -2F, 8, 12, 4), PartPose.ZERO);
        body.addOrReplaceChild("belt",
                CubeListBuilder.create().texOffs(0, 42).addBox(-4F, 9F, -2F, 8, 2, 4, new CubeDeformation(0.3F)), PartPose.ZERO);
        body.addOrReplaceChild("holster",
                CubeListBuilder.create().texOffs(52, 32).addBox(-3.8F, 10.4F, -2.9F, 2, 3, 1), PartPose.ZERO);
        body.addOrReplaceChild("radio",
                CubeListBuilder.create().texOffs(24, 40).addBox(0.6F, 2F, -2.7F, 3, 3, 1), PartPose.ZERO);

        root.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(40, 16).addBox(-3F, -2F, -2F, 4, 12, 4), PartPose.offset(-5F, 2F, 0F));
        root.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(32, 48).addBox(-1F, -2F, -2F, 4, 12, 4), PartPose.offset(5F, 2F, 0F));
        root.addOrReplaceChild("right_leg",
                CubeListBuilder.create().texOffs(0, 16).addBox(-2F, 0F, -2F, 4, 12, 4), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(16, 48).addBox(-2F, 0F, -2F, 4, 12, 4), PartPose.offset(1.9F, 12F, 0F));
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
