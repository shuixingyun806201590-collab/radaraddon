package com.yourname.radaraddon.ai.ship;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * ShipGuns' roster walk (a top-level class, no lambda on the tick path): among the block entities already loaded in the hull's shipyard
 * box (ExistingBlockEntities), the guns TAOV's cannon duck names: a CBC cannon mount (a TAOV structure turret when a cannon_companion shell
 * sits beside it), or a primary (yaw-axis) ordinance_tel; a tel's nested levels are driven through the primary and are not listed. Only
 * block entities on this hull count (VsPhysics.shipAt). Top-level class.
 */
public final class ShipGunCollector implements Consumer<BlockEntity> {
	final List<BlockEntity> found = new ArrayList<>();
	final List<Integer> kinds = new ArrayList<>();
	private final ServerLevel level;
	private final long sid;

	ShipGunCollector(ServerLevel level, long sid) {
		this.level = level;
		this.sid = sid;
	}

	@Override
	public void accept(BlockEntity be) {
		if (!(be instanceof ICannonAccess ic) || ic.taov$isRemoved()) return;
		int kind;
		if (be instanceof OrdinanceTelBlockEntity tel) {
			if (!tel.yawAxis()) return;
			kind = ShipGunAccess.KIND_TEL;
		} else if (be instanceof CannonMountBlockEntity) {
			kind = companion(be.getBlockPos()) ? ShipGunAccess.KIND_TURRET : ShipGunAccess.KIND_MOUNT;
		} else return;
		if (VsPhysics.shipId(VsPhysics.shipAt(level, be.getBlockPos())) != sid) return;
		found.add(be);
		kinds.add(kind);
	}

	/** A TAOV cannon_companion (the Create bearing shell of a structure turret) beside the mount. */
	private boolean companion(BlockPos pos) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockEntity n = ExistingBlockEntities.get(level, pos.relative(d));
			if (n != null && n.getClass().getName().endsWith("CannonCompanionBlockEntity")) return true;
		}
		return false;
	}
}
