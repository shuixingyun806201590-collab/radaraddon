package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsActionProposal;
import com.yourname.radaraddon.deadlystrike.v2.DsExecutionReceipt;
import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsUnitAdapter;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Surface ships with a V2 brain move toward the snapshot aim. Weapons stay on their own mounts. */
public final class DsSurfaceDriver implements DsUnitAdapter {
	private final ServerLevel level;
	private final long shipId;

	public DsSurfaceDriver(ServerLevel level, long shipId) {
		this.level = level;
		this.shipId = shipId;
	}

	@Override
	public DsExecutionReceipt apply(DsActionProposal proposal, DsSituationSnapshot snap) {
		if (proposal == null || !proposal.resources.contains("LOCOMOTION")) {
			return DsExecutionReceipt.blocked(proposal, "surface driver only moves");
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
}
