package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CraneRigMath;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * PL-023 P1b (user 11-18: "玩家想在这个结构上放置重机枪，这个重机枪或者我们 mod 的武器站要能被正常使用，或者远程进入操作使用").
 * A functional block of ours on a turret (block tag {@code radaraddon:turret_live}) is not moved into the turning part:
 * it stays a real block where it was built, so its block entity, screens, remote operation, AI use, packets and saving
 * work unchanged. What changes is where it <em>is</em> for the eye and the gun: this class answers, for a block position,
 * "is this a live block of an active turret, and how far has that turret turned", and maps points and directions from the
 * built frame (the block's own coordinates: world, or its ship's shipyard) to where the turret carries them now.
 * <p>
 * A live block's code maps through here before it goes to the world (muzzle, sight, look direction, model), and reports
 * no collision / outline at its built cell while live ({@link #live}); the turret part holds a stand-in at the turning
 * position for collision, clicks and CBC hits ({@link TurretContraption#addStandIn}).
 * <p>
 * Both sides: every ring with live blocks lists them here from its tick (weak; one table per side). Lookups are a hash
 * probe; a position that is no live block costs one failed probe. Top-level class.
 */
public final class TurretFrames {
	private static final Map<Long, WeakReference<TurretRingBlockEntity>> SERVER = new ConcurrentHashMap<>(), CLIENT = new ConcurrentHashMap<>();

	private TurretFrames() {}

	private static Map<Long, WeakReference<TurretRingBlockEntity>> table(Level level) {
		return level.isClientSide() ? CLIENT : SERVER;
	}

	/** A ring (active, with live blocks) lists its live cells; called from its tick on both sides. */
	static void track(TurretRingBlockEntity ring) {
		Level level = ring.getLevel();
		if (level == null) {
			return;
		}
		Map<Long, WeakReference<TurretRingBlockEntity>> t = table(level);
		for (BlockPos p : ring.liveCells()) {
			long key = p.asLong();
			WeakReference<TurretRingBlockEntity> have = t.get(key);
			if (have == null || have.get() != ring) {
				t.put(key, new WeakReference<>(ring));
			}
		}
	}

	static void forget(TurretRingBlockEntity ring) {
		SERVER.values().removeIf(r -> r.get() == null || r.get() == ring);
		CLIENT.values().removeIf(r -> r.get() == null || r.get() == ring);
	}

	static void clearServer() {
		SERVER.clear();
	}

	/** The active turret ring that carries the block at {@code pos} as a live block; null for any other position. */
	@Nullable
	public static TurretRingBlockEntity ringAt(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		Map<Long, WeakReference<TurretRingBlockEntity>> t = table(level);
		if (t.isEmpty()) {
			return null;
		}
		long key = pos.asLong();
		WeakReference<TurretRingBlockEntity> ref = t.get(key);
		if (ref == null) {
			return null;
		}
		TurretRingBlockEntity ring = ref.get();
		if (ring == null || ring.isRemoved() || ring.getLevel() != level || !ring.active() || !ring.isLive(pos)) {
			t.remove(key, ref);
			return null;
		}
		return ring;
	}

	/** For a block's shape methods: true when {@code getter} is a real level and {@code pos} is a live block there. */
	public static boolean live(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
		return getter instanceof Level level && ringAt(level, pos) != null;
	}

	/**
	 * Where the turret carries {@code built} now: a point in the live block's own coordinates (world or shipyard) as built
	 * → the same coordinates, turned about the turret's pivot. Unchanged when {@code pos} is no live block.
	 */
	public static Vec3 point(@Nullable Level level, @Nullable BlockPos pos, Vec3 built, float partialTicks) {
		TurretRingBlockEntity ring = built == null ? null : ringAt(level, pos);
		if (ring == null) {
			return built;
		}
		Vec3 c = ring.pivotCentre();
        PitchGroup group = ring.groupAt(pos);
        if (group != null) {
            Vec3 origin = Vec3.atCenterOf(ring.getBlockPos().above());
            built = origin.add(group.turn(built.subtract(origin),partialTicks));
        }
		double dy = ring.dockVerticalOffset();
		double[] v = CraneRigMath.rotate(TurretRingBlockEntity.rotation(ring.yaw(partialTicks)), built.x - c.x, built.y - c.y, built.z - c.z);
		return new Vec3(c.x + v[0], c.y + v[1] + dy, c.z + v[2]);
	}

    private static double[] orientation(TurretRingBlockEntity ring, BlockPos pos, float partial) {
        var group = ring.groupAt(pos);
        double[] parent = TurretRingBlockEntity.rotation(ring.yaw(partial));
        return group == null ? parent : CraneRigMath.mul(parent, group.rotation(partial));
    }

	/** A direction as built → as the turret carries it now (same coordinates). Unchanged when not live. */
	public static Vec3 direction(@Nullable Level level, @Nullable BlockPos pos, Vec3 built, float partialTicks) {
		TurretRingBlockEntity ring = built == null ? null : ringAt(level, pos);
		if (ring == null) {
			return built;
		}
		double[] v = CraneRigMath.rotate(orientation(ring,pos,partialTicks), built.x, built.y, built.z);
		return new Vec3(v[0], v[1], v[2]);
	}

	/** The inverse of {@link #direction}: a direction in the block's coordinates now → as the block was built. */
	public static Vec3 directionToBuilt(@Nullable Level level, @Nullable BlockPos pos, Vec3 now, float partialTicks) {
		TurretRingBlockEntity ring = now == null ? null : ringAt(level, pos);
		if (ring == null) {
			return now;
		}
		double[] v = CraneRigMath.unrotate(orientation(ring,pos,partialTicks), now.x, now.y, now.z);
		return new Vec3(v[0], v[1], v[2]);
	}

	/**
	 * For a block entity renderer (its pose stack is at the block's corner): the turret's yaw (deg, Minecraft's
	 * convention) and the pivot centre relative to the block's corner - {x, y, z, yaw, drop}; null when not live. Draw with
	 * translate(x, y, z), rotate about +Y by −yaw, translate(−x, −y, −z).
	 */
	@Nullable
	public static double[] renderTurn(@Nullable Level level, @Nullable BlockPos pos, float partialTicks) {
		TurretRingBlockEntity ring = ringAt(level, pos);
		if (ring == null) {
			return null;
		}
		Vec3 c = ring.pivotCentre();
		PitchGroup group = ring.groupAt(pos);
		double[] turn = {c.x - pos.getX(), c.y - pos.getY(), c.z - pos.getZ(), ring.yaw(partialTicks), ring.dockVerticalOffset(), 0, 0, 0, 0, 0, 0};
		if (group != null) {
			Vec3 pivot = Vec3.atCenterOf(ring.getBlockPos().above().subtract(pos)).add(group.pivot);
			turn[5] = pivot.x;
			turn[6] = pivot.y;
			turn[7] = pivot.z;
			turn[8] = group.angle(partialTicks);
			turn[9] = -group.facing.getStepZ();
			turn[10] = group.facing.getStepX();
		}
		return turn;
	}
}
