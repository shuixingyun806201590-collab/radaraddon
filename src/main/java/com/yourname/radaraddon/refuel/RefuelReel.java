package com.yourname.radaraddon.refuel;

/**
 * AR-1: the pod's hose reel. Let out over 5 s (100 ticks) to {@link HoseShape#L_MAX}, reeled in over 4 s; one toggle for
 * the HUD key and the redstone pulse alike; any speed (user 11-13: the hose simply hangs when the tanker is still).
 * The length is an integer count of {@link #UNITS_FULL} so a full let-out lands on exactly 20 blocks on its 100th tick.
 * Full means let go (user 11-14 "加满自动脱开吧"): pushed in, the pod with fuel to give, the probe taking none for
 * {@link #FULL_TICKS} in a row ({@link #noteFlow}) - a tanker gone dry stays attached. States are {@code int} constants.
 * Top-level class; no game classes.
 */
public final class RefuelReel {
	public static final int STOWED = 0, PAYING_OUT = 1, TRAILING = 2, CONTACT = 3, REELING_IN = 4;
	/** Units in a full hose; units a tick out (100 ticks) and in (80 ticks). */
	public static final int UNITS_FULL = 400, PAY_UNITS = 4, REEL_UNITS = 5;
	/** Ticks after a disconnect or a bounce before another contact (red lamp). */
	public static final int COOLDOWN = 40;
	/** Ticks the receiver must take nothing (pushed in, fuel on offer) before the hose lets go by itself: 2 s, so a tank
	 * that is only slow for a moment does not end the contact. */
	public static final int FULL_TICKS = 40;

	private int state = STOWED, units = 0, cooldown = 0, fullTicks = 0;

	public RefuelReel() {}

	public int state() {
		return state;
	}

	public int units() {
		return units;
	}

	public int cooldown() {
		return cooldown;
	}

	public int fullTicks() {
		return fullTicks;
	}

	/** Hose out (blocks). */
	public double len() {
		return HoseShape.L_MAX * units / UNITS_FULL;
	}

	/** The HUD key / a redstone pulse: let out if in or coming in, else reel in (a contact is broken first). */
	public void toggle() {
		if (state == STOWED || state == REELING_IN) {
			state = PAYING_OUT;
		} else {
			if (state == CONTACT) {
				disconnect();
			}
			state = REELING_IN;
		}
	}

	public void tick() {
		if (state == PAYING_OUT) {
			units = Math.min(UNITS_FULL, units + PAY_UNITS);
			if (units >= UNITS_FULL) {
				state = TRAILING;
			}
		} else if (state == REELING_IN) {
			units = Math.max(0, units - REEL_UNITS);
			if (units <= 0) {
				state = STOWED;
			}
		}
		if (cooldown > 0) {
			cooldown--;
		}
	}

	/** A probe caught the drogue (only from a full, settled hose). */
	public boolean connect() {
		if (state != TRAILING || cooldown > 0) {
			return false;
		}
		state = CONTACT;
		units = UNITS_FULL;
		fullTicks = 0;
		return true;
	}

	/** Any drop: back to trailing, no new contact for {@link #COOLDOWN} ticks. */
	public void disconnect() {
		if (state == CONTACT) {
			state = TRAILING;
		}
		cooldown = COOLDOWN;
		fullTicks = 0;
	}

	/**
	 * Once a tick while attached, after the transfer: {@code pushedIn} = the hold said TRANSFER; {@code podSimDrain} /
	 * {@code probeSimFill} = what each side said it could do this tick. Returns true when the receiver has been full for
	 * {@link #FULL_TICKS}: the caller lets go ({@link #disconnect}) and reports {@link DockWindow#DROP_FULL}. A probe
	 * holding another fluid takes none either, so it is let go the same way. The pod having nothing to give never counts.
	 */
	public boolean noteFlow(boolean pushedIn, int podSimDrain, int probeSimFill) {
		if (state != CONTACT || !pushedIn || podSimDrain <= 0 || probeSimFill > 0) {
			fullTicks = 0;
			return false;
		}
		fullTicks++;
		return fullTicks >= FULL_TICKS;
	}

	/** Knocked off by a probe coming in too fast or sweeping past. */
	public void bounce() {
		cooldown = COOLDOWN;
	}

	/** After loading: the saved "hose out" flag (who was attached is never saved). */
	public void restore(boolean out) {
		state = out ? TRAILING : STOWED;
		units = out ? UNITS_FULL : 0;
		cooldown = 0;
		fullTicks = 0;
	}
}
