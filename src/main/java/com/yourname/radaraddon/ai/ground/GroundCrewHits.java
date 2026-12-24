package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * GV-11：船体挨打记录（{@link ShipDamageEvent}，{@code ShipDamageEvents.flush} 每拍末尾按船合并后发）→ 地面 AI 乘员（{@link GroundTacCrew}）
 * 读"什么时候挨打、从哪来"：攻击方是船 → 那条船的世界坐标；是玩家 → 玩家坐标；都没有 → 方向未知（乘员另用质量下降兜底）。
 * 服务端主线程；超过 512 条时丢掉 6000 刻以前的；停服清空。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundCrewHits {
	private static final Map<Long, GroundCrewHit> HITS = new HashMap<>();

	private GroundCrewHits() {
	}

	@SubscribeEvent
	public static void onDamage(ShipDamageEvent e) {
		if (e.targetShipId <= 0L || !(e.amount > 0.0) || !Double.isFinite(e.amount)) return;
		GroundCrewHit h = HITS.get(e.targetShipId);
		if (h == null) {
			if (HITS.size() > 512) prune(e.gameTime);
			h = new GroundCrewHit();
			HITS.put(e.targetShipId, h);
		}
		// a hit GroundTurretArmor already noted this tick with its direction keeps it (the event it posts has no attacker)
		long source = e.attackerShipId > 0 ? e.attackerShipId :
                com.yourname.radaraddon.combat.ShipDamageEvents.launchAtHit(e.level, e.targetShipId, e.gameTime);
        if (e.level != null && source > 0 && e.kind != com.yourname.radaraddon.combat.ShipDamageKind.SINK)
            vehicleHit(e.level, e.targetShipId, source, e.gameTime);
        boolean keep = h.tick == e.gameTime && h.known;
		h.tick = e.gameTime;
		if (keep && e.attackerShipId <= 0L && e.attackerPlayer == null) return;
		h.known = false;
		if (e.attackerShipId > 0L && e.attackerShipId != e.targetShipId) {
			Vec3 at = VsPhysics.worldPos(VsPhysics.shipById(e.level, e.attackerShipId));
			if (at != null && Double.isFinite(at.x) && Double.isFinite(at.z)) {
				h.fromX = at.x;
				h.fromZ = at.z;
				h.known = true;
			}
		}
		if (!h.known && e.attackerPlayer != null) {
			h.fromX = e.attackerPlayer.getX();
			h.fromZ = e.attackerPlayer.getZ();
			h.known = true;
		}
	}

	/** GV-11: a hit our own code resolved (GroundTurretArmor: a round on the turret), with where it came from when known. */
	public static void vehicleHit(net.minecraft.server.level.ServerLevel level, long victim, long source, long now) {
        GroundCrewHit hit = HITS.get(victim);
        if (hit == null || source <= 0 || source == victim) return;
        if (com.yourname.radaraddon.IffRegistry.isFriend(level, victim, source)
                || com.yourname.radaraddon.compat.taov.TaovAllyIff.isSameTeamOrAlly(level, victim, source)) return;
        hit.hitBy(source, now);
    }

    public static void note(long shipId, long tick, double fromX, double fromZ, boolean known) {
		if (shipId <= 0L) return;
		GroundCrewHit h = HITS.get(shipId);
		if (h == null) {
			if (HITS.size() > 512) prune(tick);
			h = new GroundCrewHit();
			HITS.put(shipId, h);
		}
		h.tick = tick;
		h.known = known;
		h.fromX = fromX;
		h.fromZ = fromZ;
	}

	/** GV-12: the hull went back to TAOV's pool; its id comes back on another hull. */
	public static void forget(long shipId) {
		HITS.remove(shipId);
	}

	/** Last hit on this ship; null = none recorded. */
	public static GroundCrewHit get(long shipId) {
		return HITS.get(shipId);
	}

	private static void prune(long now) {
		for (Iterator<GroundCrewHit> it = HITS.values().iterator(); it.hasNext(); ) {
			if (now - it.next().tick > 6000L) it.remove();
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		HITS.clear();
	}
}
