package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 僚机攻击窗口：友机缠斗时第二架拉开约 400m，破 S 再掉头打同一架敌机。
 * 顶层类，禁止内部类型。
 */
public final class DsGunWindow {

	public static final double PULL = 400.0;
	public static final double MERGE = 160.0;
	public static final double OFFSET = 110.0;
	public static final double PASS = 48.0;
	public static final int NONE = 0;
	public static final int PULLING = 1;
	public static final int BREAK_S = 2;
	public static final int COMMIT = 3;

	private static final ConcurrentHashMap<Long, Long> AIM = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> AIM_AT = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, double[]> POS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> PHASE = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> PHASE_AT = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> SIDE = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, double[]> WP = new ConcurrentHashMap<>();

	private DsGunWindow() {
	}

	public static void publish(long me, long tgt, double ox, double oz, double range, double ex, double ez, long now) {
		if (me <= 0L) {
			return;
		}
		AIM.put(me, tgt);
		AIM_AT.put(me, now);
		POS.put(me, new double[]{ox, oz, range, ex, ez});
	}

	public static int phaseOf(long me) {
		return PHASE.getOrDefault(me, NONE);
	}

	/** 敌方僚机正以破S/进攻窗口冲向我或队友时，优先打这架助攻机。 */
	public static long cutOffHelper(ServerLevel sl, long me, Vec3 own, long now) {
		if (sl == null || me <= 0L || own == null) {
			return 0L;
		}
		long best = 0L;
		double bestScore = -1.0e9;
		for (var e : AIM.entrySet()) {
			long foe = e.getKey();
			long victim = e.getValue();
			if (foe == me || stale(foe, now) || ally(sl, me, foe)) {
				continue;
			}
			if (victim != me && !ally(sl, me, victim)) {
				continue;
			}
			int ph = PHASE.getOrDefault(foe, NONE);
			if (ph != BREAK_S && ph != COMMIT) {
				continue;
			}
			double[] p = POS.get(foe);
			if (p == null || p.length < 3) {
				continue;
			}
			double r = Math.hypot(own.x - p[0], own.z - p[1]);
			double score = (ph == COMMIT ? 220.0 : 90.0) - r * 0.12;
			if (p[2] > 40.0 && p[2] < 320.0) {
				score += 90.0;
			}
			if (score > bestScore) {
				bestScore = score;
				best = foe;
			}
		}
		return best;
	}

	public static long sharedEnemy(ServerLevel sl, long me, Vec3 own, long now) {
		if (sl == null || me <= 0L || own == null) {
			return 0L;
		}
		long best = 0L;
		double bestD = Double.MAX_VALUE;
		for (var e : AIM.entrySet()) {
			long friend = e.getKey();
			if (friend == me || !ally(sl, me, friend) || stale(friend, now)) {
				continue;
			}
			long tgt = e.getValue();
			double[] p = POS.get(friend);
			// A wingman's target is not ours when it is our own friend (its /radar_ai feud peer, same team): FF-1, user 10-28.
			if (tgt <= 0L || tgt == me || ally(sl, me, tgt) || p == null || p.length < 5 || p[2] > MERGE) {
				continue;
			}
			double d = Math.hypot(own.x - p[3], own.z - p[4]);
			if (d < bestD) {
				bestD = d;
				best = tgt;
			}
		}
		return best;
	}

	public static int tick(ServerLevel sl, long me, Vec3 own, long enemy, double range, long now) {
		if (sl == null || me <= 0L || enemy <= 0L || own == null) {
			return NONE;
		}
		int prev = PHASE.getOrDefault(me, NONE);
		double[] pos = POS.get(me);
		double ex = pos != null && pos.length >= 5 ? pos[3] : own.x;
		double ez = pos != null && pos.length >= 5 ? pos[4] : own.z;
		if (prev == COMMIT) {
			long age = now - PHASE_AT.getOrDefault(me, now);
			if (range < PASS || age > 160L) {
				clearPhase(me);
				return NONE;
			}
			return COMMIT;
		}
		if (prev == BREAK_S) {
			double[] w = WP.get(me);
			double d = w == null ? 0.0 : Math.hypot(own.x - w[0], own.z - w[1]);
			long age = now - PHASE_AT.getOrDefault(me, now);
			if (d < 36.0 || age > 100L) {
				PHASE.put(me, COMMIT);
				PHASE_AT.put(me, now);
				return COMMIT;
			}
			return BREAK_S;
		}
		if (prev == PULLING && range >= PULL) {
			enterBreakS(me, own, ex, ez, now);
			return BREAK_S;
		}
		if (trailer(sl, me, own, enemy, range, now) && range < PULL) {
			if (prev != PULLING) {
				PHASE.put(me, PULLING);
				PHASE_AT.put(me, now);
				SIDE.put(me, (me & 1L) == 0L ? 1 : -1);
			}
			return PULLING;
		}
		if (prev != NONE) {
			clearPhase(me);
		}
		return NONE;
	}

	public static double aimX(long me) {
		double[] w = WP.get(me);
		return w == null ? Double.NaN : w[0];
	}

	public static double aimZ(long me) {
		double[] w = WP.get(me);
		return w == null ? Double.NaN : w[1];
	}

	public static boolean trailer(ServerLevel sl, long me, Vec3 own, long enemy, double myRange, long now) {
		if (sl == null || me <= 0L || enemy <= 0L || own == null || !(myRange < PULL + 120.0)) {
			return false;
		}
		for (var e : AIM.entrySet()) {
			long friend = e.getKey();
			if (friend == me || e.getValue() != enemy || !ally(sl, me, friend) || stale(friend, now)) {
				continue;
			}
			double[] p = POS.get(friend);
			if (p == null || p[2] > MERGE) {
				continue;
			}
			if (p[2] + 4.0 < myRange || (Math.abs(p[2] - myRange) < 4.0 && friend < me)) {
				return true;
			}
		}
		return false;
	}

	private static void enterBreakS(long me, Vec3 own, double ex, double ez, long now) {
		int side = SIDE.getOrDefault(me, 1);
		double hx = own.x - ex;
		double hz = own.z - ez;
		double n = Math.hypot(hx, hz);
		if (n < 1.0e-4) {
			hx = 0.0;
			hz = 1.0;
			n = 1.0;
		}
		hx /= n;
		hz /= n;
		double px = -hz * side;
		double pz = hx * side;
		WP.put(me, new double[]{ex + px * OFFSET + hx * 28.0, ez + pz * OFFSET + hz * 28.0});
		PHASE.put(me, BREAK_S);
		PHASE_AT.put(me, now);
	}

	private static void clearPhase(long me) {
		PHASE.remove(me);
		PHASE_AT.remove(me);
		WP.remove(me);
	}

	private static boolean stale(long id, long now) {
		return now - AIM_AT.getOrDefault(id, 0L) > 40L;
	}

	private static boolean ally(ServerLevel sl, long a, long b) {
		if (DsNoxesSpar.rivals(sl, a, b)) {
			return false;
		}
		return IffRegistry.isFriend(sl, a, b) || TaovAllyIff.isSameTeamOrAlly(sl, a, b);
	}

	public static void forget(long me) {
		if (me <= 0L) {
			return;
		}
		AIM.remove(me);
		AIM_AT.remove(me);
		POS.remove(me);
		clearPhase(me);
		SIDE.remove(me);
	}
}
