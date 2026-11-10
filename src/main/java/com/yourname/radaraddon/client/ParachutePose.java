package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.ParachuteEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * PC-1: a jumper under an open canopy hangs in the harness - both hands up on the steering toggles (the arm on the inside
 * of a turn pulled down a little), legs together and dangling, swaying slowly. Applied after HumanoidModel.setupAnim
 * (MixinHumanoidModelParachute); PlayerModel copies arms and legs to its sleeves and trousers after that. Top-level class.
 */
public final class ParachutePose {
	private ParachutePose() {}

	public static void apply(HumanoidModel<?> model, LivingEntity entity, float age) {
		if (!(entity.getVehicle() instanceof ParachuteEntity chute) || chute.state() != ParachuteEntity.FLYING) {
			return;
		}
		float pt = age - (float) Math.floor(age);
		float open = (float) Mth.clamp(chute.deployTicks(pt) / 10.0, 0.0, 1.0);
		float bank = (float) chute.bank(pt) / 32.0F;                        // -1..1, + = turning left
		float sway = Mth.sin(age * 0.11F) * 0.05F;
		float up = -2.7F * open;
		// left arm: model.leftArm is the entity's left
		model.rightArm.xRot = up + Math.max(0.0F, -bank) * 0.55F + sway;
		model.leftArm.xRot = up + Math.max(0.0F, bank) * 0.55F - sway;
		model.rightArm.yRot = 0.0F;
		model.leftArm.yRot = 0.0F;
		model.rightArm.zRot = 0.18F * open;
		model.leftArm.zRot = -0.18F * open;
		model.rightLeg.xRot = 0.10F + sway;
		model.leftLeg.xRot = -0.04F - sway;
		model.rightLeg.yRot = 0.0F;
		model.leftLeg.yRot = 0.0F;
		model.rightLeg.zRot = 0.03F;
		model.leftLeg.zRot = -0.03F;
	}
}
