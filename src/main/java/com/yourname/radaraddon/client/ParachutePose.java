package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.ParachuteEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * PC-1 / PC-2: a jumper under an open canopy hangs in the harness. Under the paraglider both hands are up on the steering
 * toggles, legs dangling; under the round parachute the hands grip the risers over the head and the feet stay together,
 * ready to land (a paratrooper's). Either way the arm on the inside of a turn is pulled down a little, and it all sways
 * slowly. Applied after HumanoidModel.setupAnim
 * (MixinHumanoidModelParachute); PlayerModel copies arms and legs to its sleeves and trousers after that. Top-level class.
 */
public final class ParachutePose {
	private ParachutePose() {}

	public static void apply(HumanoidModel<?> model, LivingEntity entity, float age) {
		if (!(entity.getVehicle() instanceof ParachuteEntity chute) || chute.state() != ParachuteEntity.FLYING) {
			return;
		}
		float[] arm = arms(chute, age);
		boolean round = chute.kind() == ParachuteEntity.ROUND;
		float sway = arm[3];
		// left arm: model.leftArm is the entity's left
		model.rightArm.xRot = arm[0];
		model.leftArm.xRot = arm[1];
		model.rightArm.yRot = 0.0F;
		model.leftArm.yRot = 0.0F;
		model.rightArm.zRot = arm[2];
		model.leftArm.zRot = -arm[2];
		model.rightLeg.xRot = round ? 0.04F + sway : 0.10F + sway;
		model.leftLeg.xRot = round ? 0.04F + sway : -0.04F - sway;
		model.rightLeg.yRot = 0.0F;
		model.leftLeg.yRot = 0.0F;
		model.rightLeg.zRot = round ? 0.0F : 0.03F;
		model.leftLeg.zRot = round ? 0.0F : -0.03F;
	}

	/**
	 * The arms under the canopy at the rider's {@code age}: {right arm xRot, left arm xRot, right arm zRot (the left's is
	 * its negative), sway}. One place for the pose and for ParachuteRenderer, which ends the paraglider's steering lines
	 * at these hands (ParachuteShape.hand; user 11-14 "两个黑线是什么都没有连接上的").
	 */
	public static float[] arms(ParachuteEntity chute, float age) {
		float pt = age - (float) Math.floor(age);
		float open = (float) Mth.clamp(chute.deployTicks(pt) / 10.0, 0.0, 1.0);
		float bank = (float) chute.bank(pt) / 32.0F;                        // -1..1, + = turning left
		float sway = Mth.sin(age * 0.11F) * 0.05F;
		boolean round = chute.kind() == ParachuteEntity.ROUND;
		float up = (round ? -2.95F : -2.7F) * open;
		float out = (round ? 0.10F : 0.18F) * open;
		if (round) {
			sway *= 0.6F;
		}
		return new float[] {up + Math.max(0.0F, -bank) * 0.55F + sway, up + Math.max(0.0F, bank) * 0.55F - sway, out, sway};
	}
}
