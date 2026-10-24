package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/**
 * One scripted ace manoeuvre in flight (CampaignAce): the hull is held static and posed every tick along a fixed path, then handed
 * back to physics at the exit velocity. Frame: level heading at the start (nose +Z of the hull = fwd, world up), so a bank or dive
 * at entry does not skew the figure. Top-level data class.
 */
final class AceManeuver {
	static final int COBRA = 0, KULBIT = 1, ROLL = 2, SPLIT_S = 3, IMMELMANN = 4, TYPES = 5;
	static final String[] NAME = {"cobra", "kulbit", "defensive roll", "split-S", "immelmann"};
	/** Ticks each figure takes. */
	static final int[] LENGTH = {56, 64, 44, 60, 56}; // quicker than first cut (user 10-25: bolder)

	final int type;
	final long start;
	final Vec3 fwd;
	final Quaterniond level;
	final double speed;
	/** ROLL: heading change (radians, signed) away from the missile over the figure. */
	final double breakYaw;
	Vec3 pos, vel;
	Quaterniond rot;

	AceManeuver(int type, long start, Vec3 pos, Vec3 fwd, double speed, double breakYaw) {
		this.type = type;
		this.start = start;
		this.pos = pos;
		this.fwd = fwd;
		this.level = new Quaterniond().rotationY(Math.atan2(fwd.x, fwd.z));
		this.speed = speed;
		this.breakYaw = breakYaw;
		this.vel = fwd.scale(speed);
		this.rot = new Quaterniond(level);
	}

	int length() {
		return LENGTH[type];
	}

	/** 0..1 through the figure at this tick. */
	double t(long now) {
		return Math.min(1, Math.max(0, (now - start) / (double) length()));
	}
}
