package com.yourname.radaraddon.ai.tac;

/**
 * The attack helicopter's own flight (HA-1): TAOV's ai_flight is a fixed-wing law (no nose-down in a hover, zero turn rate at zero speed:
 * the old helicopters stopped to turn, user 10-25 "机动非常僵硬"), so HeliPilot holds the hull static and poses it every tick from this
 * model, as AcePilot does through a figure. Velocity runs after the asked one at K_VEL per second, at most ACC_H / ACC_V m/s^2; heading
 * turns at most YAW_RATE, its rate changing at most YAW_ACC (braked to stop on the mark); the nose pitches with the flight (down when
 * speeding up and at speed, up when braking) or to the asked aim pitch, and banks into the sideways acceleration. Pure (no Minecraft
 * types, no randomness), stepped every DT s; mirrored line for line in tools/ai/tac_viewer.html (block heli_body). Top-level class.
 */
public final class HeliBody {
	static final double DEG = Math.PI / 180.0, DT = 0.05, G = 9.8;
	static final double K_VEL = 1.2, ACC_H = 6, ACC_V = 4, SPEED_MAX = 65, CLIMB_MAX = 12, DESCEND_MAX = 15;
	static final double YAW_RATE = 45 * DEG, YAW_ACC = 90 * DEG, YAW_K = 2.0;
	static final double PITCH_K = 3, PITCH_RATE = 30 * DEG, PITCH_FLY = 25 * DEG, PITCH_PER_SPEED = 0.15 * DEG, AIM_PITCH_MIN = -35 * DEG,
			AIM_PITCH_MAX = 30 * DEG;
	static final double ROLL_K = 3, ROLL_RATE = 40 * DEG, ROLL_MAX = 30 * DEG;

	public TacV pos, vel, acc = TacV.ZERO;
	/** Heading atan2(x, z), its rate (rad/s), nose pitch (up +), roll (right wing down +). */
	public double yaw, yawRate, pitch, roll;

	public HeliBody(TacV pos, TacV vel, double yaw, double pitch) {
		this.pos = pos;
		this.vel = vel;
		this.yaw = yaw;
		this.pitch = pitch;
	}

	public TacV nose() {
		return noseOf(yaw, pitch);
	}

	public static TacV noseOf(double yaw, double pitch) {
		return new TacV(Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
	}

	/** Level right-hand side (facing +Z, right is -X). */
	public TacV right() {
		return new TacV(-Math.cos(yaw), 0, Math.sin(yaw));
	}

	public void step(TacV vWant, double yawWant, double pitchWant) {
		step(vWant,yawWant,pitchWant,false);
	}

	public void step(TacV vWant,double yawWant,double pitchWant,boolean heavy) {
		double horizontal=heavy?4:ACC_H,vertical=heavy?3:ACC_V;
		TacV dv = vWant.sub(vel).scale(K_VEL), ah = dv.flat();
		if (ah.len() > horizontal) ah = ah.scale(horizontal / ah.len());
		TacV a = new TacV(ah.x, TacPlanner.clamp(dv.y, -vertical, vertical), ah.z);
		TacV nv = vel.add(a.scale(DT)), nh = nv.flat();
		if (nh.len() > SPEED_MAX) nh = nh.scale(SPEED_MAX / nh.len());
		nv = new TacV(nh.x, TacPlanner.clamp(nv.y, -DESCEND_MAX, CLIMB_MAX), nh.z);
		acc = nv.sub(vel).scale(1 / DT);
		pos = pos.add(vel.add(nv).scale(DT / 2));
		vel = nv;
		double err = HeliPlanner.wrap(yawWant - yaw), abs = Math.abs(err);
		double want = (err < 0 ? -1 : 1) * Math.min(heavy?YAW_RATE*.65:YAW_RATE, Math.min(YAW_K * abs, Math.sqrt(2 * YAW_ACC * abs)));
		yawRate += TacPlanner.clamp(want - yawRate, -YAW_ACC * DT, YAW_ACC * DT);
		yaw = HeliPlanner.wrap(yaw + yawRate * DT);
		TacV f = new TacV(Math.sin(yaw), 0, Math.cos(yaw));
		double fly = TacPlanner.clamp(-(Math.atan(acc.dot(f) / G) + vel.dot(f) * PITCH_PER_SPEED), -PITCH_FLY, PITCH_FLY);
		double pt = Double.isFinite(pitchWant) ? TacPlanner.clamp(pitchWant, AIM_PITCH_MIN, AIM_PITCH_MAX) : fly;
		pitch += TacPlanner.clamp((pt - pitch) * PITCH_K * DT, -PITCH_RATE * DT, PITCH_RATE * DT);
		double rt = TacPlanner.clamp(Math.atan(acc.dot(right()) / G), -ROLL_MAX, ROLL_MAX);
		roll += TacPlanner.clamp((rt - roll) * ROLL_K * DT, -ROLL_RATE * DT, ROLL_RATE * DT);
	}
}
