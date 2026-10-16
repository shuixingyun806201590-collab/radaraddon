package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import com.yourname.radaraddon.deadlystrike.v2.DsActionProposal;
import com.yourname.radaraddon.deadlystrike.v2.DsExecutionReceipt;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsUnitAdapter;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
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
		if (proposal.kind == DsActionKind.SALVO_WAIT || proposal.kind == DsActionKind.SALVO_OPEN
				|| proposal.kind == DsActionKind.GRAPH_WAIT) {
			return DsExecutionReceipt.accepted(proposal);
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
		if (!Double.isFinite(snap.aimX) || !Double.isFinite(snap.aimZ)) {
			return DsExecutionReceipt.blocked(proposal, "no aim");
		}
		double dx = snap.aimX - own.x;
		double dz = snap.aimZ - own.z;
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.5) return DsExecutionReceipt.accepted(proposal);
		double mass = Math.max(1000.0, VsPhysics.mass(body));
		double rate = Math.max(2.0, Math.min(12.0, proposal.speedMps <= 0 ? 6.0 : proposal.speedMps));
		double mag = mass * (rate / 80.0);
		VsPhysics.applyForce(body, new Vec3(dx / len * mag, 0.0, dz / len * mag));
		return DsExecutionReceipt.accepted(proposal);
	}

	private static boolean weapon(DsActionKind kind) {
		return kind == DsActionKind.AGM_FIRE || kind == DsActionKind.AAM_CLOSE || kind == DsActionKind.AAM_FAR
				|| kind == DsActionKind.ARM_FIRE || kind == DsActionKind.PGM_RELEASE || kind == DsActionKind.TORPEDO_RELEASE
				|| kind == DsActionKind.BOMB_RELEASE || kind == DsActionKind.COUNTERMEASURE;
	}

	private DsExecutionReceipt fire(DsActionProposal proposal) {
		long target = shipOf(proposal.targetId);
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

	private static boolean match(DsActionKind kind, DsWeaponSlot slot) {
		if (kind == DsActionKind.AAM_CLOSE) return slot.closeAam() || slot.samLike();
		if (kind == DsActionKind.AAM_FAR) return slot.farAam() || slot.samLike();
		if (kind == DsActionKind.AGM_FIRE) return slot.agm();
		if (kind == DsActionKind.BOMB_RELEASE) return slot.littleBomb();
		return slot.loaded;
	}

	private static long shipOf(String targetId) {
		if (targetId == null || targetId.isBlank()) return 0L;
		String raw = targetId.startsWith("g") ? targetId.substring(1) : targetId;
		try {
			return Long.parseLong(raw);
		} catch (NumberFormatException ex) {
			return 0L;
		}
	}
}
