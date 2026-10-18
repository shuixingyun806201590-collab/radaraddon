package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import com.yourname.radaraddon.deadlystrike.v2.DsActionProposal;
import com.yourname.radaraddon.deadlystrike.v2.DsExecutionReceipt;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsUnitAdapter;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Surface ships with a V2 brain move toward the snapshot aim and fire loaded mounts. */
public final class DsSurfaceDriver implements DsUnitAdapter {
	private final ServerLevel level;
	private final long shipId;

	public DsSurfaceDriver(ServerLevel level, long shipId) {
		this.level = level;
		this.shipId = shipId;
	}

	@Override
	public DsExecutionReceipt apply(DsActionProposal proposal, DsSituationSnapshot snap) {
		if (proposal == null) {
			return DsExecutionReceipt.blocked(proposal, "no proposal");
		}
		if (proposal.kind == DsActionKind.SALVO_WAIT || proposal.kind == DsActionKind.SALVO_OPEN) {
			return DsExecutionReceipt.accepted(proposal);
		}
		if (proposal.kind == DsActionKind.MINE_DROP) {
			return dropMine(proposal, snap);
		}
		if (proposal.kind == DsActionKind.PGM_RELEASE) {
			return firePgm(proposal, new Vec3(snap.aimX, snap.aimY, snap.aimZ));
		}
		if (weapon(proposal.kind)) {
			return fire(proposal);
		}
		if (!proposal.resources.contains("LOCOMOTION")) {
			return DsExecutionReceipt.blocked(proposal, "surface driver only moves or fires");
		}
		Object body = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		Vec3 own = body == null ? null : VS2ReflectionHelper.getShipPos(body);
		if (body == null || own == null) return DsExecutionReceipt.blocked(proposal, "ship unloaded");
        if (proposal.kind == DsActionKind.GRAPH_WAIT) {
            Vec3 velocity = VS2ReflectionHelper.getShipVelocity(body);
            if (velocity == null) return DsExecutionReceipt.blocked(proposal, "velocity unknown");
            double horizontal = Math.hypot(velocity.x, velocity.z);
            if (horizontal > .1) {
                double mass = Math.max(1000, VsPhysics.mass(body));
                double brake = Math.min(horizontal / 20, 6.0 / 80) * mass;
                VsPhysics.applyForce(body, new Vec3(-velocity.x / horizontal * brake, 0, -velocity.z / horizontal * brake));
            }
            return DsExecutionReceipt.accepted(proposal);
        }

		double ax = snap.aimX;
		double az = snap.aimZ;
		if (proposal.targetId != null && proposal.targetId.startsWith("LINE:")) {
			int line = lineOf(proposal.targetId);
			Vec3 nose = VS2ReflectionHelper.getShipNose(body);
			if (nose == null) nose = VS2ReflectionHelper.getShipForward(body);
			double hx = nose == null ? 0 : nose.x;
			double hz = nose == null ? 1 : nose.z;
			if (Double.isFinite(snap.aimX) && Double.isFinite(snap.aimZ)) {
				hx = snap.aimX - own.x;
				hz = snap.aimZ - own.z;
			}
			com.yourname.radaraddon.deadlystrike.v2.DsMineLines.freeze(snap.joint.teamKey, line, own.x, own.z, hx, hz);
			double[] at = com.yourname.radaraddon.deadlystrike.v2.DsMineLines.aim(snap.joint.teamKey, line, own.x, own.z);
			if (at == null) return DsExecutionReceipt.blocked(proposal, "no line");
			ax = at[0];
			az = at[1];
		} else if (Double.isFinite(ax) && Double.isFinite(az) && fanned(proposal)) {
			double[] fan = com.yourname.radaraddon.deadlystrike.v2.DsFanLogic.aim(own.x, own.z, ax, own.y, az,
					snap.joint.teamOrdinal, snap.joint.teamSize(),
					com.yourname.radaraddon.deadlystrike.v2.DsFanLogic.SPAN_DEG);
			ax = fan[0];
			az = fan[2];
		}
		if (!Double.isFinite(ax) || !Double.isFinite(az)) {
			return DsExecutionReceipt.blocked(proposal, "no aim");
		}
		double dx = ax - own.x;
		double dz = az - own.z;
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.5) return DsExecutionReceipt.accepted(proposal);
		double mass = Math.max(1000.0, VsPhysics.mass(body));
		double rate = Math.max(2.0, Math.min(12.0, proposal.speedMps <= 0 ? 6.0 : proposal.speedMps));
		double mag = mass * (rate / 80.0);
		VsPhysics.applyForce(body, new Vec3(dx / len * mag, 0.0, dz / len * mag));
		return DsExecutionReceipt.accepted(proposal);
	}

	private boolean fanned(DsActionProposal proposal) {
		com.yourname.radaraddon.deadlystrike.v2.DsBrainRuntime runtime =
				com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.get(shipId);
		return runtime != null && com.yourname.radaraddon.deadlystrike.v2.DsFanLogic.wanted(runtime.compiled.spec,
				proposal.instanceId);
	}

	private static boolean weapon(DsActionKind kind) {
		return kind == DsActionKind.AGM_FIRE || kind == DsActionKind.AAM_CLOSE || kind == DsActionKind.AAM_FAR
				|| kind == DsActionKind.ARM_FIRE || kind == DsActionKind.PGM_RELEASE || kind == DsActionKind.TORPEDO_RELEASE
				|| kind == DsActionKind.BOMB_RELEASE || kind == DsActionKind.COUNTERMEASURE;
	}

	private DsExecutionReceipt firePgm(DsActionProposal proposal, Vec3 fix) {
		// Block arg: 1 GPS, 2 laser, 3 TV. GPS goes to the fix point, it does not home on the ship.
		Vec3 gps = proposal.maneuverArg < 1.5 ? fix : null;
		return DsFireGate.tryPgm(level, firstHint(), shipOf(proposal.targetId), gps, proposal.maneuverArg >= 2.5
                ? com.yourname.radaraddon.deadlystrike.v2.DsGuidanceHint.TV : gps == null
                ? com.yourname.radaraddon.deadlystrike.v2.DsGuidanceHint.LASER
                : com.yourname.radaraddon.deadlystrike.v2.DsGuidanceHint.GPS) ? DsExecutionReceipt.fired(proposal, 1)
				: DsExecutionReceipt.blocked(proposal, "no round");
	}

	private DsExecutionReceipt fire(DsActionProposal proposal) {
        if (proposal.kind == DsActionKind.COUNTERMEASURE)
            return DsFireGate.trySmoke(level, firstHint()) ? DsExecutionReceipt.fired(proposal, 1)
                    : DsExecutionReceipt.blocked(proposal, "no defensive round admitted");
		long target = shipOf(proposal.targetId);
		if (proposal.kind == DsActionKind.TORPEDO_RELEASE) {
			return DsFireGate.tryTorpedo(level, firstHint()) ? DsExecutionReceipt.fired(proposal, 1)
					: DsExecutionReceipt.blocked(proposal, "no round");
		}
		if (proposal.kind == DsActionKind.ARM_FIRE) {
			return DsFireGate.tryArm(level, firstHint(), target) ? DsExecutionReceipt.fired(proposal, 1)
					: DsExecutionReceipt.blocked(proposal, "no round");
		}
		if (target <= 0L) return DsExecutionReceipt.blocked(proposal, "no target");
		DsLoadout load = DsLoadoutScan.of(level, shipId);
		if (load.slots.isEmpty()) return DsExecutionReceipt.blocked(proposal, "no mounts");
		DsEngagePolicy policy = DsPolicyStore.policy(shipId);
		if (DsFireGate.cooling(level, shipId, policy)) return DsExecutionReceipt.blocked(proposal, "cooling");
		boolean air = proposal.kind == DsActionKind.AAM_CLOSE || proposal.kind == DsActionKind.AAM_FAR;
		int fired = 0;
		for (DsWeaponSlot slot : load.slots) {
			if (!policy.allows(slot) || !match(proposal.kind, slot)) continue;
			if (DsFireGate.fireSlot(level, slot, target, policy, air)) {
				fired++;
				break;
			}
		}
		if (fired <= 0) return DsExecutionReceipt.blocked(proposal, "no round");
		DsFireGate.markFired(level, shipId, policy);
		return DsExecutionReceipt.fired(proposal, fired);
	}

	private DsExecutionReceipt dropMine(DsActionProposal proposal, DsSituationSnapshot snap) {
		int line = lineOf(proposal.targetId);
		Object body = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		Vec3 own = body == null ? null : VS2ReflectionHelper.getShipPos(body);
		if (own == null) return DsExecutionReceipt.blocked(proposal, "ship unloaded");
		double spacing = proposal.maneuverArg > 1 ? proposal.maneuverArg : 24;
		if (!com.yourname.radaraddon.deadlystrike.v2.DsMineLines.spacingOk(snap.joint.teamKey, line, own.x, own.z, spacing)) {
			return DsExecutionReceipt.blocked(proposal, "spacing");
		}
		if (DsFireGate.tryAirMine(level, firstHint())) {
			com.yourname.radaraddon.deadlystrike.v2.DsMineLines.markDrop(snap.joint.teamKey, line, own.x, own.z);
			return DsExecutionReceipt.fired(proposal, 1);
		}
		if (DsFireGate.tryMineRail(level, shipId, proposal.proposalId, snap.joint.teamKey, line)) {
			return DsExecutionReceipt.accepted(proposal);
		}
		return DsExecutionReceipt.blocked(proposal, "no round");
	}

	private BlockPos firstHint() {
		DsLoadout load = DsLoadoutScan.of(level, shipId);
		return load.slots.isEmpty() ? BlockPos.ZERO : load.slots.get(0).pos;
	}

	static boolean match(DsActionKind kind, DsWeaponSlot slot) {
		if (kind == DsActionKind.AAM_CLOSE) return slot.closeAam() || slot.samLike();
		if (kind == DsActionKind.AAM_FAR) return slot.farAam() || slot.samLike();
		if (kind == DsActionKind.AGM_FIRE) {
			return slot.agm() || slot.surfaceStrike() || (slot.channel == DsWeaponChannel.ORDINANCE && !slot.samLike() && !slot.airToAir()
					&& !slot.arm() && !slot.pgm() && !slot.torpedo() && !slot.airMine() && !slot.mineRail());
		}
		if (kind == DsActionKind.BOMB_RELEASE) return slot.littleBomb();
		if (kind == DsActionKind.ARM_FIRE) return slot.arm();
		if (kind == DsActionKind.PGM_RELEASE) return slot.pgm();
		if (kind == DsActionKind.TORPEDO_RELEASE) return slot.torpedo();
		if (kind == DsActionKind.MINE_DROP) return slot.airMine() || slot.mineRail();
		return false;
	}

	private static int lineOf(String targetId) {
		if (targetId == null || !targetId.startsWith("LINE:")) return 1;
		try {
			return Math.max(1, Integer.parseInt(targetId.substring(5)));
		} catch (NumberFormatException ex) {
			return 1;
		}
	}

	private static long shipOf(String targetId) {
		if (targetId == null || targetId.isBlank() || targetId.startsWith("LINE") || "rwr".equals(targetId)) return 0L;
		String raw = targetId.startsWith("g") ? targetId.substring(1) : targetId;
		try {
			return Long.parseLong(raw);
		} catch (NumberFormatException ex) {
			return 0L;
		}
	}
}
