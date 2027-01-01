package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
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
 * BAL-2：把 {@link AirDefenseTier} 接到真实目标上。飞机 / 船的区分复用现有判断：TAOV AI 用黑板类型
 * （{@link TaovAllyIff#isAircraftType}），其他 VS 船用近防炮的离地判断（{@link CiwsVsTargeting#airborne}）。
 * 只读已加载的 VS 船与 TAOV 黑板，不改坐标、不 discard 弹体。顶层类，勿写内部类型。
 */
public final class AirDefenseHit {
	/** 近炸时看爆心多少格内的船（小于原 16 当量的 25.6 格拆块半径）。 */
	public static final double REACH = 12.0;

	private AirDefenseHit() {}

	public static AirDefenseTier tierOf(@Nullable Entity source) {
		if (source == null) return AirDefenseTier.NONE;
		FleetRound round = FleetRound.of(source);
		if (round != null) return AirDefenseTier.ofFleetId(round.id);
		return AirDefenseTier.ofClassName(source.getClass().getName());
	}

	/** 这条船按「船」算还是按「飞机」算；拿不准当飞机。 */
	public static boolean hullLike(@Nullable ServerLevel level, @Nullable Object ship, long shipId) {
		if (level == null || ship == null) return false;
		Boolean taovAircraft = null;
		if (shipId > 0L && AiCombatMass.isTaovAi(shipId)) {
			String type = TaovAllyIff.aiType(level, shipId);
			if (type != null && !type.isEmpty()) taovAircraft = TaovAllyIff.isAircraftType(type);
		}
		Vec3 centre = VsPhysics.worldPos(ship);
		if (taovAircraft == null && centre == null) return false;
		return AirDefenseTier.hullLike(taovAircraft, taovAircraft == null && CiwsVsTargeting.airborne(level, centre));
	}

	/** 空空弹落地上限。便携弹等较低的原始值不可被抬高。 */
	static float groundPower(AirDefenseTier tier, float airPower) {
		return switch (tier) {
			case SRAAM -> Math.min(airPower, 6.0F);
			case MRAAM -> Math.min(airPower, 8.0F);
			default -> airPower;
		};
	}

	/**
	 * 拆块 / 战役当量。附近有飞机就保留原值，只有船则应用船体上限，无船时应用落地上限。
	 * x/y/z 可以是船坞坐标（碰撞点），也可以是世界坐标（近炸）。
	 */
	public static float blockPower(LevelAccessor world, @Nullable Entity source, double x, double y, double z, float airPower) {
		AirDefenseTier tier = tierOf(source);
		if (tier == AirDefenseTier.NONE || !(world instanceof ServerLevel level)) return airPower;
		if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) return groundPower(tier, airPower);
		Vec3 raw = new Vec3(x, y, z);
		long hullId = 0L;
		Object hit = VsPhysics.shipAt(level, BlockPos.containing(raw));
		if (hit != null) {
			long id = VsPhysics.shipId(hit);
			if (!hullLike(level, hit, id)) return airPower;
			hullId = id;
		}
		Vec3 at = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level, raw);
		if (at == null) at = raw;
		for (Object s : com.yourname.radaraddon.destruction.WeaponDestructionService.shipCandidates(level, new AABB(at, at).inflate(REACH))) {
			AABB box = VsPhysics.worldBounds(s);
			long id = VsPhysics.shipId(s);
			if (box == null || id <= 0L || id == hullId) continue;
			double d = new Vec3(Math.max(box.minX, Math.min(at.x, box.maxX)), Math.max(box.minY, Math.min(at.y, box.maxY)),
					Math.max(box.minZ, Math.min(at.z, box.maxZ))).distanceTo(at);
			if (d > REACH) continue;
			// Any aircraft near the burst keeps the old blast: aircraft damage must not change.
			if (!hullLike(level, s, id)) return airPower;
			if (hullId == 0L) hullId = id;
		}
		if (hullId == 0L) return groundPower(tier, airPower);
		float p = tier.blockPower(airPower, true);
		if (p != airPower) {
			com.yourname.radaraddon.destruction.TerminalDiag.note("ad_hull", String.format(java.util.Locale.ROOT,
					"ad-tier %s hull ship=%d power %.1f->%.1f source=%s", tier, hullId, airPower, p,
					source == null ? "none" : source.getType().toShortString()));
		}
		return p;
	}
}
