package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Collection;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/**
 * TURRET-P5: the game side of {@link TurretBallast} - reading a ship's mass and centre of mass, counting the blocks a
 * part still carries, and saying / taking back a share of weight through {@code VsPhysics.turretLoad}. Used by the ring
 * (the turret's blocks), the trunnion (its gun) and {@link TurretWrecks} (a turret jammed on its ship). Server thread.
 * Top-level class.
 */
public final class TurretBallastLoad {
	private TurretBallastLoad() {}

	/** The centre of the turret's pivot cell (the block on the ring), in the frame of {@code VsPhysics.centerOfMassInShip}. */
	public static double[] pivot(BlockPos ring) {
		BlockPos p = TurretAssembler.pivot(ring);
		return new double[] {p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5};
	}

	/** {mass, cx, cy, cz} of the ship now; null when it cannot be read (never the 100 t fallback of {@code VsPhysics.mass}). */
	@Nullable
	public static double[] reading(@Nullable Object ship) {
		if (ship == null) {
			return null;
		}
		double m = VsPhysics.inertiaMassOrNaN(ship);
		Vec3 c = VsPhysics.centerOfMassInShip(ship);
		if (Double.isNaN(m) || c == null) {
			return null;
		}
		return new double[] {m, c.x, c.y, c.z};
	}

	/** What left the ship between two {@link #reading}s: {mass, rx, ry, rz} from the pivot of {@code ring}; null: nothing to put back. */
	@Nullable
	public static double[] removed(@Nullable double[] before, @Nullable double[] after, BlockPos ring) {
		if (before == null || after == null) {
			return null;
		}
		return TurretBallast.removed(before[0], new double[] {before[1], before[2], before[3]}, after[0], new double[] {after[1], after[2], after[3]}, pivot(ring));
	}

	/** This ship gets turret loads: it is there and carries no wheel / track and no leg controller (asked every tick: wheels may be fitted later). */
	public static boolean applies(@Nullable Object ship) {
		return ship != null && TurretBallast.applies(VsPhysics.wheelControllerIfPresent(ship) != null, VsPhysics.footControllerIfPresent(ship) != null);
	}

	/**
	 * Blocks of the part that really left the shipyard: not air, and not a stand-in of a live block (those blocks are
	 * still on the hull). {@code live}: the live blocks' positions, {@code pivot} the turret's pivot cell.
	 */
	public static int blocks(@Nullable CranePartEntity part, BlockPos pivotCell, Collection<BlockPos> live) {
		return blocks(part,pivotCell,live,null);
	}

	// Initial mass and centre are measured across the complete removal, including all children.
	// Apply only the change of first moment caused by rotation, with the same per-cell share as damage.
	static int weigh(TurretRingBlockEntity ring, CranePartEntity part, double[] shift) {
		var pivot=TurretAssembler.pivot(ring.getBlockPos());
		var live=ring.liveCells();
		int n=blocks(part,pivot,live);
		double[] sum=new double[3];
		for(var group:ring.groups()){
			if(group.partId==null)continue;
			if(group.child()==null || !group.child().isAlive())return -1;
			double[] xyz=new double[3];
			int weight=blocks(group.child(),pivot,live,xyz);
			if(weight==0)continue;
			Vec3 start=new Vec3(xyz[0],xyz[1],xyz[2]).scale(1d/weight);
			Vec3 delta=group.turn(start).subtract(start).scale(weight);
			sum[0]+=delta.x; sum[1]+=delta.y; sum[2]+=delta.z;
			n+=weight;
		}
		for(int i=0;i<3;i++)shift[i]=sum[i]/Math.max(1,n);
		return n;
	}

	private static int blocks(CranePartEntity part, BlockPos pivotCell, Collection<BlockPos> live, double[] moment) {
		Contraption c = part == null ? null : part.getContraption();
		if (c == null) {
			return 0;
		}
		int n = 0;
		for (Map.Entry<BlockPos, StructureBlockInfo> e : c.getBlocks().entrySet()) {
			if (!e.getValue().state().isAir() && !live.contains(pivotCell.offset(e.getKey()))) {
				if(moment!=null){
					moment[0]+=e.getKey().getX();
					moment[1]+=e.getKey().getY();
					moment[2]+=e.getKey().getZ();
				}
				n++;
			}
		}
		return n;
	}

	/**
	 * The share under {@code key} said for this tick: {@code massKg} whose centre was built at {@code rel} from the pivot
	 * of {@code ring}, the turret at {@code yawDeg}, {@code blocksNow} of {@code blocksAt} blocks left. False (and the
	 * share taken back): no ship here, a ship on wheels or legs, or no weight.
	 */
	public static boolean say(Level level, BlockPos ring, long key, double massKg, double[] rel, int blocksNow, int blocksAt, double yawDeg) {
		Object ship = VsPhysics.shipAt(level, ring);
		double w = applies(ship) ? TurretBallast.weight(massKg, blocksNow, blocksAt) : 0.0;
		if (ship == null) {
			return false;
		}
		double[] p = TurretBallast.point(rel, pivot(ring), yawDeg);
		return VsPhysics.turretLoad(ship, key, w, p[0], p[1], p[2]) && w > 0.0;
	}

	/** The share under {@code key} taken back now. */
	public static void drop(@Nullable Level level, BlockPos ring, long key) {
		Object ship = level == null ? null : VsPhysics.shipAt(level, ring);
		if (ship != null) {
			VsPhysics.turretLoad(ship, key, 0.0, 0.0, 0.0, 0.0);
		}
	}
}
