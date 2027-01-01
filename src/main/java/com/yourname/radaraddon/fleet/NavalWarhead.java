package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.campaign.DispatchLoss;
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
		long measured=com.yourname.radaraddon.debug.CombatPerfProbe.start();
		try { explodeMeasured(source,hit,power); }
		finally {
			com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.SERVER_BURST_NS,measured);
			com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.SERVER_BURST_CALLS);
		}
	}

	private static void explodeMeasured(Entity source, Vec3 hit, float power) {
		if (!(source.level() instanceof ServerLevel level)) {
			return;
		}
		if (source instanceof FleetCruisemissileEntity
				&& !com.yourname.radaraddon.BreadMissileVsSafety.isArmed(source)) {
			FleetBurstDiag.navalRefused(source, hit, "unarmed");
			return;
		}
		Vec3 at = BlastWorldPoint.worldOrNull(level, hit);
		FleetRound round = FleetRound.of(source);
		boolean sam = round != null && round.airDefense();
		NavalAirHit air = sam ? findAir(level, at, Math.max(24.0, power * 3.0)) : NavalAirHit.NONE;
		float blast = air.id != 0L ? TaovHeBlast.VLS_POWER : power;
		if (!WeaponDestruction.beginTerminal(source, at, blast)) {
			// beginTerminal logs its own reason; this line adds the arming facts of the round.
			FleetBurstDiag.navalRefused(source, at != null ? at : hit, "terminal_refused");
			return;
		}
		FleetBurstDiag.navalDetonated(source, at, blast, air.id);
		if(sam) com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.SAM_EVENTS);
		if(round==FleetRound.PAC2 || round==FleetRound.PAC3_MSE)
			com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.PAC_EVENTS);
		if (!WeaponDestruction.withEntityDamage(level, source, at.x, at.y, at.z, blast)) {
			FleetBurstDiag.navalRefused(source, at, "entity_damage_refused");
		} else {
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
			// AH-1: the nearest airframe ship may be a flap / rotor sub-ship; the kill goes to its AI manager's ship.
			long aiId = air.id == 0L ? 0L : AiCombatMass.canonical(level, air.id);
			// Tracked aircraft use the same range falloff as other missiles, including misses and IFF vetoes.
			boolean managed = aiId > 0 && (WeaponDestructionService.airframeSettled(level, source, aiId)
					|| com.yourname.radaraddon.testflight.craft.CraftSessions.tracksDamage(level, aiId));
			if (!managed && aiId != 0L && AiCombatMass.isTaovAi(aiId)) {
				AiCombatMass.onPercent(level, at.x, at.y, at.z, source, aiId, AIR_KILL);
				vs = VsPhysics.mass(air.ship);
				eff = AiCombatMass.effectiveMass(aiId, vs);
				boolean dispatch = DispatchLoss.independentEnemy(level, aiId);
				AiCombatMass.sinkNow(level, aiId, vs);
				discarded = AiCombatMass.discardAi(level, aiId);
				if (discarded && AiCombatMass.confirmedAbsent(aiId)) {
					if (com.yourname.radaraddon.observer.ReplayCombatEvents.observing(level)) {
						com.yourname.radaraddon.observer.ReplayCombatEvents.destroyed(level,
								com.yourname.radaraddon.combat.ShipDamageEvents.launchShipOf(source),
								aiId,source.getUUID(),at);
					}
					if (dispatch) DispatchLoss.intercepted(level, aiId, source, at);
				}
			} else if (!managed) {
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
		}
		com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(level, source.getId());
		source.discard();
	}

	private static NavalAirHit findAir(ServerLevel level, Vec3 at, double reach) {
		if (at == null || reach <= 0.0) {
			return NavalAirHit.NONE;
		}
		NavalAirHit best = NavalAirHit.NONE;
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
				best = new NavalAirHit(id, ship);
			}
		}
		return best;
	}

	private static boolean airframe(ServerLevel level, long id, Object ship) {
		Vec3 pos = VsPhysics.worldPos(ship);
		int kind = DsContactKind.of(level, 0L, id, ship, pos, 48.0);
		return DsContactKind.air(kind);
	}

}
