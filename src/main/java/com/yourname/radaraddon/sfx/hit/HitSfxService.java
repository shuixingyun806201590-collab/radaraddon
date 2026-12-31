package com.yourname.radaraddon.sfx.hit;

import com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.server.ShipLodOccupancyServer;
import com.yourname.radaraddon.testflight.craft.CraftEvents;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * SFX-HIT-1 server side: collects impact / pass events per level, merges them per tick ({@link HitSfxThrottle}),
 * gates each round ({@link HitSfxShotGate}) and sends each player the ones within earshot (at most 24 per tick),
 * in world coordinates (shipyard points converted; failed conversion = dropped). Server thread only.
 * Log lines "[HITSFX]" when -Dradaraddon.hitsfx.log=true (container real-game test, card 4.5).
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class HitSfxService {
	public static final int PER_PLAYER_PER_TICK = HitSfxBatchPacket.MAX;
	static final boolean LOG = Boolean.getBoolean("radaraddon.hitsfx.log");
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("radaraddon");

	private static final Map<String, HitSfxThrottle> THROTTLES = new HashMap<>();
	private static final HitSfxShotGate SHOTS = new HitSfxShotGate();

	private HitSfxService() {}

	/** Only the struck hull matters. Friendly, empty and parked aircraft keep their skin sound. */
	public static int vehicleDomain(ServerLevel level, long id, HitSfxMaterial material) {
		if (id <= 0 || material == HitSfxMaterial.WATER || level == null || !VsPhysics.isLiveLevel(level))
			return HitSfxRules.NONE;
		if (CraftEvents.knownAircraft(id) || ShipLodOccupancyServer.cachedAircraft(level, id)
				|| TaovAllyIff.isAircraft(level, id)) return HitSfxRules.AIRFRAME;
		var tank = GroundGunRegistry.get(id);
		return material == HitSfxMaterial.STEEL || tank != null && tank.level() == level
				? HitSfxRules.GROUND : HitSfxRules.NONE;
	}

	/** Weapons with a dedicated visual effect feed only the shared sound queue. */
	public static void armorSound(ServerLevel level, Vec3 at, int domain, HitSfxKind kind, HitSfxCaliber caliber) {
		if (!HitSfxRules.armor(domain)) return;
		report(level, at, kind, HitSfxMaterial.STEEL, caliber, HitSfxEvent.tag(HitSfxEvent.ORIGIN_AUDIO, domain), 0, null);
	}

	static String dim(Level level) { return level.dimension().location().toString(); }

	/**
	 * @param at    hit point; may be in shipyard coordinates
	 * @param round the projectile (per-round gate), or null (no gate)
	 */
	public static void report(ServerLevel level, Vec3 at, HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int origin,
	                          double speed, Entity round) {
		report(level, at, kind, material, caliber, origin, speed, round, null, null);
	}

	/**
	 * VFX-HIT-1 (card 3.3): as above, plus the geometry the client's visuals use.
	 * @param dir           incoming direction in world space (null = unknown)
	 * @param storageNormal face normal in the frame of {@code at} (shipyard on a ship; null = unknown); sent as a world vector
	 */
	public static void report(ServerLevel level, Vec3 at, HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int origin,
	                          double speed, Entity round, Vec3 dir, Vec3 storageNormal) {
		report(level, at, kind, material, caliber, origin, speed, round, dir, storageNormal, Double.NaN);
	}

	/**
	 * VFX-HIT-2 review 8.1-1: as above with the armour's back face given by the caller ({@code fixedExit} blocks along the shot,
	 * negative = none) instead of walked through the level; NaN = walk. For armour that is not made of level blocks (ground turrets).
	 */
	public static void report(ServerLevel level, Vec3 at, HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int origin,
	                          double speed, Entity round, Vec3 dir, Vec3 storageNormal, double fixedExit) {
		if (level == null || at == null || kind == null || material == null || caliber == null) return;
		if (!Double.isFinite(at.x) || !Double.isFinite(at.y) || !Double.isFinite(at.z)) return;
		if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		Vec3 world = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level, at);
		if (world == null) return;
		long now = level.getGameTime();
		if (round != null && !SHOTS.allow(dim(level), round.getId(), kind, speed, now)) {
			if (LOG) LOGGER.info("[HITSFX] gated {} {} {} round={} speed={}", kind, material, caliber, round.getId(), String.format("%.2f", speed));
			return;
		}
		// TK-015 rule 1: a hit on a ship travels as shipId + shipyard point, the client re-resolves it (the hot spot rides along)
		com.yourname.radaraddon.vs2.ShipAnchorPoint anchor = com.yourname.radaraddon.vs2.ShipAnchor.at(level, at);
		boolean onShip = anchor != null && anchor.onShip();
		if (!kind.flyby() && material != HitSfxMaterial.WATER) {
			int domain = origin >>> 6;
			if (origin == HitSfxEvent.ORIGIN_TURRET) domain = HitSfxRules.GROUND;
			else if (domain == 0 && onShip) domain = vehicleDomain(level, anchor.shipId, material);
			if (HitSfxRules.armor(domain)) {
				origin = HitSfxEvent.tag(origin, domain);
				if (kind == HitSfxKind.SURFACE) kind = HitSfxKind.NONPEN;
			}
		}
		double[] n = {0, 0, 0};
		if (storageNormal != null && storageNormal.lengthSqr() > 1.0e-9) {
			Vec3 tip = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level, at.add(storageNormal.normalize()));
			if (tip != null) n = HitVfxMath.unit(tip.x - world.x, tip.y - world.y, tip.z - world.z);
		}
		double[] d = dir == null ? new double[]{0, 0, 0} : HitVfxMath.unit(dir.x, dir.y, dir.z);
		// VFX-HIT-2: the struck face in the hit's own frame (axis-aligned there), and for a kinetic penetration the back of
		// the armour, walked in that frame along the shot (loaded chunks only)
		int face = storageNormal == null ? HitVfxMath.FACE_UNKNOWN
				: HitVfxMath.face(HitVfxMath.unit(storageNormal.x, storageNormal.y, storageNormal.z));
		double exit = -1;
		if (kind == HitSfxKind.PENETRATE && !Double.isNaN(fixedExit)) {
			exit = fixedExit >= 0 && Double.isFinite(fixedExit) ? fixedExit : -1;
		} else if (kind == HitSfxKind.PENETRATE && dir != null && dir.lengthSqr() > 1.0e-9) {
			Vec3 local = com.yourname.radaraddon.vs2.ShipAnchor.directionToLocal(level, at, dir);
			if (local != null) exit = HitVfxMath.exitDistance(at.x, at.y, at.z, new double[]{local.x, local.y, local.z}, (x, y, z) -> cell(level, x, y, z));
		}
		THROTTLES.computeIfAbsent(dim(level), k -> new HitSfxThrottle())
				.add(new HitSfxEvent(kind, material, caliber, origin, 1, world.x, world.y, world.z, (float) speed,
						onShip ? anchor.shipId : 0L, onShip ? anchor.lx : 0, onShip ? anchor.ly : 0, onShip ? anchor.lz : 0,
						(float) d[0], (float) d[1], (float) d[2], (float) n[0], (float) n[1], (float) n[2], face, (float) exit));
		if (LOG) LOGGER.info("[HITSFX] report {} {} {} origin={} at={},{},{} speed={} face={} exit={}", kind, material, caliber, origin,
				String.format("%.1f", world.x), String.format("%.1f", world.y), String.format("%.1f", world.z), String.format("%.2f", speed),
				face, String.format("%.2f", exit));
	}

	/**
	 * VFX-HIT-2 review 8.1-2: the struck face's normal for a source that knows the block and the point but not the face (RCWS,
	 * soldiers): {@link HitVfxMath#nearestFace} in the frame of {@code at} (shipyard on a ship; the world direction is turned into
	 * that frame). Null = unknown (the client then guesses from the direction).
	 */
	public static Vec3 faceNormal(Level level, Vec3 at, net.minecraft.core.BlockPos block, Vec3 worldDir) {
		if (level == null || at == null || block == null) return null;
		Vec3 local = worldDir == null || worldDir.lengthSqr() < 1.0e-12 ? null
				: com.yourname.radaraddon.vs2.ShipAnchor.directionToLocal(level, at, worldDir);
		double[] n = HitVfxMath.faceNormal(HitVfxMath.nearestFace(at.x, at.y, at.z, block.getX(), block.getY(), block.getZ(),
				local == null ? null : new double[]{local.x, local.y, local.z}));
		return n == null ? null : new Vec3(n[0], n[1], n[2]);
	}

	/** {@link HitVfxCells} over the server level: unloaded chunks are never read (AGENTS: scans read loaded chunks only). */
	static int cell(ServerLevel level, int x, int y, int z) {
		net.minecraft.core.BlockPos p = new net.minecraft.core.BlockPos(x, y, z);
		if (!level.isLoaded(p)) return HitVfxCells.UNLOADED;
		net.minecraft.world.level.block.state.BlockState s = level.getBlockState(p);
		return s.getCollisionShape(level, p).isEmpty() ? HitVfxCells.OPEN : HitVfxCells.SOLID;
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
		HitSfxThrottle t = THROTTLES.get(dim(level));
		if (level.getGameTime() % 100 == 0) SHOTS.prune(level.getGameTime());
		if (t == null || t.pending() == 0) return;
		List<HitSfxEvent> events = t.drain();
		int sent = 0;
		for (ServerPlayer p : level.players()) {
			Vec3 eye = p.getEyePosition();
			List<HitSfxEvent> mine = new ArrayList<>();
			for (HitSfxEvent ev : events) {
				double r = HitSfxRules.maxRange(ev.kind, ev.caliber);
				if (eye.distanceToSqr(ev.x, ev.y, ev.z) < r * r) mine.add(ev);
			}
			if (mine.isEmpty()) continue;
			mine.sort(Comparator.comparingInt(HitSfxEvent::priority).reversed()
					.thenComparingDouble(ev -> eye.distanceToSqr(ev.x, ev.y, ev.z)));
			if (mine.size() > PER_PLAYER_PER_TICK) mine = new ArrayList<>(mine.subList(0, PER_PLAYER_PER_TICK));
			HitSfxNetwork.send(p, new HitSfxBatchPacket(mine));
			sent += mine.size();
		}
		if (LOG) LOGGER.info("[HITSFX] tick {} dim={} events={} sentEntries={}", level.getGameTime(), dim(level), events.size(), sent);
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof ServerLevel level) {
			THROTTLES.remove(dim(level));
			SHOTS.clearDimension(dim(level));
		}
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent e) {
		THROTTLES.clear();
		SHOTS.clear();
	}
}
