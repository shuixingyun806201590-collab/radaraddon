package com.yourname.radaraddon.ai.acm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Fair enemy-aircraft picture for one AI aircraft. Contacts only appear from reports fed through
 * {@link #observe}: own radar (noisy, can be lost), RWR (bearing + coarse band of a localized emitter),
 * visual (true position while within {@link #VISUAL_RANGE} with clear line of sight) and same-team datalink.
 * Pure; the Minecraft side ({@code AcmSense}) gathers the reports.
 */
public final class AcmPerception {
	public static final double VISUAL_RANGE = 2000.0;
	public static final double VISUAL_SIGMA = 2.0;
	public static final int MAX_TRACKS = 32;

	private final Map<Long, AcmTrack> tracks = new HashMap<>();
	private AcmRwr rwr = AcmRwr.NONE;

	public static boolean visualAllowed(double range, boolean clearLos) {
		return clearLos && Double.isFinite(range) && range <= VISUAL_RANGE;
	}

	/** Own-radar position noise (1 sigma), blocks. */
	public static double radarSigma(double range) {
		return 5.0 + 0.01 * Math.max(0.0, range);
	}

	public void observe(AcmObservation o) {
		if (o == null || o.shipId == 0L || !o.finitePos()) return;
		AcmTrack t = tracks.get(o.shipId);
		if (t == null) {
			if (tracks.size() >= MAX_TRACKS) return;
			t = new AcmTrack(o.shipId);
			tracks.put(o.shipId, t);
		}
		t.update(o);
	}

	public void rwr(AcmRwr picture, double selfX, double selfY, double selfZ) {
		rwr = picture == null ? AcmRwr.NONE : picture;
		AcmObservation o = rwrObservation(rwr, selfX, selfY, selfZ);
		if (o != null) observe(o);
	}

	public AcmRwr rwr() {
		return rwr;
	}

	/** A localized emitter becomes a coarse contact; anything else gives no position. */
	public static AcmObservation rwrObservation(AcmRwr r, double sx, double sy, double sz) {
		if (r == null || !r.localized || r.emitterShipId == 0L || r.kind == AcmRwr.KIND_NONE) return null;
		double bearing = r.bearing();
		double range = AcmRwr.bandRange(r.band);
		if (!Double.isFinite(bearing) || !Double.isFinite(range)) return null;
		double rad = Math.toRadians(bearing);
		return new AcmObservation(r.emitterShipId, sx + Math.cos(rad) * range, sy, sz + Math.sin(rad) * range,
				Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
				AcmRwr.bandSigma(r.band), AcmObservation.RWR, r.tick);
	}

	/** Current extrapolated contacts; dropped tracks are forgotten. */
	public List<AcmContact> contacts(long now) {
		List<AcmContact> out = new ArrayList<>();
		Iterator<Map.Entry<Long, AcmTrack>> it = tracks.entrySet().iterator();
		while (it.hasNext()) {
			AcmTrack t = it.next().getValue();
			AcmContact c = t.contact(now);
			if (c == null) {
				it.remove();
				continue;
			}
			out.add(c);
		}
		return out;
	}

	public int trackCount() {
		return tracks.size();
	}

	public void clear() {
		tracks.clear();
		rwr = AcmRwr.NONE;
	}
}
