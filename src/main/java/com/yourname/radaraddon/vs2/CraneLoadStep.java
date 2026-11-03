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

	/** Force and torque on the craft {fx,fy,fz,tx,ty,tz} this step (null if not finite; contact may be null); posts the crane ships' reactions. */
	public static double[] step(WheelBodyState b, Map<UUID, CraneLoadLink> links, CraneLoadContact contact, long now) {
		double mB = b.mass();
		WheelVec force = WheelVec.ZERO, torque = WheelVec.ZERO;
		int n = 0;
		long[] rShip = new long[64];
		WheelVec[] rForce = new WheelVec[64];
		WheelVec[] rPoint = new WheelVec[64];
		for (CraneLoadLink link : links.values()) {
			if (!CraneLoadRegistry.fresh(link, now)) continue;
			double ahead = CraneRopeMath.extrapolation((now - link.nanos) / 1.0e9);
			WheelVec hookFrame = link.hook.addScaled(link.hookVel, ahead);
			WheelVec hookW, hookV;
			double mA;
			if (link.craneShip <= 0) {
				hookW = hookFrame;
				hookV = link.hookVel;
				mA = 0.0;
			} else {
				WheelBodyState a = DeckRegistry.snapshot(link.craneShip, now);
				if (a == null) continue;
				hookW = a.toWorld(hookFrame);
				hookV = a.pointVelocity(hookW).add(a.dirToWorld(link.hookVel));
				mA = a.mass();
			}
			double mEff = CraneRopeMath.reducedMass(mA, mB);
			double swing = CraneRopeMath.swingDamping(mEff);
			for (int i = 0; i < link.attach.length; i++) {
				WheelVec at = b.toWorld(link.attach[i]);
				WheelVec d = hookW.sub(at);
				double len = d.length();
				if (len < 1.0e-6) continue;
				WheelVec dir = d.mul(1.0 / len);
				WheelVec rel = hookV.sub(b.pointVelocity(at));
				double t = CraneRopeMath.tension(len - link.length[i], rel.dot(dir), mEff);
				if (t <= 0.0) continue;
				WheelVec f = dir.mul(t).add(rel.reject(dir).mul(swing));
				if (!f.finite()) continue;
				force = force.add(f);
				torque = torque.add(at.sub(b.com()).cross(f));
				if (link.craneShip > 0 && n < rShip.length) {
					rShip[n] = link.craneShip;
					rForce[n] = f;
					rPoint[n] = hookW;
					n++;
				}
			}
		}
		double scale = CraneRopeMath.capScale(force.length(), mB);
		force = force.mul(scale);
		torque = torque.mul(scale);
		for (int i = 0; i < n; i++) {
			DeckRegistry.addReaction(rShip[i], rForce[i].mul(-scale), rPoint[i]);
		}
		if (contact != null && contact.normal.finite()) {
			double acc = CraneRopeMath.contactAccel(contact.blocks, -b.vel().dot(contact.normal));
			WheelVec push = contact.normal.mul(mB * acc);
			force = force.add(push);
			if (contact.craneShip > 0) DeckRegistry.addReaction(contact.craneShip, push.mul(-1.0), b.com());
		}
		if (!force.finite() || !torque.finite()) return null;
		return new double[] {force.x, force.y, force.z, torque.x, torque.y, torque.z};
	}

}
