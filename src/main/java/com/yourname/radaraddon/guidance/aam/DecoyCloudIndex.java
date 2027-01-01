package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 干扰弹后台索引：无实体、每 tick 积分、粒子给附近玩家。
 * 物理对齐原 {@code CountermeasureEntity}：箭阻 0.99 + 每 tick vy-=0.02，寿命 200。
 */
public final class DecoyCloudIndex {

	public static final int LIFE_TICKS = 200;
	public static final int MAX_PER_DIM = 256;
	private static final double VIEW_M = 384.0;

	private static final Map<ResourceKey<Level>, ConcurrentHashMap<UUID, DecoySim>> BY_DIM =
			new ConcurrentHashMap<>();

	private DecoyCloudIndex() {}

	public static DecoySim spawn(ServerLevel sl, Vec3 pos, Vec3 vel, String type, long launchShip) {
		if (sl == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return null;
		}
		ConcurrentHashMap<UUID, DecoySim> map = BY_DIM.computeIfAbsent(sl.dimension(),
				k -> new ConcurrentHashMap<>());
		if (map.size() >= MAX_PER_DIM) {
			UUID oldest = null;
			int best = -1;
			for (DecoySim s : map.values()) {
				if (s != null && s.age > best) {
					best = s.age;
					oldest = s.id;
				}
			}
			if (oldest != null) {
				map.remove(oldest);
			}
		}
		DecoySim sim = new DecoySim(UUID.randomUUID(), pos, vel == null ? Vec3.ZERO : vel, type, launchShip);
		map.put(sim.id, sim);
		return sim;
	}

	/** 对齐 AbstractArrow.shoot 的三角散布。 */
	public static Vec3 shootVel(ServerLevel sl, Vec3 dir, float speed, float inaccuracy) {
		Vec3 n = dir == null || dir.lengthSqr() < 1.0e-12 ? new Vec3(0.0, 1.0, 0.0) : dir.normalize();
		if (sl != null && inaccuracy > 0.0f) {
			double s = 0.0172275 * inaccuracy;
			n = n.add(sl.random.triangle(0.0, s), sl.random.triangle(0.0, s), sl.random.triangle(0.0, s));
		}
		if (n.lengthSqr() < 1.0e-12) {
			n = new Vec3(0.0, 1.0, 0.0);
		}
		return n.normalize().scale(speed);
	}

	public static void tick(ServerLevel sl) {
		if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		ConcurrentHashMap<UUID, DecoySim> map = BY_DIM.get(sl.dimension());
		if (map == null || map.isEmpty()) {
			return;
		}
		List<UUID> dead = new ArrayList<>();
		for (DecoySim sim : map.values()) {
			if (sim == null || !sim.alive) {
				if (sim != null) {
					dead.add(sim.id);
				}
				continue;
			}
			step(sl, sim);
			if (!sim.alive) {
				dead.add(sim.id);
			}
		}
		for (UUID id : dead) {
			map.remove(id);
		}
	}

	private static void step(ServerLevel sl, DecoySim sim) {
		sim.age++;
		if (sim.age >= LIFE_TICKS) {
			sim.alive = false;
			return;
		}
		Vec3 vel = sim.vel.scale(0.99);
		vel = new Vec3(vel.x, vel.y - 0.02, vel.z);
		Vec3 pos = sim.pos.add(vel);
		BlockPos bp = BlockPos.containing(pos);
		// isLoaded can still lead to a blocking FULL chunk lookup during ticket transitions.
		var chunk=sl.getChunkSource().getChunkNow(bp.getX()>>4,bp.getZ()>>4);
		if (chunk!=null&&!sl.isOutsideBuildHeight(bp)) {
			var st = chunk.getBlockState(bp);
			if (!st.getCollisionShape(sl, bp).isEmpty()) {
				vel = vel.scale(0.15);
				pos = new Vec3(pos.x, bp.getY() + 1.01, pos.z);
				if (vel.y < 0.0) {
					vel = new Vec3(vel.x, 0.0, vel.z);
				}
			}
		}
		sim.vel = vel;
		sim.pos = pos;
		emitFx(sl, sim);
	}

