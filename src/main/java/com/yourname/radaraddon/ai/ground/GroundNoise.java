package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * GV-14 听觉：谁刚开了枪 / 炮（地面 AI 坦克 600 m 内听得到、枪口焰看得见）。服务端，按出膛（{@link EntityJoinLevelEvent}，存档读回的不算）记：
 * <ul>
 * <li>主人是玩家的模组弹（枪、火箭、导弹……）：记这个玩家，玩家在 VS 载具上再记那条船；原版的箭 / 雪球 / 鱼钩不算（不响）；</li>
 * <li>没有主人的 CBC 炮弹：出膛点在哪条船的船坞里就记那条船（玩家的车 / 船，测试对打里也包括 AI 坦克自己），岸上的炮记 6 m 内最近的玩家。</li>
 * </ul>
 * {@link GroundTacSense} / {@link GroundTacTest} 装候选时读 {@link #player} / {@link #ship} 填 {@code GroundObs.firedTick}。只是声音线索：
 * 出任何错都吞掉，不挡出膛。顶层类，无 lambda；只在服务端主线程读写。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundNoise {
	/** Entries older than this (ticks) are dropped when the maps grow. */
	static final long KEEP = 200;
	static final double GROUND_GUN_CREW = 6.0;
	private static final Map<Long, Long> PLAYERS = new HashMap<>(), SHIPS = new HashMap<>();
	private static final Map<Class<?>, Boolean> CANNON = new HashMap<>();

	private GroundNoise() {
	}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent e) {
		if (e.loadedFromDisk() || !(e.getLevel() instanceof ServerLevel l) || !(e.getEntity() instanceof Projectile pr)) return;
		try {
			record(l, pr);
		} catch (RuntimeException ignored) {
			// a sound cue only: never block a spawn
		}
	}

	static void record(ServerLevel l, Projectile pr) {
		long now = l.getGameTime();
		Entity owner = pr.getOwner();
		if (owner instanceof ServerPlayer p) {
            if(com.yourname.radaraddon.campaign.FilmMode.hidden(p))return;
			if (pr.getClass().getName().startsWith("net.minecraft.")) return;   // arrow, snowball, trident, hook: not a gun
			put(PLAYERS, p.getId(), now);
			long ship = CampaignIntel.playerShip(p);
			if (ship != 0) put(SHIPS, ship, now);
			return;
		}
		if (owner != null || !cannonRound(pr)) return;
		Vec3 at = pr.position();
		long id = VsPhysics.shipId(VsPhysics.shipAt(l, BlockPos.containing(at)));
		if (id != 0) {
			put(SHIPS, id, now);
			return;
		}
		ServerPlayer best = null;
		double bestD = GROUND_GUN_CREW * GROUND_GUN_CREW;
		for (ServerPlayer p : l.players()) {
            if(com.yourname.radaraddon.campaign.FilmMode.hidden(p))continue;
			double d = p.position().distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		if (best != null) put(PLAYERS, best.getId(), now);
	}

	/** Last game tick player entity {@code id} fired a gun; {@code Long.MIN_VALUE} = not lately. */
	public static long player(long id, long now) {
		return get(PLAYERS, id, now);
	}

	/** Last game tick a gun on VS ship {@code shipId} fired; {@code Long.MIN_VALUE} = not lately. */
	public static long ship(long shipId, long now) {
		return get(SHIPS, shipId, now);
	}

	private static long get(Map<Long, Long> m, long id, long now) {
		Long t = m.get(id);
		if (t == null || t > now || now - t > KEEP) return Long.MIN_VALUE;
		return t;
	}

	private static void put(Map<Long, Long> m, long id, long now) {
		m.put(id, now);
		if (m.size() > 256) {
			for (Iterator<Map.Entry<Long, Long>> it = m.entrySet().iterator(); it.hasNext();) {
				long t = it.next().getValue();
				if (t > now || now - t > KEEP) it.remove();
			}
		}
	}

	/** CBC 炮弹基类（按类名认，不硬引 CBC）：AbstractCannonProjectile 的任何子类。 */
	static boolean cannonRound(Entity e) {
		Class<?> c = e.getClass();
		Boolean k = CANNON.get(c);
		if (k == null) {
			k = Boolean.FALSE;
			for (Class<?> s = c; s != null && s != Object.class; s = s.getSuperclass()) {
				if (s.getName().equals("rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile")) {
					k = Boolean.TRUE;
					break;
				}
			}
			CANNON.put(c, k);
		}
		return k;
	}
}
