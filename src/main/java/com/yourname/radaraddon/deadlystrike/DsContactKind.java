package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 空战目标粗分类：船 / 飞机 / 轰炸机。条件是「有一条像就认」，不必全中。
 * 顶层类，勿写内部类型。
 */
public final class DsContactKind {

	public static final int SHIP = 1;
	public static final int AIR = 2;
	public static final int BOMBER = 3;

	private static final double SEA_NEAR = 81.0;
	private static final double SKY = 90.0;
	private static final double LARGE = 28.0;
	private static final double SMALL = 22.0;
	private static final double AIR_CAP = 32.0;
	private static final ConcurrentHashMap<Long, Double> MAX_SPD = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> SAMPLES = new ConcurrentHashMap<>();

	private DsContactKind() {
	}

	public static int of(ServerLevel sl, long myId, long hisId, Object him, Vec3 worldPos, double ownSpd) {
		if (him == null || hisId == 0L || hisId == myId) {
			return SHIP;
		}
		String slug = VS2ReflectionHelper.getShipSlug(him);
		String label = sl == null ? "" : DsNoxesSpar.label(sl, hisId);
		if (DsNoxesSpar.rivals(sl, myId, hisId) || DsNoxesSpar.named(slug) || DsNoxesSpar.named(label)) {
			return AIR;
		}
		if (DsBomberAirframe.named(slug) || DsBomberAirframe.named(label)) {
			return BOMBER;
		}
		if (fighterNamed(slug) || fighterNamed(label)) {
			return AIR;
		}
		Vec3 pos = worldPos;
		if (pos == null) {
			pos = VS2ReflectionHelper.getRawPositionInWorld(him);
		}
		if (pos == null) {
			pos = VS2ReflectionHelper.getShipPos(him);
		}
		if (pos == null || !Double.isFinite(pos.y) || pos.y < -8.0 || pos.y > 900.0) {
			return SHIP;
		}
		Vec3 vel = VS2ReflectionHelper.getShipVelocity(him);
		double spd = vel == null ? 0.0 : vel.length();
		noteSpeed(hisId, spd);
		double max = MAX_SPD.getOrDefault(hisId, spd);
		int n = SAMPLES.getOrDefault(hisId, 0);
		double len = longest(him);
		boolean sea = pos.y < SEA_NEAR;
		boolean sky = pos.y > SKY;
		boolean large = len >= LARGE;
		boolean small = len > 0.0 && len < SMALL;
		boolean neverFast = n >= 30 && (max < ownSpd * 0.72 || max < AIR_CAP);
		boolean ownLike = spd >= ownSpd * 0.85 || max >= Math.max(ownSpd * 0.9, AIR_CAP);
		if (large && sky && !sea) {
			return BOMBER;
		}
		if (sea || (neverFast && !sky) || (large && !sky)) {
			return SHIP;
		}
		if (small && (ownLike || spd >= ownSpd * 0.7) && !sea) {
			return AIR;
		}
		if (small && sky) {
			return AIR;
		}
		return sky ? AIR : SHIP;
	}

	public static boolean air(int kind) {
		return kind == AIR || kind == BOMBER;
	}

	public static boolean ship(int kind) {
		return kind == SHIP;
	}

	public static String name(int kind) {
		if (kind == AIR) {
			return "AIR";
		}
		if (kind == BOMBER) {
			return "BOMBER";
		}
		if (kind == SHIP) {
			return "SHIP";
		}
		return "NONE";
	}

	private static void noteSpeed(long id, double spd) {
		if (id == 0L || !Double.isFinite(spd) || spd < 0.0) {
			return;
		}
		MAX_SPD.merge(id, spd, Math::max);
		SAMPLES.merge(id, 1, (a, b) -> a + 1 > 8000 ? 8000 : a + 1);
	}

	private static boolean fighterNamed(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("fighter") || s.contains("jet") || s.contains("mig")
				|| s.contains("su27") || s.contains("su-") || s.contains("j15")
				|| s.contains("j16") || s.contains("plane") || s.contains("f16")
				|| s.contains("f-16") || s.contains("aircraft") || s.contains("noxes");
	}

	private static double longest(Object ship) {
		AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
		if (box == null) {
			return 0.0;
		}
		double dx = box.maxX - box.minX;
		double dy = box.maxY - box.minY;
		double dz = box.maxZ - box.minZ;
		return Math.max(dx, Math.max(dy, dz));
	}
}