	private static void emitFx(ServerLevel sl, DecoySim sim) {
		if ((sim.age & 1) != 0) {
			return;
		}
		double x = sim.pos.x;
		double y = sim.pos.y;
		double z = sim.pos.z;
		SimpleParticleType trail = MianbaosModernwarfareModParticleTypes.COUNTERMEASURE_TRAIL.get();
		SimpleParticleType trail1 = MianbaosModernwarfareModParticleTypes.COUNTERMEASURETRAIL_1.get();
		SimpleParticleType smoke = MianbaosModernwarfareModParticleTypes.NEWSMOKE_5.get();
		double view2 = VIEW_M * VIEW_M;
		for (var player : sl.players()) {
			if (player.distanceToSqr(x, y, z) > view2) {
				continue;
			}
			sl.sendParticles(player, trail, true, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
			sl.sendParticles(player, trail1, true, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
			sl.sendParticles(player, ParticleTypes.FLAME, true, x, y, z, 1,
					sl.random.nextGaussian() * 0.18, sl.random.nextGaussian() * 0.18, sl.random.nextGaussian() * 0.18, 0.02);
			sl.sendParticles(player, smoke, true, x, y, z, 1,
					sl.random.nextGaussian() * 0.18, sl.random.nextGaussian() * 0.18, sl.random.nextGaussian() * 0.18, 0.02);
		}
	}

	@Nullable
	public static DecoySim get(ServerLevel sl, UUID id) {
		if (sl == null || id == null) {
			return null;
		}
		ConcurrentHashMap<UUID, DecoySim> map = BY_DIM.get(sl.dimension());
		if (map == null) {
			return null;
		}
		DecoySim s = map.get(id);
		return s != null && s.alive ? s : null;
	}

	public static void kill(ServerLevel sl, UUID id) {
		DecoySim s = get(sl, id);
		if (s != null) {
			s.kill();
		}
	}

	public static List<DecoySim> query(ServerLevel sl, Vec3 center, double radius, @Nullable String onlyType) {
		List<DecoySim> out = new ArrayList<>();
		if (sl == null || center == null) {
			return out;
		}
		ConcurrentHashMap<UUID, DecoySim> map = BY_DIM.get(sl.dimension());
		if (map == null || map.isEmpty()) {
			return out;
		}
		double r2 = radius * radius;
		for (DecoySim s : map.values()) {
			if (matches(s, center, null, r2, onlyType)) out.add(s);
		}
		return out;
	}

	/** Count each active decoy once, even if the two query spheres overlap. */
	static int countNearEither(ServerLevel sl, Vec3 center, @Nullable Vec3 other, double radius, String type) {
		var map = BY_DIM.get(sl.dimension());
		return map == null || map.isEmpty() ? 0 : countNearEither(map.values(), center, other, radius, type);
	}

	static int countNearEither(Iterable<DecoySim> decoys, Vec3 center, @Nullable Vec3 other, double radius, String type) {
		double r2 = radius * radius;
		int count = 0;
		for (DecoySim s : decoys) {
			if (matches(s, center, other, r2, type)) count++;
		}
		return count;
	}

	private static boolean matches(DecoySim s, Vec3 center, @Nullable Vec3 other, double r2, @Nullable String type) {
		return s != null && s.alive && s.pos != null && CountermeasureCloud.matchesType(s.type, type)
				&& (center.distanceToSqr(s.pos) <= r2 || (other != null && other.distanceToSqr(s.pos) <= r2));
	}

	public static void clearDimension(ResourceKey<Level> dim) {
		if (dim != null) {
			BY_DIM.remove(dim);
		}
	}
}
