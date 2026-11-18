package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a: one leg's pose for a foot target (CoreLeg#solve): hip yaw (degrees, + right), joint pitches (degrees,
 * LimbLeg#joints), the foot it reaches (body frame), how far that is from the target (blocks) and the joint points hip →
 * … → foot (body frame). Immutable data. Top-level class.
 */
public final class CorePose {
	public final double yaw;
	public final double[] pitch, foot;
	public final double miss;
	public final double[][] points;

	public CorePose(double yaw, double[] pitch, double[] foot, double miss, double[][] points) {
		this.yaw = yaw;
		this.pitch = pitch;
		this.foot = foot;
		this.miss = miss;
		this.points = points;
	}
}
