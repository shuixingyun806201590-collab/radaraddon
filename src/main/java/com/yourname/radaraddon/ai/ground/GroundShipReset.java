package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretArmor;
import com.yourname.radaraddon.vehicle.wheel.TrackRowWatch;

/**
 * GV-12：TAOV 把船体收回池（{@code AIPool.discard} 真正执行完，{@code MixinAIPoolArenaKeep} 的 RETURN 钩子反射调本类；
 * 被战役 / 竞技场在 HEAD 拦下的不算）后，下一次 {@code /cai spawn} / 我们的造车会把
 * <strong>同一个船号</strong>再发出来（用户 11-03 日志：8 号船 00:50:18 判死回池，00:51:08 新车又是 8 号）。按船号存的地面 AI 状态必须在回池时清掉，
 * 否则新车出生就"继承"旧车：挨打记录（一出生就放烟）、测试坦克的旧单位（同一艘船挂两个 AI 互相下命令、烟一次放两轮）、炮塔装甲缓存、
 * 火控登记（旧炮的损坏 / 座圈卡死计时）、断履带记录、驾驶员卡住状态、OP goto。服务端主线程。顶层类，无状态。
 */
public final class GroundShipReset {
	private GroundShipReset() {
	}

	public static void pooled(long shipId) {
		if (shipId <= 0L) return;
		try {
			com.yourname.radaraddon.campaign.KillFeed.pooled(shipId);
			com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties.forget(shipId);
			com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat.forget(shipId);
			com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat.forget(shipId);
			boolean test = GroundTacTest.forget(shipId);
			GroundCrewHits.forget(shipId);
			GroundTurretArmor.forget(shipId);
			GroundGunRegistry.forget(shipId);
			TrackRowWatch.forget(shipId);
			com.yourname.radaraddon.vehicle.wheel.TrackCrushQueue.forget(shipId);
			com.yourname.radaraddon.campaign.FriendlyArmor.forget(shipId);
            com.yourname.radaraddon.limb.StalkerCore.pooled(shipId);
            GroundNavGoto.stop(shipId);       // stop before removing the old pilot
			GroundPilots.forget(shipId);      // discard pinned model, intent and driver together
			if (test) RadarAddonMod.LOGGER.info("[GV-12] ship {} went back to TAOV's pool: its test-tank AI and ground state dropped", shipId);
		} catch (RuntimeException e) {
			// runs inside TAOV's discard: a failure here must not break the pool, but is reported (the new hull may then inherit state)
			RadarAddonMod.LOGGER.warn("[GV-12] ground state reset of pooled ship {} failed", shipId, e);
		}
	}
}
