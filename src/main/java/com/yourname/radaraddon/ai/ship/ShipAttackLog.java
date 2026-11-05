package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who fired on a hull the ship AI flies for a player (SH-3, the RETURN_FIRE rule and the IFF rule's self-defence): every projectile that
 * spawns on a VS hull is stamped with that hull ("ShipAiFrom", missiles already carry "radaraddon_host_ship"); every SCAN_EVERY ticks a
 * flown hull looks for projectiles within NEAR m of its box that come from another hull and close on it, and remembers that hull as its
 * attacker for HOLD ticks. Server thread. Top-level class; ShipIncomingFilter is its entity filter.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipAttackLog {
	public static final String FROM = "ShipAiFrom";
	static final long HOLD = 600, SCAN_EVERY = 10;
	static final double NEAR = 48;
	/** By victim hull: {attacker hull, tick}. */
	private static final Map<Long, long[]> LAST = new HashMap<>();
	private static final ShipIncomingFilter FILTER = new ShipIncomingFilter();

	private ShipAttackLog() {
	}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent e) {
		// IFF-1: a reloaded round is not at its launcher (its saved ShipAiFrom, if any, came back with it); defenders read this key now.
		if (e.loadedFromDisk() || !(e.getEntity() instanceof Projectile p) || !(e.getLevel() instanceof ServerLevel l)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (p.getPersistentData().contains(FROM) || p.getPersistentData().getLong("radaraddon_host_ship") != 0) return;
		long from = VsPhysics.shipId(VsPhysics.shipAt(l, BlockPos.containing(p.position())));
		if (from > 0) p.getPersistentData().putLong(FROM, from);
	}

	/** The hull that launched a projectile: the missile's host hull, else the hull it spawned on; 0 when neither. */
	public static long from(Entity e) {
		long host = e.getPersistentData().getLong("radaraddon_host_ship");
		return host != 0 ? host : e.getPersistentData().getLong(FROM);
	}

	/** Called by the hull's pilot every SCAN_EVERY ticks: projectiles from other hulls closing within NEAR m of its box mark an attack. */
	static void scan(ServerLevel l, long sid, AABB hull, long now) {
		if (hull == null) return;
		Vec3 c = hull.getCenter();
		List<Entity> near = l.getEntities((Entity) null, hull.inflate(NEAR), FILTER);
		for (Entity e : near) {
			long from = from(e);
			if (from <= 0 || from == sid) continue;
			Vec3 v = e.getDeltaMovement();
			if (v.dot(c.subtract(e.position())) <= 0) continue;
			attacked(sid, from, now);
		}
	}

	public static void attacked(long victim, long attacker, long now) {
		LAST.put(victim, new long[]{attacker, now});
	}

	/** The hull has been fired upon within HOLD ticks. */
	public static boolean attacked(long victim, long now) {
		long[] r = LAST.get(victim);
		return r != null && now - r[1] <= HOLD;
	}

	public static boolean attackedBy(long victim, long attacker, long now) {
		long[] r = LAST.get(victim);
		return r != null && r[0] == attacker && now - r[1] <= HOLD;
	}

	/** The latest attacker of the hull within HOLD ticks, or 0. */
	public static long attackerOf(long victim, long now) {
		long[] r = LAST.get(victim);
		return r != null && now - r[1] <= HOLD ? r[0] : 0;
	}

	static void forget(long victim) {
		LAST.remove(victim);
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		LAST.clear();
	}
}
