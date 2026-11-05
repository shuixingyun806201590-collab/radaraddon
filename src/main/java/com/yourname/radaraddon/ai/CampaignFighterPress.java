package com.yourname.radaraddon.ai;

import java.util.Locale;

/**
 * AGGR-1 (user 11-05): the campaign (control-zone) noxes fighters press the player instead of holding a missile standoff.
 * <p>
 * Before this, the graph BVR path (DsGraphProgram BVR_DEFAULT + FighterAirPilot.applyBvrEnvelope + tickBvr) opened to 1600 before the
 * first radar shot, extended to 2200 after every pair, extended to 450 after every IR pair, and only fired inside fixed range bands
 * (radar 800-2200, IR 85-800). This state machine replaces those decisions for campaign noxes fighters only (see {@link #eligible}):
 * <ul>
 * <li>Motion: always close on the target (FACE), gun inside nose-gun reach, break only below the collision distance.</li>
 * <li>Fire: no range band. Any loaded missile whose basic conditions hold is fired: at least the existing minimum launch distance
 * ({@link #SAFE_MIN}, the self-damage guard), inside the weapon's reach (IR seeker / radar picture), nose on, and one at a time
 * (the next waits for the last one's flight, {@link #holdTicks}).</li>
 * <li>Evade: an inbound missile starts a beam turn (三九, {@link #EVADE_OFF_DEG} off the missile line). It ends on whichever comes
 * first: {@link #EVADE_OPEN_MAX} opened on the target since it began, {@link #EVADE_MAX_TICKS}, or the warning gone for
 * {@link #EVADE_CLEAR_TICKS} (after {@link #EVADE_MIN_TICKS}). At most {@link #MAX_EVADES} per target, {@link #EVADE_COOLDOWN} apart;
 * after that it keeps pressing and only drops decoys.</li>
 * </ul>
 * One instance per FighterAirPilot, server thread, no saved state (a reload starts a fresh engagement). Top-level class, no Minecraft
 * types: tools/ai/test_campaign_fighter_press.py runs it offline.
 */
public final class CampaignFighterPress {
	/** Switch for the whole behaviour; -Dradaraddon.campaignFighterStandoff=true brings the old standoff back. */
	public static volatile boolean ON = !Boolean.getBoolean("radaraddon.campaignFighterStandoff");

	/** Collision break (FighterAirPilot.GUN_BREAK). */
	public static final double GUN_BREAK = 25.0;
	/** Nose-gun reach (AiNoseGun.FIRE_HORIZ). */
	public static final double GUN_HORIZ = 250.0;
	/** Smallest launch distance for either missile: the existing IR minimum (FighterAirPilot.FOX2_MIN), the self-damage guard. */
	public static final double SAFE_MIN = 85.0;
	/** IR seeker reach (FighterAirPilot.FOX2_MAX): beyond it the seeker cannot hold the target. */
	public static final double IR_REACH = 800.0;
	/** Radar missile reach (FighterAirPilot.BVR_FAR_MAX); the radar picture's own rMax caps it further when there is one. */
	public static final double RADAR_REACH = 2200.0;
	/** IR nose cone (FighterAirPilot.FOX2_NOSE); the radar shot keeps launch()'s own 18 degree BvrShotWindow.noseOn. */
	public static final double IR_NOSE = 0.95;
	public static final double RADAR_NOSE = Math.cos(Math.toRadians(18.0));
	/**
	 * Fire discipline, by time and not by range: after a launch the next one waits for the first to have had its flight (about
	 * range / FLIGHT_SPEED, at least SHOT_GAP, at most SHOT_HOLD_MAX ticks). Without it every missile left in the first seconds at
	 * maximum reach; with it the shots spread out as the fighter closes in.
	 */
	public static final int SHOT_GAP = 30;
	public static final int SHOT_HOLD_MAX = 200;
	public static final double FLIGHT_SPEED = 200.0;

	public static final int MAX_EVADES = 3;
	public static final int EVADE_MIN_TICKS = 40;
	public static final int EVADE_MAX_TICKS = 200;
	public static final int EVADE_CLEAR_TICKS = 20;
	public static final int EVADE_COOLDOWN = 200;
	/** Most the evade may open on the target (user: "允许拉开 200–300 格"). */
	public static final double EVADE_OPEN_MAX = 300.0;
	/** Beam heading off the missile line: 90 degrees, perpendicular to the inbound missile (三九). */
	public static final double EVADE_OFF_DEG = 90.0;

	public static final int ACT_FACE = 0;
	public static final int ACT_GUN = 1;
	public static final int ACT_BREAK = 2;
	public static final int ACT_EVADE = 3;

	public static final int WPN_NONE = 0;
	public static final int WPN_IR = 1;
	public static final int WPN_RADAR = 2;

	private long target;
	private boolean evading;
	private int evadeTicks;
	private int clearTicks;
	private int evades;
	private long cooldownUntil = Long.MIN_VALUE;
	private double evadeStart;
	private double evadeYaw;
	private int evadeSide;
	private double lastOpen;
	private double maxOpen;
	private long nextShot = Long.MIN_VALUE;

