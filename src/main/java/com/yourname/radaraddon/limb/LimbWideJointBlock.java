package com.yourname.radaraddon.limb;

/**
 * LIMB-3 R3e (user 11-17 「那就尝试额外做一个关节方块」): a 1x1 hinge that pitches ±{@link LimbKinematics#PITCH_WIDE}
 * (the others ±PITCH_MAX): a three-link leg with one as its last joint can fold its foot link back under the body - the
 * arched leg of the user's reference picture (LimbLeg#arch). Same shape as the 1x1 hinge for now (its own model: LIMB-4).
 * Top-level class.
 */
public class LimbWideJointBlock extends LimbJointBlock {

	@Override
	public boolean wide() {
		return true;
	}
}
