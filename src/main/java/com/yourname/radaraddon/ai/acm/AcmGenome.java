package com.yourname.radaraddon.ai.acm;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tunable ACM parameter set (PL-007 D4 / PL-008 training): 25 named doubles, each with min / max / default.
 * Immutable. Pure, top-level.
 *
 * <p>Two groups:
 * <ul>
 *   <li>Persona (indices {@link #REACTION_TICKS}..{@link #MISTAKE_CHANCE}): fed into
 *   {@code maneuver.AcmPersona.fromGenome}. Defaults equal {@code AcmPersona.neutral}.</li>
 *   <li>Brain thresholds: every default equals the constant the code used before the genome existed
 *   (checked by tools/ai/test_acm_train.py). Code reads them through a lookup that falls back to the
 *   constant when no genome is active, so with no genome behaviour is unchanged.</li>
 * </ul>
 * A genome only tunes thresholds and pilot style; it never widens perception (fairness unchanged).
 * Integer-like fields (ticks, counts) are stored as doubles and rounded where used ({@link #ticks}).
 */
public final class AcmGenome {
	// ---- persona ----
	public static final int REACTION_TICKS = 0;
	public static final int AIM_ERROR_DEG = 1;
	public static final int AGGRESSION = 2;
	public static final int DISCIPLINE = 3;
	public static final int RISK_TOLERANCE = 4;
	public static final int ALTITUDE_BIAS = 5;
	public static final int SPEED_BIAS = 6;
	public static final int MISTAKE_CHANCE = 7;
	// ---- brain thresholds ----
	/** Added to the pilot's fire-control aggression (Rne..Rmax willingness). Default 0 = AcmBrain unchanged. */
	public static final int FIRE_AGGR_OFFSET = 8;
	/** AcmBrain.CRANK_DEG. */
	public static final int CRANK_DEG = 9;
	/** AcmBrain.WVR_RANGE (brain phase switch intercept -&gt; wvr). */
	public static final int WVR_RANGE = 10;
	/** AcmBrain.SPIKED_CRANK_RANGE (crank when FCR-spiked beyond this range). */
	public static final int SPIKED_CRANK_RANGE = 11;
	/** AcmBrain.DEFEND_HOLD (ticks the defense line is kept after the threat vanished). */
	public static final int DEFEND_HOLD = 12;
	/** AcmBrain.EXTEND_TICKS (extend after a defense when not re-engaging). */
	public static final int EXTEND_TICKS = 13;
	/** AcmBrain.DECOY_GAP. */
	public static final int DECOY_GAP = 14;
	/** AcmBrain.DECOY_GAP_TERMINAL. */
	public static final int DECOY_GAP_TERMINAL = 15;
	/** AcmThreat.TERMINAL_TICKS (time-to-go that switches defense to BREAK). */
	public static final int TERMINAL_TICKS = 16;
	/** AcmThreat.TERMINAL_RANGE (distance that switches defense to BREAK). */
	public static final int TERMINAL_RANGE = 17;
	/** AcmManeuverBrain.wvrRange (BVR tactics -&gt; BFM). */
	public static final int BFM_WVR_RANGE = 18;
	/** AcmManeuverBrain.wvrExitFactor. */
	public static final int BFM_WVR_EXIT = 19;
	/** AcmBfm.MIN_HOLD_TICKS (BFM hysteresis). */
	public static final int BFM_MIN_HOLD = 20;
	/** AcmBfm.CONFIRM_TICKS (BFM hysteresis). */
	public static final int BFM_CONFIRM = 21;
	/** AcmManeuverBrain.syncGain (energy account re-sync gain). */
	public static final int SYNC_GAIN = 22;
	/** Use maneuver 39 (beam + 20 m dive/climb) instead of a simple beam when mid-course defending. */
	public static final int M39_USE = 23;
	/** Dump chaff at the start of each 39 cycle (radar inbound). Below 0.5 = notch only. */
	public static final int CHAFF_ON_39 = 24;

	public static final int COUNT = 25;
	public static final int PERSONA_COUNT = 8;

	public static final String[] NAMES = {
			"reactionTicks", "aimErrorDeg", "aggression", "discipline", "riskTolerance", "altitudeBias",
			"speedBias", "mistakeChance",
			"fireAggrOffset", "crankDeg", "wvrRange", "spikedCrankRange", "defendHold", "extendTicks",
			"decoyGap", "decoyGapTerminal", "terminalTicks", "terminalRange", "bfmWvrRange", "bfmWvrExit",
			"bfmMinHold", "bfmConfirm", "syncGain", "m39Use", "chaffOn39"};
	public static final double[] DEFAULTS = {
			12.0, 1.5, 0.5, 0.6, 0.5, 0.0, 0.0, 0.04,
			0.0, 45.0, 1500.0, 2500.0, 10.0, 100.0, 30.0, 8.0, 50.0, 300.0, 1200.0, 1.15, 12.0, 3.0, 0.25, 0.85, 0.7};
	public static final double[] MIN = {
			6.0, 0.2, 0.0, 0.0, 0.0, -25.0, -6.0, 0.0,
			-0.4, 30.0, 800.0, 1500.0, 4.0, 40.0, 10.0, 4.0, 30.0, 150.0, 800.0, 1.0, 4.0, 1.0, 0.05, 0.0, 0.0};
	public static final double[] MAX = {
			24.0, 6.0, 1.0, 1.0, 1.0, 25.0, 6.0, 0.2,
			0.4, 60.0, 2500.0, 4000.0, 40.0, 200.0, 60.0, 20.0, 90.0, 600.0, 2000.0, 1.5, 30.0, 8.0, 0.6, 1.0, 1.0};
	/** Fields the offline duel sim can judge (maneuver layer only): persona + BFM/energy thresholds. */
	public static final int[] MANEUVER_SUBSET = {
			REACTION_TICKS, AIM_ERROR_DEG, AGGRESSION, DISCIPLINE, RISK_TOLERANCE, ALTITUDE_BIAS, SPEED_BIAS,
			MISTAKE_CHANCE, BFM_WVR_RANGE, BFM_WVR_EXIT, BFM_MIN_HOLD, BFM_CONFIRM, SYNC_GAIN};

	private static final AcmGenome DEFAULT = new AcmGenome(DEFAULTS.clone(), AcmTier.MIXED, "default");

	private final double[] v;
	/** AcmTier this genome stands for (tier books); MIXED for training candidates. */
	public final int tier;
	/** Free label (log / export only). */
	public final String label;

	private AcmGenome(double[] values, int tier, String label) {
		this.v = values;
		this.tier = tier;
		this.label = label == null ? "" : label;
	}

	public static AcmGenome defaults() {
		return DEFAULT;
	}

	/** Values clamped into bounds; NaN / missing -&gt; default. Array is copied. */
	public static AcmGenome of(double[] values, int tier, String label) {
		double[] out = new double[COUNT];
		for (int i = 0; i < COUNT; i++) {
			double x = values != null && i < values.length ? values[i] : DEFAULTS[i];
			out[i] = clampField(i, x);
		}
		return new AcmGenome(out, tier, label);
	}

	public static double clampField(int i, double x) {
		if (!Double.isFinite(x)) return DEFAULTS[i];
		return x < MIN[i] ? MIN[i] : (x > MAX[i] ? MAX[i] : x);
	}

	public static int index(String name) {
		for (int i = 0; i < COUNT; i++) {
			if (NAMES[i].equals(name)) return i;
		}
		return -1;
	}

	public double get(int i) {
		return v[i];
	}

	/** Rounded tick / count field (never below 0). */
	public long ticks(int i) {
		long t = Math.round(v[i]);
		return t < 0L ? 0L : t;
	}

	public double[] values() {
		return v.clone();
	}

	public AcmGenome with(int i, double x) {
		double[] c = v.clone();
		c[i] = clampField(i, x);
		return new AcmGenome(c, tier, label);
	}

	public AcmGenome withTier(int t, String newLabel) {
		return new AcmGenome(v.clone(), AcmTier.clamp(t), newLabel);
	}

	/** Distance in normalised space (each field / its range); used to keep exported tiers distinct. */
	public double distance(AcmGenome o) {
		double s = 0.0;
		for (int i = 0; i < COUNT; i++) {
			double d = (v[i] - o.v[i]) / (MAX[i] - MIN[i]);
			s += d * d;
		}
		return Math.sqrt(s);
	}

	public boolean sameValues(AcmGenome o) {
		if (o == null) return false;
		for (int i = 0; i < COUNT; i++) {
			if (Double.compare(v[i], o.v[i]) != 0) return false;
		}
		return true;
	}

	/**
	 * Small deterministic per-ship variety: persona fields only, each moved by up to +-frac of its range
	 * (stable per ship id), clamped. Brain thresholds stay as trained.
	 */
	public AcmGenome jitter(long shipId, double frac) {
		if (!(frac > 0.0)) return this;
		double[] c = v.clone();
		long s = mix(shipId * 0x9E3779B97F4A7C15L + 0x2545F4914F6CDD1DL);
		for (int i = 0; i < PERSONA_COUNT; i++) {
			double u = unit(s, i + 1) * 2.0 - 1.0;
			c[i] = clampField(i, c[i] + u * frac * (MAX[i] - MIN[i]));
		}
		return new AcmGenome(c, tier, label);
	}

	public Map<String, Object> toMap() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		for (int i = 0; i < COUNT; i++) m.put(NAMES[i], Double.valueOf(v[i]));
		return m;
	}

	/** Reads known names (Number or numeric String); unknown keys ignored, missing -&gt; default, clamped. */
	public static AcmGenome fromMap(Map<?, ?> m, int tier, String label) {
		double[] out = DEFAULTS.clone();
		if (m != null) {
			for (int i = 0; i < COUNT; i++) {
				Object o = m.get(NAMES[i]);
				double x = Double.NaN;
				if (o instanceof Number) {
					x = ((Number) o).doubleValue();
				} else if (o instanceof String) {
					try {
						x = Double.parseDouble((String) o);
					} catch (NumberFormatException ignored) {
						x = Double.NaN;
					}
				}
				if (Double.isFinite(x)) out[i] = x;
			}
		}
		return of(out, tier, label);
	}

	/** Flat JSON object, key order = {@link #NAMES}. */
	public String toJson() {
		StringBuilder b = new StringBuilder("{");
		for (int i = 0; i < COUNT; i++) {
			if (i > 0) b.append(',');
			b.append('"').append(NAMES[i]).append("\":").append(num(v[i]));
		}
		return b.append('}').toString();
	}

	public static AcmGenome fromJson(String json, int tier, String label) {
		Object root = AcmJson.parse(json);
		if (!(root instanceof Map)) throw new IllegalArgumentException("genome json must be an object");
		return fromMap((Map<?, ?>) root, tier, label);
	}

	/** Compact number text (integers without ".0", others with up to 6 decimals). */
	public static String num(double x) {
		return AcmJson.num(x);
	}

	// ---- lookups used by the brain: fall back to the live constant when no genome is active ----

	public static double value(AcmGenome g, int i, double fallback) {
		return g == null ? fallback : g.v[i];
	}

	public static long ticks(AcmGenome g, int i, long fallback) {
		return g == null ? fallback : g.ticks(i);
	}

	static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	static double unit(long seed, long salt) {
		long z = mix(seed + salt * 0x9E3779B97F4A7C15L);
		return (z >>> 11) * 0x1.0p-53;
	}
}