	/**
	 * Campaign noxes fighter on the graph BVR path, not the ace, switch on. Everything else (non-campaign hulls, ACM, the ace, the
	 * ground-attack and helicopter AIs, bombers) keeps its old envelope.
	 */
	public static boolean eligible(boolean on, boolean campaignUnit, boolean fighter, boolean ace, String blueprint, boolean graphBvr) {
		if (!on || !campaignUnit || !fighter || ace || !graphBvr || blueprint == null) return false;
		String b = blueprint.toLowerCase(Locale.ROOT);
		int c = b.indexOf(':');
		if (c >= 0) b = b.substring(c + 1);
		return b.startsWith("noxes") && !b.endsWith("-bomb") && !b.endsWith("-jdam");
	}

	/** A new target starts a new engagement (evade count back to zero). */
	public void target(long id) {
		if (id == target) return;
		target = id;
		evading = false;
		evadeTicks = 0;
		clearTicks = 0;
		evades = 0;
		cooldownUntil = Long.MIN_VALUE;
		nextShot = Long.MIN_VALUE;
	}

	/**
	 * One tick's motion. Yaw convention as DsAirSense: degrees of atan2(dx, dz). Missile position NaN = unknown (the target's bearing
	 * stands in for it).
	 */
	public int step(long now, double range, boolean inbound, double ox, double oz, double tx, double tz, double mx, double mz,
			double curYaw) {
		if (!Double.isFinite(range)) return ACT_FACE;
		if (evading) {
			evadeTicks++;
			clearTicks = inbound ? 0 : clearTicks + 1;
			lastOpen = range - evadeStart;
			if (lastOpen > maxOpen) maxOpen = lastOpen;
			if (lastOpen >= EVADE_OPEN_MAX || evadeTicks >= EVADE_MAX_TICKS
					|| clearTicks >= EVADE_CLEAR_TICKS && evadeTicks >= EVADE_MIN_TICKS || range < GUN_BREAK) {
				evading = false;
				evades++;
				cooldownUntil = now + EVADE_COOLDOWN;
			} else {
				evadeYaw = beam(ox, oz, tx, tz, mx, mz, evadeSide);
				return ACT_EVADE;
			}
		}
		if (range < GUN_BREAK) return ACT_BREAK;
		if (inbound && evades < MAX_EVADES && now >= cooldownUntil) {
			evading = true;
			evadeTicks = 0;
			clearTicks = 0;
			evadeStart = range;
			lastOpen = 0.0;
			double los = los(ox, oz, tx, tz, mx, mz);
			double a = wrap(los + EVADE_OFF_DEG), b = wrap(los - EVADE_OFF_DEG);
			evadeSide = Math.abs(wrap(a - curYaw)) <= Math.abs(wrap(b - curYaw)) ? 1 : -1;
			evadeYaw = beam(ox, oz, tx, tz, mx, mz, evadeSide);
			return ACT_EVADE;
		}
		return range <= GUN_HORIZ ? ACT_GUN : ACT_FACE;
	}

	/**
	 * Which missile to fire now, if any. irDot / radarDot: nose cosine to the target; radarReach: the radar picture's reach (NaN or
	 * non-positive = none, RADAR_REACH applies); roundFlying: one of our own missiles at this target is still in its first seconds.
	 */
	public int weapon(long now, int act, double range, double noseDot, double radarReach, int irLeft, int radarLeft,
			boolean roundFlying) {
		if (act == ACT_EVADE || act == ACT_BREAK || !Double.isFinite(range) || range < SAFE_MIN) return WPN_NONE;
		if (roundFlying || now < nextShot) return WPN_NONE;
		if (irLeft > 0 && range <= IR_REACH && noseDot >= IR_NOSE) return WPN_IR;
		double reach = radarReach > 0.0 && Double.isFinite(radarReach) ? Math.min(RADAR_REACH, radarReach) : RADAR_REACH;
		if (radarLeft > 0 && range <= reach && noseDot >= RADAR_NOSE) return WPN_RADAR;
		return WPN_NONE;
	}

	/** A launch went out at this range. */
	public void fired(long now, double range) {
		nextShot = now + holdTicks(range);
	}

	/** Ticks until the next launch after one at this range. */
	public static int holdTicks(double range) {
		double t = Double.isFinite(range) ? range / FLIGHT_SPEED * 20.0 : SHOT_HOLD_MAX;
		return (int) Math.round(Math.max(SHOT_GAP, Math.min(SHOT_HOLD_MAX, t)));
	}

	public boolean evading() {
		return evading;
	}

	public double evadeYaw() {
		return evadeYaw;
	}

	public int evades() {
		return evades;
	}

	/** Range opened on the target during the current / last evade. */
	public double lastOpen() {
		return lastOpen;
	}

	public double maxOpen() {
		return maxOpen;
	}

	private static double los(double ox, double oz, double tx, double tz, double mx, double mz) {
		double dx = mx - ox, dz = mz - oz;
		if (!Double.isFinite(dx) || !Double.isFinite(dz) || dx * dx + dz * dz < 1.0e-6) {
			dx = tx - ox;
			dz = tz - oz;
		}
		return Math.toDegrees(Math.atan2(dx, dz));
	}

	private static double beam(double ox, double oz, double tx, double tz, double mx, double mz, int side) {
		return wrap(los(ox, oz, tx, tz, mx, mz) + side * EVADE_OFF_DEG);
	}

	public static double wrap(double a) {
		double x = a % 360.0;
		if (x > 180.0) x -= 360.0;
		if (x < -180.0) x += 360.0;
		return x;
	}
}
