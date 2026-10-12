package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 核弹/核巡航：区块未加载也继续飞并保证引爆（不依赖玩家是否在附近）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NukeDetonationGuard {

	private static final TicketType<ChunkPos> FLIGHT = TicketType.create(
			"radaraddon_nuke_fly",
			Comparator.comparingLong(ChunkPos::toLong),
			80
	);
	private static final TicketType<ChunkPos> BLAST = TicketType.create(
			"radaraddon_nuke_blast",
			Comparator.comparingLong(ChunkPos::toLong),
			200
	);
	private static final int FLY_RADIUS = 2;
	private static final int BLAST_RADIUS = 6;
	private static final int MAX_MISSING = 20 * 90;
	private static final double GRAVITY = 0.05;
	private static final double DRAG = 0.99;
	private static final double KILL_RADIUS = 100.0;

	private static final Map<UUID, NukeDetonationTrack> TRACKS = new ConcurrentHashMap<>();

	private NukeDetonationGuard() {}

	public static boolean isNukeWeapon(Entity e) {
		return TaovNukeStrike.isNuclearWarhead(e);
	}

	public static void watch(ServerLevel level, Entity entity) {
		if (level == null || entity == null || !isNukeWeapon(entity)) return;
		TRACKS.put(entity.getUUID(), new NukeDetonationTrack(level, entity));
		pulseFlight(level, entity.getUUID(), entity.position());
	}

	public static void release(UUID id) {
		if (id == null) return;
		NukeDetonationTrack tr = TRACKS.remove(id);
		if (tr != null && tr.ticket != null) {
			// ticket 绑定 level 已随 NukeDetonationTrack.dim；释放交给超时
			tr.ticket = null;
		}
	}

	public static void clearDimension(ResourceKey<Level> dim) {
		if (dim == null) return;
		TRACKS.entrySet().removeIf(e -> dim.equals(e.getValue().dim));
	}

	/** 引爆点周围临时加载，伤害/船缓存能扫到。 */
	public static void ensureBlastChunks(ServerLevel level, double x, double z) {
		if (level == null || !Double.isFinite(x) || !Double.isFinite(z)) return;
		if (FarCoordEntityGuard.isLethalWorldPos(x, 64.0, z) || VS2ShipOps.looksLikeShipyardCoord(new Vec3(x, 64.0, z))) {
			return;
		}
		int cx = Mth.floor(x) >> 4;
		int cz = Mth.floor(z) >> 4;
		ChunkPos center = new ChunkPos(cx, cz);
		level.getChunkSource().addRegionTicket(BLAST, center, BLAST_RADIUS, center, true);
		int r = BLAST_RADIUS;
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				if (level.getChunkSource().getChunkNow(cx + dx, cz + dz) != null) continue;
				level.getChunk(cx + dx, cz + dz);
			}
		}
	}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel sl)) return;
		Entity e = event.getEntity();
		if (isNukeWeapon(e)) watch(sl, e);
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl)) return;
		tickLevel(sl);
	}

	private static void tickLevel(ServerLevel level) {
		ResourceKey<Level> dim = level.dimension();
		Iterator<Map.Entry<UUID, NukeDetonationTrack>> it = TRACKS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, NukeDetonationTrack> en = it.next();
			NukeDetonationTrack tr = en.getValue();
			if (!dim.equals(tr.dim) || tr.detonated) {
				if (tr.detonated) it.remove();
				continue;
			}
			Entity e = level.getEntity(en.getKey());
			if (e != null && e.isAlive()) {
				tr.missingTicks = 0;
				tr.pos = e.position();
				tr.vel = e.getDeltaMovement();
				tr.refreshFuse(level, e);
				pulseFlight(level, en.getKey(), tr.pos);
				WeaponFlightChunkSupport.pulse(level, e);
				if (shouldDetonate(e, tr)) {
					detonate(level, tr, e);
					it.remove();
				}
				continue;
			}

			tr.missingTicks++;
			pulseFlight(level, en.getKey(), tr.pos);
			int missCx = Mth.floor(tr.pos.x) >> 4;
			int missCz = Mth.floor(tr.pos.z) >> 4;
			if (!VS2ReflectionHelper.chunkRegionTouchesAnyShip(level, missCx, missCz, 0)
					&& !FarCoordEntityGuard.isLethalWorldPos(tr.pos.x, tr.pos.y, tr.pos.z)
					&& !VS2ShipOps.looksLikeShipyardCoord(tr.pos)
					&& level.getChunkSource().getChunkNow(missCx, missCz) == null) {
				level.getChunk(missCx, missCz);
			}
			e = level.getEntity(en.getKey());
			if (e != null && e.isAlive()) {
				tr.missingTicks = 0;
				continue;
			}
			if (Nuke_dynamite_explodeProcedure.recentlyExploded(tr.pos.x, tr.pos.y, tr.pos.z, level.getGameTime())) {
				tr.detonated = true;
				if (tr.ticket != null) {
					dropFlightTicket(level, tr);
				}
				it.remove();
				continue;
			}

			if (tr.missingTicks < 3) continue;

			tr.pos = tr.pos.add(tr.vel);
			tr.vel = tr.vel.add(0.0, -GRAVITY, 0.0).scale(DRAG);
			pulseFlight(level, en.getKey(), tr.pos);

			if (hitTerrain(level, tr) || tr.pos.y < level.getMinBuildHeight() - 32.0) {
				if (tr.dropTagged && level.getGameTime() < tr.fuseUntil) {
					if (level.getChunkSource().getChunkNow(Mth.floor(tr.pos.x) >> 4, Mth.floor(tr.pos.z) >> 4) != null
							&& !VS2ShipOps.looksLikeShipyardCoord(tr.pos)) {
						int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING,
								Mth.floor(tr.pos.x), Mth.floor(tr.pos.z));
						tr.pos = new Vec3(tr.pos.x, gy + 1.0, tr.pos.z);
						tr.vel = Vec3.ZERO;
					}
					continue;
				}
				detonate(level, tr, null);
				it.remove();
			} else if (tr.missingTicks > MAX_MISSING) {
				detonate(level, tr, null);
				it.remove();
			}
		}
	}

	private static boolean shouldDetonate(Entity e, NukeDetonationTrack tr) {
		if (BombDropSafe.blockDetonation(e)) return false;
		if (e instanceof AbstractArrow arrow && BreadMissileVsSafety.isInGround(arrow)) {
			if (BreadMissileVsSafety.skipLaunchInGround(arrow)) return false;
			return true;
		}
		var nbt = e.getPersistentData();
		Vec3 target = null;
		if (nbt.contains("target_x") && nbt.contains("target_y") && nbt.contains("target_z")) {
			target = new Vec3(nbt.getDouble("target_x"), nbt.getDouble("target_y"), nbt.getDouble("target_z"));
		} else if (nbt.contains("x_target") && nbt.contains("y_target") && nbt.contains("z_target")) {
			target = new Vec3(nbt.getDouble("x_target"), nbt.getDouble("y_target"), nbt.getDouble("z_target"));
		}
		if (target != null && e.position().distanceTo(target) <= 2.0) return true;
		if (e.getDeltaMovement().y < -0.05) {
			if (FarCoordEntityGuard.isLethalWorldPos(e.getX(), e.getY(), e.getZ())
					|| VS2ShipOps.looksLikeShipyardCoord(e.position())) {
				return false;
			}
			int cx = Mth.floor(e.getX()) >> 4;
			int cz = Mth.floor(e.getZ()) >> 4;
			if (e.level().getChunkSource().getChunkNow(cx, cz) == null) return false;
			BlockPos below = BlockPos.containing(e.getX(), e.getY() - 0.4, e.getZ());
			if (!e.level().getBlockState(below).isAir()) return true;
		}
		return false;
	}

	private static boolean hitTerrain(ServerLevel level, NukeDetonationTrack tr) {
		if (!Double.isFinite(tr.pos.x) || !Double.isFinite(tr.pos.z)) return true;
		if (FarCoordEntityGuard.isLethalWorldPos(tr.pos.x, tr.pos.y, tr.pos.z)
				|| VS2ShipOps.looksLikeShipyardCoord(tr.pos)) {
			return false;
		}
		int gx = Mth.floor(tr.pos.x);
		int gyb = Mth.floor(tr.pos.y);
		int gz = Mth.floor(tr.pos.z);
		if (level.getChunkSource().getChunkNow(gx >> 4, gz >> 4) == null) return false;
		BlockPos at = new BlockPos(gx, gyb, gz);
		var state = level.getBlockState(at);
		if (!state.isAir() && !state.getCollisionShape(level, at).isEmpty()) return true;
		if (tr.vel.y < -0.12) {
			int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
			if (tr.pos.y <= gy + 1.25) return true;
		}
		return false;
	}

	private static void detonate(ServerLevel level, NukeDetonationTrack tr, Entity entity) {
		tr.detonated = true;
		Vec3 p = entity != null && entity.isAlive() ? entity.position() : tr.pos;
		ensureBlastChunks(level, p.x, p.z);
		AABB killBox = new AABB(p.x - KILL_RADIUS, p.y - KILL_RADIUS, p.z - KILL_RADIUS,
				p.x + KILL_RADIUS, p.y + KILL_RADIUS, p.z + KILL_RADIUS);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, killBox)) {
			victim.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
		}
		if (tr.airbomb) {
			Nuke_dynamite_explodeProcedure.executeAirbomb(level, p.x, p.y, p.z);
		} else {
			Nuke_dynamite_explodeProcedure.execute(level, p.x, p.y, p.z);
		}
		TaovNukeStrike.onNuclearBomb(level, p.x, p.y, p.z, entity);
		if (entity != null && entity.isAlive()) {
			entity.discard();
		}
		if (tr.ticket != null) {
			dropFlightTicket(level, tr);
		}
	}

	private static void pulseFlight(ServerLevel level, UUID id, Vec3 pos) {
		if (pos == null || !Double.isFinite(pos.x) || !Double.isFinite(pos.z)) return;
		Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(level, pos.x, pos.y, pos.z);
		if (world == null) return;
		ChunkPos center = new ChunkPos(Mth.floor(world.x) >> 4, Mth.floor(world.z) >> 4);
		if (VS2ReflectionHelper.chunkRegionTouchesAnyShip(level, center.x, center.z, FLY_RADIUS)) return;
		NukeDetonationTrack tr = TRACKS.get(id);
		var src = level.getChunkSource();
		if (tr != null && tr.ticket != null && (tr.ticket.x != center.x || tr.ticket.z != center.z)) {
			if (!VS2ReflectionHelper.chunkRegionTouchesAnyShip(level, tr.ticket.x, tr.ticket.z, FLY_RADIUS)) {
				src.removeRegionTicket(FLIGHT, tr.ticket, FLY_RADIUS, tr.ticket, true);
			}
		}
		src.addRegionTicket(FLIGHT, center, FLY_RADIUS, center, true);
		if (tr != null) tr.ticket = center;
	}

	private static void dropFlightTicket(ServerLevel level, NukeDetonationTrack tr) {
		if (level == null || tr == null || tr.ticket == null) return;
		if (!VS2ReflectionHelper.chunkRegionTouchesAnyShip(level, tr.ticket.x, tr.ticket.z, FLY_RADIUS)) {
			level.getChunkSource().removeRegionTicket(FLIGHT, tr.ticket, FLY_RADIUS, tr.ticket, true);
		}
		tr.ticket = null;
	}
}
