package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * CREW-P3T part A: what the crew's gun back end ({@code crew/backend}) asks of a turret - ring plus trunnion gun. It
 * finds the turret a gunner uses, turns a world point into the turret's own angles, keeps the lease, reads and takes the
 * ammunition stowed in the turret, and wraps ring + gun as the ground gunnery's {@link GroundTurretPort}. Laying and
 * firing themselves are the ring's and the trunnion's {@code who} methods. Server thread; the reads have no side effect.
 * Top-level class.
 */
public final class TurretGunPort {
	/** How far above the gun's pivot the sight sits (blocks). */
	public static final double SIGHT_UP = 0.75;
	private static final Comparator<BlockPos> YARD_ORDER = Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ)
			.thenComparingInt(BlockPos::getX);

	private TurretGunPort() {}

	/** The active turrets (not stowing) of this ship, in shipyard order. From the active-ring table: no block scan. */
	public static List<TurretRingBlockEntity> all(ServerLevel level, @Nullable Object ship) {
		List<TurretRingBlockEntity> out = new ArrayList<>();
		if (ship == null) {
			return out;
		}
		long id = VsPhysics.shipId(ship);
		for (TurretRingBlockEntity ring : TurretHits.activeRings()) {
			if (ring == null || ring.isRemoved() || ring.getLevel() != level || !ring.active() || ring.stowing()) {
				continue;
			}
			Object at = VsPhysics.shipAt(level, ring.getBlockPos());
			if (at != null && VsPhysics.shipId(at) == id) {
				out.add(ring);
			}
		}
		out.sort((a, b) -> YARD_ORDER.compare(a.getBlockPos(), b.getBlockPos()));
		return out;
	}

	/**
	 * User 11-18 (Q-T2): of this ship's active turrets with a gun, the one nearest to the gunner's seat (shipyard cell
	 * centres); equally near: the first in shipyard order. Null: none. Stateless - a turret stowed or stripped of its gun
	 * drops out at once.
	 */
	@Nullable
	public static TurretRingBlockEntity nearest(ServerLevel level, @Nullable Object ship, BlockPos seatYard) {
		TurretRingBlockEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (TurretRingBlockEntity ring : all(level, ship)) {
			if (gun(ring) == null) {
				continue;
			}
			double d = ring.getBlockPos().distSqr(seatYard);
			if (d < bestD) {   // all() is in shipyard order: the first of equals stays
				bestD = d;
				best = ring;
			}
		}
		return best;
	}

	/** The turret's main gun: its first trunnion (shipyard order) with a gun assembled and its entity loaded. Null: none. */
	@Nullable
	public static TurretTrunnionBlockEntity gun(@Nullable TurretRingBlockEntity ring) {
		if (ring == null) {
			return null;
		}
		List<TurretTrunnionBlockEntity> ts = new ArrayList<>(ring.trunnions());
		ts.sort((a, b) -> YARD_ORDER.compare(a.getBlockPos(), b.getBlockPos()));
		for (TurretTrunnionBlockEntity t : ts) {
			if (t.running() && t.gun() != null) {
				return t;
			}
		}
		return null;
	}

	/** The gun's pivot in the shipyard (where the turret carries it now); null: no gun entity. */
	@Nullable
	static Vec3 pivotYard(TurretTrunnionBlockEntity gun) {
		PitchOrientedContraptionEntity g = gun.gun();
		return g == null ? null : g.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 1.0F);
	}

	/**
	 * {yawDeg, pitchDeg} to point the gun at {@code worldPoint}: the ring's yaw (relative to the turret as built,
	 * clockwise from above - {@code ring.command}'s) and the geometric elevation above the deck plane, seen from the gun's
	 * pivot. The ship's attitude is in; ballistics are not. Null: no gun, or the point is the pivot.
	 */
	@Nullable
	public static double[] bearing(TurretRingBlockEntity ring, TurretTrunnionBlockEntity gun, Vec3 worldPoint) {
		if (!(ring.getLevel() instanceof ServerLevel level)) {
			return null;
		}
		Vec3 yard = pivotYard(gun);
		if (yard == null) {
			return null;
		}
		Object ship = VsPhysics.shipAt(level, ring.getBlockPos());
		Vec3 from = ship == null ? yard : VsPhysics.pointToWorld(ship, yard, false);
		if (from == null) {
			return null;
		}
		double[] q = {0.0, 0.0, 0.0, 1.0};
		if (ship != null) {
			org.joml.Quaterniond r = VsPhysics.rotation(ship);
			if (r == null) {
				return null;
			}
			q = new double[] {r.x, r.y, r.z, r.w};
		}
		Vec3 d = worldPoint.subtract(from);
		return TurretBearing.bearing(q, new double[] {d.x, d.y, d.z}, gun.facing().toYRot());
	}

	/** The sight: a little above the gun's pivot, in the ship's local (shipyard) coordinates, where the turret carries it now. */
	@Nullable
	public static Vec3 sightLocal(TurretRingBlockEntity ring, TurretTrunnionBlockEntity gun) {
		Vec3 yard = pivotYard(gun);
		return yard == null ? null : yard.add(0.0, SIGHT_UP, 0.0);
	}

	/**
	 * Card review H1: {@code who} keeps the turret's lease at {@code now} without ordering anything (a gunner on target
	 * sends no command for longer than the lease lasts). Nothing while the turret is off or stowing.
	 */
	public static void hold(TurretRingBlockEntity ring, int who, long now) {
		TurretLeaseRules.hold(ring.lease(), who, now, ring.active(), ring.stowing());
	}

	// ---- ammunition stowed in the turret (Create's mounted storage in the turning part) -----------------------------------

	/**
	 * The item stores of the turret's live blocks (user 11-18: our ammunition rack feeds the turret's guns): a live block
	 * stays a real block on the hull, so its own store is read where it is, through its item capability. One store per
	 * handler - the members of a multi-block rack all answer with their controller's.
	 */
	public static List<IItemHandler> liveStores(TurretRingBlockEntity ring) {
		java.util.Set<IItemHandler> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		List<IItemHandler> out = new ArrayList<>();
		net.minecraft.world.level.Level level = ring.getLevel();
		if (level == null) {
			return out;
		}
		for (BlockPos p : ring.liveCells()) {
			net.minecraft.world.level.block.entity.BlockEntity be = level.isLoaded(p) ? level.getBlockEntity(p) : null;
			IItemHandler h = be == null ? null : be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).orElse(null);
			if (h != null && seen.add(h)) {
				out.add(h);
			}
		}
		return out;
	}

	/**
	 * Every item store of the active turret (read / write, for whoever feeds its guns - the crew back end, an autoloader):
	 * Create's mounted storages in the turning part (chests, barrels, vaults glued into the turret) first, then the live
	 * blocks' own stores ({@link #liveStores}: the ammunition rack). The handlers are the live ones - what is taken is gone.
	 */
	public static List<IItemHandler> stores(TurretRingBlockEntity ring) {
		List<IItemHandler> out = new ArrayList<>();
		CranePartEntity p = ring.part();
		if (p != null) {
			out.addAll(TurretStorageDrops.storages(p).values());
		}
		out.addAll(liveStores(ring));
		return out;
	}

	/**
	 * Units of ammunition the turret's gunner can draw on: its storages in the turning part (the cook-off's count) and
	 * its live blocks' stores (the ammunition rack; that one cooks off by its own rules, not the turret's).
	 */
	public static double ammoUnits(TurretRingBlockEntity ring) {
		CranePartEntity p = ring.part();
		double sum = p == null ? 0.0 : TurretAmmo.units(p);
		for (IItemHandler h : liveStores(ring)) {
			sum += TurretAmmo.units(h);
		}
		return sum;
	}

	/** Copies of the ammunition stacks in the turret's storages (read only). */
	public static List<ItemStack> ammoStacks(TurretRingBlockEntity ring) {
		List<ItemStack> out = new ArrayList<>();
		CranePartEntity p = ring.part();
		if (p == null) {
			return out;
		}
		for (IItemHandlerModifiable h : TurretStorageDrops.storages(p).values()) {
			for (int i = 0; i < h.getSlots(); i++) {
				ItemStack s = h.getStackInSlot(i);
				if (TurretAmmo.units(s) > 0.0) {
					out.add(s.copy());
				}
			}
		}
		for (IItemHandler h : liveStores(ring)) {
			for (int i = 0; i < h.getSlots(); i++) {
				ItemStack s = h.getStackInSlot(i);
				if (TurretAmmo.units(s) > 0.0) {
					out.add(s.copy());
				}
			}
		}
		return out;
	}

	/**
	 * Takes up to {@code n} items of the first stack {@code want} accepts out of the turret's storages (more of the same
	 * item from further slots). Empty: nothing matched.
	 */
	public static ItemStack takeAmmo(TurretRingBlockEntity ring, Predicate<ItemStack> want, int n) {
		CranePartEntity p = ring.part();
		if (p == null || n <= 0) {
			return ItemStack.EMPTY;
		}
		ItemStack got = ItemStack.EMPTY;
		for (IItemHandlerModifiable h : TurretStorageDrops.storages(p).values()) {
			for (int i = 0; i < h.getSlots() && got.getCount() < n; i++) {
				ItemStack s = h.getStackInSlot(i);
				if (s.isEmpty() || !(got.isEmpty() ? want.test(s) : ItemStack.isSameItemSameTags(got, s))) {
					continue;
				}
				int take = Math.min(n - got.getCount(), s.getCount());
				ItemStack rest = s.copy();
				rest.shrink(take);
				h.setStackInSlot(i, rest.isEmpty() ? ItemStack.EMPTY : rest);
				if (got.isEmpty()) {
					got = s.copy();
					got.setCount(take);
				} else {
					got.grow(take);
				}
			}
		}
		// then the live blocks' stores (the ammunition rack), through their own extractItem (their own slot rules)
		for (IItemHandler h : liveStores(ring)) {
			for (int i = 0; i < h.getSlots() && got.getCount() < n; i++) {
				ItemStack s = h.getStackInSlot(i);
				if (s.isEmpty() || !(got.isEmpty() ? want.test(s) : ItemStack.isSameItemSameTags(got, s))) {
					continue;
				}
				ItemStack taken = h.extractItem(i, n - got.getCount(), false);
				if (taken.isEmpty()) {
					continue;
				}
				if (got.isEmpty()) {
					got = taken;
				} else {
					got.grow(taken.getCount());
				}
			}
		}
		return got;
	}

	/**
	 * Ring + gun as the ground gunnery's port, so {@code GroundGunnery} lays, loads and fires a trunnion gun as it does a
	 * mount. Only for a CBC big cannon on a ship; null otherwise (an autocannon is driven through the trunnion's own
	 * {@code fire(who) / ceaseFire(who) / shots()}).
	 */
	@Nullable
	public static GroundTurretPort groundPort(ServerLevel level, @Nullable Object ship, TurretRingBlockEntity ring, TurretTrunnionBlockEntity gun) {
		PitchOrientedContraptionEntity g = gun.gun();
		if (ship == null || g == null || !(g.getContraption() instanceof MountedBigCannonContraption)) {
			return null;
		}
		return new TurretGroundPort(level, ship, ring, gun);
	}
}
