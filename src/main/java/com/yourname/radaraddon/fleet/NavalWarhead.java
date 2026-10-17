package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.deadlystrike.DsContactKind;
import com.yourname.radaraddon.destruction.*;
import com.yourname.radaraddon.munitions.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;

/** One terminal event for the new naval ammunition. No secondary vanilla explosion. */
public final class NavalWarhead {
	private static final double AIR_KILL = 0.95;

	private NavalWarhead() {
	}

	public static void explode(Entity source, Vec3 hit, float power) {
		if (!(source.level() instanceof ServerLevel level)) {
			return;
		}
		if (source instanceof FleetCruisemissileEntity
				&& !com.yourname.radaraddon.BreadMissileVsSafety.isArmed(source)) {
			return;
		}
		Vec3 at = BlastWorldPoint.worldOrNull(level, hit);
		FleetRound round = FleetRound.of(source);
		boolean sam = round != null && round.airDefense();
		AirHit air = sam ? findAir(level, at, Math.max(24.0, power * 3.0)) : AirHit.NONE;
		float blast = air.id != 0L ? TaovHeBlast.VLS_POWER : power;
		if (!WeaponDestruction.beginTerminal(source, at, blast)) {
			return;
		}
		if (WeaponDestruction.withEntityDamage(level, source, at.x, at.y, at.z, blast)) {
			if (source instanceof NavalMineEntity) {
				var pos = net.minecraft.core.BlockPos.containing(at);
				boolean water = source.isInWater() || (level.hasChunkAt(pos)
						&& level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER));
				com.yourname.radaraddon.torpedo.TorpedoExplosionEffects.particles(level, at, water, 1.6f);
				com.yourname.radaraddon.torpedo.TorpedoExplosionEffects.sound(level, at, 1.35f);
			} else {
				byte fx = air.id != 0L ? WeaponSpectacle.HANGDAN : WeaponSpectacle.SMALL;
				WeaponSpectacle.broadcast(level, at.x, at.y, at.z, fx, blast);
				level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
						net.minecraft.sounds.SoundSource.HOSTILE, 4, .85f);
			}
			boolean discarded = false;
			double vs = 0.0;
			double eff = 0.0;
			if (air.id != 0L && AiCombatMass.isTaovAi(air.id)) {
				AiCombatMass.onPercent(level, at.x, at.y, at.z, source, air.id, AIR_KILL);
				vs = VsPhysics.mass(air.ship);
				eff = AiCombatMass.effectiveMass(air.id, vs);
				AiCombatMass.sinkNow(level, air.id, vs);
				discarded = AiCombatMass.discardAi(level, air.id);
			} else {
				double reach = Math.max(12.0, blast * 2.0);
				for (Object ship : WeaponDestructionService.shipCandidates(level, new AABB(at, at).inflate(reach))) {
					long id = VsPhysics.shipId(ship);
					AABB box = VsPhysics.worldBounds(ship);
					if (box == null || id <= 0L) {
						continue;
					}
					Vec3 nearest = new Vec3(Math.max(box.minX, Math.min(at.x, box.maxX)),
							Math.max(box.minY, Math.min(at.y, box.maxY)),
							Math.max(box.minZ, Math.min(at.z, box.maxZ)));
					if (nearest.distanceToSqr(at) > reach * reach) {
						continue;
					}
					if (!AiCombatMass.isTaovAi(id)) {
						continue;
					}
					AiCombatMass.onBurst(level, at.x, at.y, at.z, blast, source, id);
				}
			}
			// #region agent log
			try {
				java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
						"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"S1\",\"runId\":\"post-fix\",\"location\":\"NavalWarhead.explode\",\"message\":\"sam-hit\",\"data\":{\"sid\":"
								+ air.id + ",\"air\":" + (air.id != 0L) + ",\"ai\":"
								+ (air.id != 0L && AiCombatMass.isTaovAi(air.id)) + ",\"power\":" + power
								+ ",\"blast\":" + blast + ",\"discarded\":" + discarded + ",\"vs\":" + vs
								+ ",\"eff\":" + eff + ",\"round\":\"" + (round == null ? "" : round.id)
								+ "\"},\"timestamp\":" + System.currentTimeMillis() + "}\n",
						java.nio.charset.StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE,
						java.nio.file.StandardOpenOption.APPEND);
			} catch (Throwable ignoredLog) {
			}
			// #endregion
		}
		com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(level, source.getId());
		source.discard();
	}

	private static AirHit findAir(ServerLevel level, Vec3 at, double reach) {
		if (at == null || reach <= 0.0) {
			return AirHit.NONE;
		}
		AirHit best = AirHit.NONE;
		double bestD = reach * reach;
		for (Object ship : WeaponDestructionService.shipCandidates(level, new AABB(at, at).inflate(reach))) {
			long id = VsPhysics.shipId(ship);
			AABB box = VsPhysics.worldBounds(ship);
			if (box == null || id <= 0L || !airframe(level, id, ship)) {
				continue;
			}
			Vec3 nearest = new Vec3(Math.max(box.minX, Math.min(at.x, box.maxX)),
					Math.max(box.minY, Math.min(at.y, box.maxY)),
					Math.max(box.minZ, Math.min(at.z, box.maxZ)));
			double d = nearest.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = new AirHit(id, ship);
			}
		}
		return best;
	}

	private static boolean airframe(ServerLevel level, long id, Object ship) {
		Vec3 pos = VsPhysics.worldPos(ship);
		int kind = DsContactKind.of(level, 0L, id, ship, pos, 48.0);
		return DsContactKind.air(kind);
	}

	private record AirHit(long id, Object ship) {
		static final AirHit NONE = new AirHit(0L, null);
	}
}
