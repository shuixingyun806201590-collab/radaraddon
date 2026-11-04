package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * BAL-2：把 {@link AirDefenseTier} 接到真实目标上。只读已加载的 VS 船与 TAOV 黑板，不改坐标、不 discard 弹体。
 * 顶层类，勿写内部类型。
 */
public final class AirDefenseHit {
	/** 近炸时按爆心多少格内最近的船判定目标（小于原 16 当量的 25.6 格拆块半径）。 */
	public static final double REACH = 12.0;

	private AirDefenseHit() {}

	public static AirDefenseTier tierOf(@Nullable Entity source) {
		if (source == null) return AirDefenseTier.NONE;
		FleetRound round = FleetRound.of(source);
		if (round != null) return AirDefenseTier.ofFleetId(round.id);
		return AirDefenseTier.ofClassName(source.getClass().getName());
	}

	/** 这条船按「船」算还是按「飞机」算（TAOV 类型优先，其次包围盒尺寸，未知当飞机）。 */
	public static boolean hullLike(@Nullable ServerLevel level, @Nullable Object ship, long shipId) {
		if (ship == null) return false;
		String type = null;
		if (level != null && shipId > 0L && AiCombatMass.isTaovAi(shipId)) {
			type = com.yourname.radaraddon.compat.taov.TaovAllyIff.aiType(level, shipId);
		}
		AABB box = VsPhysics.worldBounds(ship);
		double longest = box == null ? 0.0 : Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
		return AirDefenseTier.hullLike(type, longest);
	}

	/**
	 * 拆块 / 战役当量（也作为 TaovHeBlast.strike 的 power）。非防空弹、附近没船、目标是飞机：原值；目标是船：本档船体当量。
	 * x/y/z 可以是船坞坐标（碰撞点），也可以是世界坐标（近炸）。
	 */
	public static float blockPower(LevelAccessor world, @Nullable Entity source, double x, double y, double z, float airPower) {
		AirDefenseTier tier = tierOf(source);
		if (tier == AirDefenseTier.NONE || !(world instanceof ServerLevel level)) return airPower;
		if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) return airPower;
		Vec3 raw = new Vec3(x, y, z);
		Object ship = VsPhysics.shipAt(level, BlockPos.containing(raw));
		if (ship == null) {
			Vec3 at = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level, raw);
			if (at == null) at = raw;
			double best = REACH;
			for (Object s : com.yourname.radaraddon.destruction.WeaponDestructionService.shipCandidates(level, new AABB(at, at).inflate(REACH))) {
				AABB box = VsPhysics.worldBounds(s);
				if (box == null || VsPhysics.shipId(s) <= 0L) continue;
				double d = new Vec3(Math.max(box.minX, Math.min(at.x, box.maxX)), Math.max(box.minY, Math.min(at.y, box.maxY)),
						Math.max(box.minZ, Math.min(at.z, box.maxZ))).distanceTo(at);
				if (d <= best) {
					best = d;
					ship = s;
				}
			}
		}
		if (ship == null) return airPower;
		long id = VsPhysics.shipId(ship);
		boolean hull = hullLike(level, ship, id);
		float p = tier.blockPower(airPower, hull);
		if (p != airPower) {
			com.yourname.radaraddon.destruction.TerminalDiag.note("ad_hull", String.format(java.util.Locale.ROOT,
					"ad-tier %s hull ship=%d power %.1f->%.1f source=%s", tier, id, airPower, p,
					source == null ? "none" : source.getType().toShortString()));
		}
		return p;
	}
}
