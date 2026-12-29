package com.yourname.radaraddon.vehicle.wheel;

/** Immutable views of ONE solver step. The solver creates fresh arrays on each step. */
public record LandingFrame(WheelBodyState body, WheelSpec[] specs, WheelStepResult result,
		WheelContact[] contacts, WheelBodyState[] decks, long nanos) {
	int loadedGear() {
		int selected = -1;
		double max = 0;
		if (result.contacts() == 0 || contacts.length != specs.length) return -1;
		for (int i = 0; i < specs.length; i++) {
			if (!specs[i].kind().isGear() || !contacts[i].hit()) continue;
			double load = result.normalLoad()[i];
			if (load > max) {
				max = load;
				selected = i;
			}
		}
		return selected;
	}

	WheelVec surfaceVelocity(int i) {
		return decks == null || decks[i] == null ? WheelVec.ZERO : decks[i].pointVelocity(contacts[i].point());
	}

	/** Compare with the peak gear load. A lightly grazing wheel does not take full impact damage. */
	static int damage(double load, double peak, double sink, ImpactLimits limits) {
		if (!(load > 0 && peak > 0)) return WheelDamage.OK;
		double ratio = load / peak;
		if (sink >= 0.9 * limits.crash() && ratio >= 0.75) return WheelDamage.GONE;
		return ratio >= 0.35 ? WheelDamage.FLAT : WheelDamage.OK;
	}

	boolean deployed() {
		boolean down = false;
		for (WheelSpec spec : specs) {
			if (!spec.kind().isGear()) continue;
			if (spec.kind().retractable && spec.cmd().deployed() < 1) return false;
			down |= spec.cmd().deployed() >= 1;
		}
		return down;
	}
}
