package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.parachute.RoundShape;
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
        if(entity.getVehicle() instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat seat){
            float t=seat.age(Mth.clamp(age-entity.tickCount,0,1));
            float lift=(float)com.yourname.radaraddon.testflight.craft.EscapeMotion.impulse(t);
            float reach=Mth.clamp((t-25)/7f,0,1);
            // Brace in the cushion, then reach up as the existing round canopy takes the load.
            model.rightArm.xRot=model.leftArm.xRot=-.88f-.24f*lift-1.74f*reach;
            model.rightArm.yRot=-.31f*(1-reach);
            model.leftArm.yRot=-model.rightArm.yRot;
            model.rightArm.zRot=.10f+.19f*reach;
            model.leftArm.zRot=-model.rightArm.zRot;
            model.rightLeg.xRot=model.leftLeg.xRot=-1.39f-.13f*lift+.63f*reach;
            model.rightLeg.yRot=.15f;model.leftLeg.yRot=-.15f;
            model.head.xRot+=.12f*lift;
            return;
        }
		if (!(entity.getVehicle() instanceof ParachuteEntity chute) || chute.state() != ParachuteEntity.FLYING) {
			door(model, entity);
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
		if (round) {
			count(model, chute, age);
		}
	}

	/**
	 * PC-6 (the 1943 training film): out of the door, until the canopy bites, the jumper is bent at the waist, chin down,
	 * both hands on the reserve on his belly, legs together ("one thousand, two thousand..."); as the T-5 fills (its
	 * inflation on RoundShape.t5Clock) his hands go up to the risers - the grip above.
	 */
	static void count(HumanoidModel<?> model, ParachuteEntity chute, float age) {
		float pt = age - (float) Math.floor(age);
		double fill = RoundShape.inflation(RoundShape.t5Clock(chute.deployTicks(pt)));
		float k = (float) Mth.clamp((fill - 0.3) / 0.5, 0.0, 1.0);
		k = k * k * (3.0F - 2.0F * k);
		if (k >= 1.0F) {
			return;
		}
		model.rightArm.xRot = Mth.lerp(k, COUNT_ARM_X, model.rightArm.xRot);
		model.leftArm.xRot = Mth.lerp(k, COUNT_ARM_X, model.leftArm.xRot);
		model.rightArm.zRot = Mth.lerp(k, -COUNT_ARM_IN, model.rightArm.zRot);
		model.leftArm.zRot = Mth.lerp(k, COUNT_ARM_IN, model.leftArm.zRot);
		model.rightLeg.xRot = Mth.lerp(k, COUNT_LEG_X, model.rightLeg.xRot);
		model.leftLeg.xRot = Mth.lerp(k, COUNT_LEG_X, model.leftLeg.xRot);
		model.head.xRot = Mth.lerp(k, COUNT_HEAD_X, model.head.xRot);
	}

	/** The count: arms forward and down, in to the reserve; legs together a little forward; chin on the chest. */
	static final float COUNT_ARM_X = -0.78F, COUNT_ARM_IN = 0.4F, COUNT_LEG_X = -0.38F, COUNT_HEAD_X = 0.45F;
	/** In the door: hands flat on the outside edges of the door, arms out. */
	static final float DOOR_ARM_X = -0.5F, DOOR_ARM_OUT = 1.2F;

	/** PC-6: hooked up (StaticLineClient) and crouched, not riding: standing in the door, hands on its edges. */
	static void door(HumanoidModel<?> model, LivingEntity entity) {
		if (!entity.isCrouching() || entity.isPassenger() || !StaticLineClient.hooked(entity.getUUID())) {
			return;
		}
		model.rightArm.xRot = DOOR_ARM_X;
		model.leftArm.xRot = DOOR_ARM_X;
		model.rightArm.yRot = 0.0F;
		model.leftArm.yRot = 0.0F;
		model.rightArm.zRot = DOOR_ARM_OUT;
		model.leftArm.zRot = -DOOR_ARM_OUT;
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
