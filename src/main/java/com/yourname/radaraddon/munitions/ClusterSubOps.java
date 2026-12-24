package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import net.minecraft.world.level.ChunkPos;
import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 集束开罐 + 服务端逻辑子弹下落，不刷 AbstractArrow。
 * World-space children sweep each game tick and explode only on contact.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClusterSubOps {

	/**
	 * Bomblets by canister weight (user 11-04: "按当量给子弹数量", the bread 500 kg cluster bomb 6 -> 16): linear in kg,
	 * 16 per 500 kg, at least the old 6, at most {@link #MAX_COUNT}. KG cluster marks use {@link #countForKg} too.
	 */
	public static final int REFERENCE_KG = 500;
	public static final int REFERENCE_COUNT = 16;
	public static final int MIN_COUNT = 6;
	public static final int MAX_COUNT = 40;
	/** Square side of the bomblet pattern for the old 6-bomblet canister; explicit-count callers (ordinance) keep it. */
	public static final double BASE_SPREAD = 12.0;
	/** Bread cluster bomb (rack canister, cluster block): 16 bomblets. */
	private static final int COUNT = countForKg(REFERENCE_KG);
	/** Half side of the bread cluster bomb's pattern (CCIP ring). */
	public static final double DEFAULT_HALF_SPREAD = spreadFor(COUNT) / 2;

	public static int countForKg(int kg) {
		return Mth.clamp(Math.round(REFERENCE_COUNT * kg / (float) REFERENCE_KG), MIN_COUNT, MAX_COUNT);
	}

    /** Read the already-synced rack state for the CCIP ring, without loading a chunk or changing the protocol. */
    public static double halfSpreadForRack(Level level, BlockPos pos) {
        if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.hasChunkAt(pos)) return DEFAULT_HALF_SPREAD;
        var state = level.getBlockState(pos);
        com.yourname.radaraddon.munitions.kg.KgBombType type = null;
        if (state.getBlock() instanceof com.yourname.radaraddon.munitions.kg.KgLoadedRackBlock rack) type = rack.type;
        else if (state.getBlock() instanceof com.yourname.radaraddon.munitions.kg.KgBayBlock)
            type = state.getValue(com.yourname.radaraddon.munitions.kg.KgBayBlock.BOMB_TYPE);
        return type != null && type.cluster() ? spreadFor(countForKg(type.massClassKg)) / 2 : DEFAULT_HALF_SPREAD;
    }

	public static int countFor(Entity src) {
        return src instanceof com.yourname.radaraddon.munitions.kg.KgClusterBombtansheEntity kg ? countForKg(kg.kind().massClassKg) : COUNT;
    }

	/** User 11-04 "随数量放大": side grows with sqrt(count / 6), so bomblet density stays that of the old canister. */
	public static double spreadFor(int count) {
		return BASE_SPREAD * Math.sqrt(Math.max(count, MIN_COUNT) / (double) MIN_COUNT);
	}
	/** Entity ticks before a rack canister opens in the air (CCIP-1 reads it for the burst point). */
	public static final int AIRBURST_TICKS = com.yourname.radaraddon.munition.ClusterHobFuze.TIMER_TICKS;
	/**
	 * CLU-1: canister persistent-data key, height of burst in blocks above ground (ClusterHobFuze). Written only by a bombsight
	 * set to a height (NordenHobStamp); absent / 0 = the timer, so old saves and every other drop path are unchanged.
	 */
	public static final String NBT_HOB = "cl_hob";
	private static final Map<ServerLevel, PriorityQueue<ClusterSubDetonation>> PENDING = new IdentityHashMap<>();

	private ClusterSubOps() {}

	public static void scatter(LevelAccessor world, double x, double y, double z) {
		scatter(world, x, y, z, COUNT, true, spreadFor(COUNT));
	}

	public static void scatter(LevelAccessor world, double x, double y, double z, int count) {
		scatter(world, x, y, z, count, true, BASE_SPREAD);
	}

	private static void scatter(LevelAccessor world, double x, double y, double z, int count, boolean blocksAllowed, double spread) {
        scatter(world, x, y, z, count, blocksAllowed, spread, Vec3.ZERO, -1);
    }

    private static void scatter(LevelAccessor world, double x, double y, double z, int count,
                                boolean blocksAllowed, double spread, Vec3 inherited, long launchShip) {
        scatter(world, x, y, z, count, blocksAllowed, spread, inherited, launchShip, 0);
    }

    /** eject > 0 (CLU-1, opened by the HOB fuze): each bomblet also moves outward at up to eject blocks/tick along its offset. */
    private static void scatter(LevelAccessor world, double x, double y, double z, int count,
                                boolean blocksAllowed, double spread, Vec3 inherited, long launchShip, double eject) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		MinecraftServer server = sl.getServer();
		if (server == null) {
			return;
		}
		if (!server.isSameThread()) throw new IllegalStateException("Cluster scatter requires server thread");
		// Block-hit callers pass shipyard cells. Convert BEFORE offsets: crossing a claim edge
		// must not turn a child into a world-space burst 28 million blocks away.
		Vec3 center = BlastWorldPoint.worldOrNull(sl, new Vec3(x, y, z));
		if (center == null) return;
		PriorityQueue<ClusterSubDetonation> queue = PENDING.get(sl);
		if (queue == null) {
			queue = new PriorityQueue<>();
			PENDING.put(sl, queue);
		}
		int n = Mth.clamp(count, 1, MAX_COUNT);
		RandomSource rng = sl.getRandom();
		long now = sl.getGameTime();
		for (int i = 0; i < n; i++) {
			double rx = rng.nextDouble() - 0.5;
			double ox = center.x + rx * spread;
			double oy = center.y + rng.nextDouble() * com.yourname.radaraddon.munition.ClusterBombletKinematics.BURST_DY;
			double rz = rng.nextDouble() - 0.5;
			double oz = center.z + rz * spread;
            if (queue.size() >= 8192) break;
            // CLU-1: outward along the offset, at most eject (the square's corners are not faster than its edges)
            double ex = rx * 2 * eject, ez = rz * 2 * eject, el = Math.hypot(ex, ez);
            if (el > eject && el > 0) { ex *= eject / el; ez *= eject / el; }
            queue.add(new ClusterSubDetonation(now + 1, ox, oy, oz, blocksAllowed,
                    inherited.x + ex, Math.min(com.yourname.radaraddon.munition.ClusterBombletKinematics.VY_START, inherited.y), inherited.z + ez, launchShip));
		}
	}

	@SubscribeEvent
	public static void tick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
		for (ServerLevel level : new ArrayList<>(PENDING.keySet())) {
			if (event.getServer().getLevel(level.dimension()) != level) {
				PENDING.remove(level);
				continue;
			}
			PriorityQueue<ClusterSubDetonation> queue = PENDING.get(level);
			long now = level.getGameTime();
            // A cold salvo cannot submit an unbounded number of terrain probes per server tick.
            int steps = 512;
            while (steps-- > 0 && queue != null && PENDING.get(level) == queue
					&& event.getServer().getLevel(level.dimension()) == level
					&& !queue.isEmpty() && queue.peek().tick <= now) {
				// Remove before submitting, so event callbacks cannot execute the same child twice.
				ClusterSubDetonation child = queue.poll();
                if (advance(level, child)) {
                    child.tick = now + (child.waiting > 0 ? 3 : 1);
                    queue.add(child);
                } else if (child.lease != null) {
                    AmmoChunkLeases.release(level, child.lease);
                }
			}
			if (queue != null && queue.isEmpty()) PENDING.remove(level);
		}
	}

    /** Probe every chunk in the short bounded segment, including both sides of a diagonal crossing.
     * Missing terrain pauses the trajectory. The shared lease queue adds tickets asynchronously under
     * its global budget. Co-located children share the physical lease but release their own claim. */
    private static boolean ready(ServerLevel level, ClusterSubDetonation child, Vec3 from, Vec3 to) {
        int x0 = (int)Math.floor(Math.min(from.x,to.x)) >> 4, x1 = (int)Math.floor(Math.max(from.x,to.x)) >> 4;
        int z0 = (int)Math.floor(Math.min(from.z,to.z)) >> 4, z1 = (int)Math.floor(Math.max(from.z,to.z)) >> 4;
        if (x1-x0 > 2 || z1-z0 > 2) return false;
        boolean all = true;
        long now = level.getGameTime();
        for (int x=x0; x<=x1; x++) for (int z=z0; z<=z1; z++) {
            if (level.hasChunkAt(BlockPos.containing(x*16.0,0,z*16.0))) continue;
            all = false;
            if (now < child.nextLease) continue;
            if (child.lease == null) child.lease = java.util.UUID.randomUUID();
            AmmoChunkLeases.request(level,child.lease,new ChunkPos(x,z),LeasePurpose.COLLISION);
        }
        if (!all && now >= child.nextLease) child.nextLease = now+12;
        return all;
    }

    /** Waiting never consumes flight time. Abort corrupt or permanently unavailable geometry after
     * three minutes of consecutive retries, without an approximate explosion or synchronous read. */
    private static boolean advance(ServerLevel level, ClusterSubDetonation child) {
        if (child.age >= com.yourname.radaraddon.munition.ClusterBombletKinematics.MAX_AGE
                || child.y < level.getMinBuildHeight() - 64 || ++child.waiting > 1200) return false;
        if (child.contact != null) {
            Vec3 at = child.contact;
            if (!ready(level,child,at,at) || !level.isLoaded(BlockPos.containing(at))) return true;
            detonate(level,at.x,at.y,at.z,child.blocksAllowed);
            return false;
        }
        Vec3 from = new Vec3(child.x, child.y, child.z);
        // values shared with the bombsight / CCIP pattern-centre solve (NordenCcip.bombletCentre)
        double vy = Math.max(com.yourname.radaraddon.munition.ClusterBombletKinematics.VY_MIN, child.vy - com.yourname.radaraddon.munition.ClusterBombletKinematics.GRAVITY);
        Vec3 to = new Vec3(child.x + child.vx, child.y + vy, child.z + child.vz);
        if (!ready(level,child,from,to)) return true;
        // Same loaded-world/real ship-voxel contract as PBK, not a ship AABB hit.
        var trace = com.yourname.radaraddon.pbk.PbkTrace.contact(level, from, to, child.age < 2 ? child.launchShip : -1);
        if (trace == null || !trace.complete()) return true;
        var hit = trace.hit();
        var water = com.yourname.radaraddon.vs2.WorldShipRayClip.clipFluid(level, from, to);
        Vec3 contact = hit != null && !hit.miss() ? hit.location() : null;
        if (water != null && water.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                && (contact == null || from.distanceToSqr(water.getLocation()) < from.distanceToSqr(contact)))
            contact = water.getLocation();
        child.age++;
        child.waiting = 0;
        if (contact != null) {
            if (!level.isLoaded(BlockPos.containing(contact))) {
                child.contact = contact;
                return true;
            }
            detonate(level, contact.x, contact.y, contact.z, child.blocksAllowed);
            return false;
        }
        child.x = to.x; child.y = to.y; child.z = to.z;
        child.vx *= com.yourname.radaraddon.munition.ClusterBombletKinematics.DAMP; child.vy = vy; child.vz *= com.yourname.radaraddon.munition.ClusterBombletKinematics.DAMP;
        if (child.age % 4 == 0) level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                to.x, to.y, to.z, 1, 0, 0, 0, 0);
        return true;
    }

	@SubscribeEvent public static void unload(LevelEvent.Unload event) { PENDING.remove(event.getLevel()); }
	@SubscribeEvent public static void stop(ServerStoppedEvent event) { PENDING.clear(); }

	/** 挂架集束罐：飞 1.5s 再开。 */
	public static void tickAirburst(LevelAccessor world, double x, double y, double z, Entity src) {
		if (src == null || world == null || world.isClientSide()) {
			return;
		}
		if (BombDropSafe.blockDetonation(src)) {
			return;
		}
		CompoundTag nbt = src.getPersistentData();
		if (nbt.getBoolean("cluster_done")) {
			return;
		}
		nbt.putInt("cl_t", nbt.getInt("cl_t") + 1);
		// CLU-1: a bombsight-set height of burst (NBT_HOB) opens by the ground under the canister; without one, the 30-tick timer
		int hob = nbt.getInt(NBT_HOB);
		double groundY = hob > 0 && world instanceof ServerLevel hs ? ClusterHobGround.groundY(hs, x, z) : Double.NaN;
		if (!com.yourname.radaraddon.munition.ClusterHobFuze.opens(nbt.getInt("cl_t"), y, groundY, hob)) {
			return;
		}
		openCanister(world, x, y, z, src, TaovHeBlast.bombHe(src), countFor(src), spreadFor(countFor(src)), true);
	}

	public static void openCanister(LevelAccessor world, double x, double y, double z, Entity src) {
		float he = src != null ? TaovHeBlast.bombHe(src) : TaovHeBlast.CLUSTER_POWER;
		openCanister(world, x, y, z, src, he, countFor(src), spreadFor(countFor(src)));
	}

	/** Explicit bomblet count (ordinance warhead): the old 12-block pattern. */
	public static void openCanister(LevelAccessor world, double x, double y, double z, Entity src,
			float he, int bombs) {
		openCanister(world, x, y, z, src, he, bombs, BASE_SPREAD);
	}

	public static void openCanister(LevelAccessor world, double x, double y, double z, Entity src,
			float he, int bombs, double spread) {
		openCanister(world, x, y, z, src, he, bombs, spread, false);
	}

	/**
	 * {@code airburst}: opened in flight by its timer / height fuze ({@link #tickAirburst}); only then does CL-OWN apply. A canister that
	 * touched something (its own hull included) keeps the old path: the own-ship guards decline that blast and nothing is scattered.
	 */
	private static void openCanister(LevelAccessor world, double x, double y, double z, Entity src,
			float he, int bombs, double spread, boolean airburst) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(src)) {
			return;
		}
		Vec3 center = BlastWorldPoint.worldOrNull(sl, new Vec3(x, y, z));
		if (center == null) return;
		if (src != null) {
			if (BombDropSafe.blockDetonation(src)) {
				return;
			}
			if (src.getPersistentData().getBoolean("cluster_done")) {
				return;
			}
			src.getPersistentData().putBoolean("cluster_done", true);
		}
		float power = Mth.clamp(he, TaovHeBlast.LITTLE_BOMB_POWER, TaovHeBlast.MAX_SHELL_POWER);
		// Capture before the parent is discarded: null-source children keep their own IDs,
		// while a parent's explicit no-grief flag can never become permission to break blocks.
		boolean blocksAllowed = com.yourname.radaraddon.radionet.MiluStrikeOps.mayBreak(src);
		// CL-OWN (user 11-06 "集束炸弹全炸自己身上了"): opened next to the ship that dropped it, the canister only dispenses (bomblets,
		// flash, sound); its HE opening blast, TAOV bar debit, ship splash and crater would land on its own carrier
		boolean carrier = airburst && ClusterCarrier.near(sl, src, center, power);
		if (carrier) com.yourname.radaraddon.destruction.TerminalDiag.note("cluster_open_carrier", String.format(java.util.Locale.ROOT,
				"cluster canister opened next to its carrier ship=%d at=%.1f,%.1f,%.1f: dispenser only", com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(src),
				center.x, center.y, center.z));
		else if (!com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(sl, src, center.x, center.y, center.z, power, blocksAllowed)) return;
		WeaponSpectacle.from(world, center.x, center.y, center.z, src);
		com.yourname.radaraddon.bread.procedures.BreadBoomSounds.heavyBomb(world, center.x, center.y, center.z);
		if (!carrier) {
			AiCombatMass.onBurst(world, center.x, center.y, center.z, power, src);
			TaovHeBlast.splashNearbyShips(sl, src, center, power, null);
			TaovHeBlast.craterForHe(sl, center.x, center.y, center.z, power);
		}
		Vec3 velocity = src == null ? Vec3.ZERO : src.getDeltaMovement();
        if (!Double.isFinite(velocity.x) || !Double.isFinite(velocity.y) || !Double.isFinite(velocity.z)) velocity = Vec3.ZERO;
        // Bound a malformed entity velocity; normal parent motion is inherited in world coordinates.
        if (velocity.lengthSqr() > com.yourname.radaraddon.munition.ClusterBombletKinematics.SPEED_CAP * com.yourname.radaraddon.munition.ClusterBombletKinematics.SPEED_CAP) velocity = velocity.normalize().scale(com.yourname.radaraddon.munition.ClusterBombletKinematics.SPEED_CAP);
        scatter(sl, center.x, center.y, center.z, bombs, blocksAllowed, spread, velocity,
                src == null ? -1 : com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(src),
                src == null ? 0 : com.yourname.radaraddon.munition.ClusterHobFuze.eject(src.getPersistentData().getInt(NBT_HOB)));
		if (src != null && !src.level().isClientSide() && src.isAlive()) {
			src.discard();
		}
	}

	static void detonate(ServerLevel sl, double x, double y, double z) {
		detonate(sl, x, y, z, true);
	}

	private static void detonate(ServerLevel sl, double x, double y, double z, boolean blocksAllowed) {
		if (sl == null || sl.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			return;
		}
		if (!sl.isLoaded(BlockPos.containing(x, y, z))) {
			return;
		}
		float he = TaovHeBlast.LITTLE_BOMB_POWER;
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.withEntityDamage(sl, null, x, y, z, he, blocksAllowed)) return;
		WeaponSpectacle.broadcast(sl, x, y, z, WeaponSpectacle.SMALL, he);
		AiCombatMass.onBomblet(sl, x, y, z, he); // CBU-AT: a bomblet on / by a ground AI vehicle is a penetrating hit
		TaovHeBlast.craterForHe(sl, x, y, z, he);
	}

}
