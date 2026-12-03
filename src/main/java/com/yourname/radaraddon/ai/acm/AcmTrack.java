package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.radar.RadarObservation;

/**
 * Track memory for one enemy aircraft: last estimate, how it was obtained, extrapolation and growing
 * uncertainty. Lost is lost: dropped after {@link #DROP_TICKS} without any report. Mutable, top-level.
 */
public final class AcmTrack {
	public static final long DROP_TICKS = 200L;
	/** Fresh windows per source, ticks. */
	public static final long VISUAL_FRESH = 10L;
	public static final long RADAR_FRESH = 30L;
	public static final long DATALINK_FRESH = 30L;
	/** Unknown-maneuver growth of the 1-sigma position error, blocks per tick of age. */
	public static final double GROW_PER_TICK = 0.6;
	public static final double MAX_SIGMA = 6000.0;

	public final long shipId;
	private double x;
	private double y;
	private double z;
	private double vx;
	private double vy;
	private double vz;
	private double nx = Double.NaN;
	private double ny = Double.NaN;
	private double nz = Double.NaN;
	private double sigma0;
	private long baseTick;
	private long lastSeen = Long.MIN_VALUE;
	private long lastVisual = Long.MIN_VALUE;
	private long lastRadar = Long.MIN_VALUE;
	private long lastDatalink = Long.MIN_VALUE;
	private long lastRwr = Long.MIN_VALUE;
	private boolean hasVel;
	private RadarObservation radarEstimate;

	public AcmTrack(long shipId) {
		this.shipId = shipId;
	}

	private static boolean fresh(long last, long now, long window) {
		return last != Long.MIN_VALUE && now - last <= window;
	}

	public void update(AcmObservation o) {
		if (o == null || !o.finitePos()) return;
		long t = o.tick;
		if (o.source == AcmObservation.VISUAL) {
			setPos(o, t);
			if (o.hasVelocity()) setVel(o.vx, o.vy, o.vz, false);
			if (o.hasNose()) {
				nx = o.nx;
				ny = o.ny;
				nz = o.nz;
			}
			lastVisual = t;
		} else if (o.source == AcmObservation.RADAR) {
			if (lastRadar != Long.MIN_VALUE && t < lastRadar) return;
			long evaluated = o.radarObservation == null ? t : o.radarObservation.evaluationTick;
			if (!fresh(lastVisual, evaluated, VISUAL_FRESH) && evaluated >= baseTick) {
				setPos(o, evaluated);
				radarEstimate = o.radarObservation;
				if (o.hasVelocity()) setVel(o.vx, o.vy, o.vz, radarEstimate == null);
			}
			lastRadar = t;
		} else if (o.source == AcmObservation.DATALINK) {
			if (!fresh(lastVisual, t, 20L) && !fresh(lastRadar, t, 20L) && o.tick >= baseTick) {
				setPos(o, t);
				if (o.hasVelocity()) setVel(o.vx, o.vy, o.vz, false);
			}
			lastDatalink = t;
		} else if (o.source == AcmObservation.RWR) {
			boolean other = fresh(lastVisual, t, 40L) || fresh(lastRadar, t, 40L) || fresh(lastDatalink, t, 40L);
			if (!other) {
				setPos(o, t);
				if (!hasVel) setVel(0.0, 0.0, 0.0, false);
			}
			lastRwr = t;
		} else {
			return;
		}
		if (lastSeen == Long.MIN_VALUE || t > lastSeen) lastSeen = t;
	}

	private void setPos(AcmObservation o, long t) {
		radarEstimate = null;
		x = o.x;
		y = o.y;
		z = o.z;
		sigma0 = Math.max(0.0, o.sigma);
		baseTick = t;
	}

	private void setVel(double ax, double ay, double az, boolean smooth) {
		if (smooth && hasVel) {
			vx = 0.5 * vx + 0.5 * ax;
			vy = 0.5 * vy + 0.5 * ay;
			vz = 0.5 * vz + 0.5 * az;
		} else {
			vx = ax;
			vy = ay;
			vz = az;
		}
		hasVel = true;
	}

	public boolean dropped(long now) {
		return lastSeen == Long.MIN_VALUE || now - lastSeen > DROP_TICKS
				|| (radarEstimate != null && !radarEstimate.at(now).usable());
	}

	public long lastSeen() {
		return lastSeen;
	}

	/** Extrapolated contact at {@code now}, or null when dropped. */
	public AcmContact contact(long now) {
		if (dropped(now)) return null;
		if (radarEstimate != null) {
			RadarObservation estimate = radarEstimate.at(now);
			return new AcmContact(shipId, estimate.x, estimate.y, estimate.z,
					estimate.vx / 20.0, estimate.vy / 20.0, estimate.vz / 20.0,
					Double.NaN, Double.NaN, Double.NaN, estimate.positionErrorMeters,
					false, estimate.fresh(), fresh(lastDatalink, now, DATALINK_FRESH), lastSeen);
		}
		long age = Math.max(0L, now - baseTick);
		double px = x + vx * age;
		double py = y + vy * age;
		double pz = z + vz * age;
		double sigma = Math.min(MAX_SIGMA, sigma0 + GROW_PER_TICK * age);
		boolean visual = fresh(lastVisual, now, VISUAL_FRESH);
		return new AcmContact(shipId, px, py, pz, vx, vy, vz,
				visual ? nx : Double.NaN, visual ? ny : Double.NaN, visual ? nz : Double.NaN,
				sigma, visual, fresh(lastRadar, now, RADAR_FRESH), fresh(lastDatalink, now, DATALINK_FRESH), lastSeen);
	}
}
