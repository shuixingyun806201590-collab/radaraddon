package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.crane.CraneRopeMath;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.Map;
import java.util.UUID;

/**
 * LIFT-2: one physics step of the ropes on a lifted craft (VsCraneLoadInducer calls it on the physics thread). No VS
 * classes - the offline simulator (tools/ai/test_crane_lift.py) runs exactly this with DeckRegistry standing in for the
 * crane ship's inducer. Top-level class.
 */
public final class CraneLoadStep {
	private CraneLoadStep() {}

	/** Probe slots filled by {@link #step(WheelBodyState, Map, CraneLoadContact, long, double[])} (length DIAG_LEN). */
	public static final int D_FRESH = 0, D_STALE = 1, D_NO_SNAPSHOT = 2, D_MAX_STRETCH = 3, D_PULL = 4, D_SCALE = 5,
			D_MEFF = 6, D_MASS = 7, D_CONTACT = 8, D_TAUT = 9, D_HOOK = 10, D_AT = 13, D_VY = 16, DIAG_LEN = 17;

	/** Force and torque on the craft {fx,fy,fz,tx,ty,tz} this step (null if not finite; contact may be null); posts the crane ships' reactions. */
	public static double[] step(WheelBodyState b, Map<UUID, CraneLoadLink> links, CraneLoadContact contact, long now) {
		return step(b, links, contact, now, null);
	}

	/** As above; {@code diag} (DIAG_LEN or null) gets what this step saw, for the crane probe log. */
	public static double[] step(WheelBodyState b, Map<UUID, CraneLoadLink> links, CraneLoadContact contact, long now,
			double[] diag) {
		double mB = b.mass();
		if (diag != null) {
			java.util.Arrays.fill(diag, 0, Math.min(diag.length, DIAG_LEN), 0.0);
			diag[D_MASS] = mB;
			diag[D_MAX_STRETCH] = Double.NEGATIVE_INFINITY;
			diag[D_SCALE] = 1.0;
			diag[D_VY] = b.vel().y;
		}
		WheelVec force = WheelVec.ZERO, torque = WheelVec.ZERO;
		int n = 0;
		long[] rShip = new long[64];
		WheelVec[] rForce = new WheelVec[64];
		WheelVec[] rPoint = new WheelVec[64];
		for (CraneLoadLink link : links.values()) {
			if (!CraneLoadRegistry.fresh(link, now)) {
				if (diag != null) diag[D_STALE]++;
				continue;
			}
			if (diag != null) diag[D_FRESH]++;
			double ahead = CraneRopeMath.extrapolation((now - link.nanos) / 1.0e9);
			WheelVec hookFrame = link.hook.addScaled(link.hookVel, ahead);
			WheelVec hookW, hookV;
			double mA;
			long reactShip = 0;
			WheelBodyState a = link.craneShip <= 0 ? null : DeckRegistry.snapshot(link.craneShip, now);
			if (a != null) {
				hookW = a.toWorld(hookFrame);
				hookV = a.pointVelocity(hookW).add(a.dirToWorld(link.hookVel));
				mA = a.mass();
				reactShip = link.craneShip;
			} else if (link.craneShip <= 0 || link.hookWorld != null) {
				// a crane on the ground, or on a ship the physics does not step (parked / static / frozen: it does not move,
				// so it is infinitely heavy and takes no reaction) - the main thread's world hook point
				if (link.craneShip > 0 && diag != null) diag[D_NO_SNAPSHOT]++;
				hookW = link.craneShip <= 0 ? hookFrame : link.hookWorld.addScaled(link.hookWorldVel, ahead);
				hookV = link.craneShip <= 0 ? link.hookVel : link.hookWorldVel;
				mA = 0.0;
			} else {
				if (diag != null) diag[D_NO_SNAPSHOT]++;
				continue;
			}
			double mEff = CraneRopeMath.reducedMass(mA, mB);
			if (diag != null) diag[D_MEFF] = mEff;
			double swing = CraneRopeMath.swingDamping(mEff);
			for (int i = 0; i < link.attach.length; i++) {
				WheelVec at = b.toWorld(link.attach[i]);
				if (diag != null && i == 0) {
					diag[D_HOOK] = hookW.x; diag[D_HOOK + 1] = hookW.y; diag[D_HOOK + 2] = hookW.z;
					diag[D_AT] = at.x; diag[D_AT + 1] = at.y; diag[D_AT + 2] = at.z;
				}
				WheelVec d = hookW.sub(at);
				double len = d.length();
				if (len < 1.0e-6) continue;
				WheelVec dir = d.mul(1.0 / len);
				WheelVec rel = hookV.sub(b.pointVelocity(at));
				double t = CraneRopeMath.tension(len - link.length[i], rel.dot(dir), mEff);
				if (diag != null) {
					diag[D_MAX_STRETCH] = Math.max(diag[D_MAX_STRETCH], len - link.length[i]);
					if (t > 0.0) diag[D_TAUT]++;
				}
				if (t <= 0.0) continue;
				WheelVec f = dir.mul(t).add(rel.reject(dir).mul(swing));
				if (!f.finite()) continue;
				force = force.add(f);
				torque = torque.add(at.sub(b.com()).cross(f));
				if (reactShip > 0 && n < rShip.length) {
					rShip[n] = reactShip;
					rForce[n] = f;
					rPoint[n] = hookW;
					n++;
				}
			}
		}
		double scale = CraneRopeMath.capScale(force.length(), mB);
		if (diag != null) {
			diag[D_PULL] = force.length();
			diag[D_SCALE] = scale;
		}
		force = force.mul(scale);
		torque = torque.mul(scale);
		for (int i = 0; i < n; i++) {
			DeckRegistry.addReaction(rShip[i], rForce[i].mul(-scale), rPoint[i]);
		}
		if (contact != null && contact.normal.finite()) {
			double acc = CraneRopeMath.contactAccel(contact.blocks, -b.vel().dot(contact.normal));
			WheelVec push = contact.normal.mul(mB * acc);
			if (diag != null) diag[D_CONTACT] = acc;
			force = force.add(push);
			if (contact.craneShip > 0) DeckRegistry.addReaction(contact.craneShip, push.mul(-1.0), b.com());
		}
		if (!force.finite() || !torque.finite()) return null;
		return new double[] {force.x, force.y, force.z, torque.x, torque.y, torque.z};
	}

}
