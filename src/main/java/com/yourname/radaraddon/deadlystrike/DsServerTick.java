package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiMissileShip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 致命打击服务端心跳。顶层类，无内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DsServerTick {
	private static boolean learnDir;

	private DsServerTick() {
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onJoin(EntityJoinLevelEvent event) {
		Entity e = event.getEntity();
		if (e == null || e.level().isClientSide) {
			return;
		}
		DsLaunchContext.stampIfPending(e);
		net.minecraft.nbt.CompoundTag learnTag = e.getPersistentData();
		long learnShot = learnTag.getLong(com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide.SHOT);
		if (learnShot > 0L && e.level() instanceof ServerLevel learnLevel) {
			double learnRange = learnTag.contains("radaraddon_learn_range") ? learnTag.getDouble("radaraddon_learn_range") : Double.NaN;
			com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace.recall(learnLevel, learnShot, e.getUUID(),
					learnTag.getString(com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide.GUIDE),
					learnTag.getLong("radaraddon_learn_target"), learnTag.getString("radaraddon_learn_provider"),
					learnTag.getLong("radaraddon_learn_team"), learnTag.getInt("radaraddon_learn_gen"),
					learnRange, learnLevel.getGameTime());
		}
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent event) {
		com.yourname.radaraddon.ai.BvrAirGhost.closeAll();
		com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot.closeAll();
		com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.clear();
		DsWorkbenchHost.clear();
        DsBrainV2Attach.clear();
        DsRtbRefresh.clearSession();
		com.yourname.radaraddon.deadlystrike.v2.DsStagingGate.clear();
		DsAssetTransfers.clear();
		DsSpawnQuote.clear();
        DsRtbExchange.clear();
	}

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        DsAssetTransfers.live().disconnect(event.getEntity().getUUID().toString());
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (!(event.level instanceof ServerLevel level)) {
			return;
		}
if (event.phase == TickEvent.Phase.START) { DsRtbExchange.prepare(level); return; }
		if (!learnDir) {
			try {
				com.yourname.radaraddon.deadlystrike.learn.DsLearnStore.bind(level.getServer()
						.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("radaraddon-learn"));
				learnDir = true;
			} catch (Throwable ignored) {
			}
		}
		com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot.tick(level, level.getGameTime());
		try {
			if (level.getGameTime() % 20L == 0L) com.yourname.radaraddon.ai.BvrAirGhost.prune(level);
			DsAssetTransfers.live().expire(level.getServer().getTickCount());
            DsRtbExchange.resume(level);
			if (level.getGameTime() % 20L == 0L) {
				for (net.minecraft.server.level.ServerPlayer player : level.players()) DsSpawnQuote.resume(player);
			}
            AiMissileShip.tickLevel(level);
			DsShipBrain.tickLevel(level);
			DsRtbRefresh.tick(level);
		} catch (Throwable t) {
			if (level.getGameTime() % 80L == 0L) {
				// #region agent log
				com.yourname.radaraddon.ai.AiMissileDbg.log("B", "DsServerTick.java:tick", "throw",
						"{\"err\":\"" + com.yourname.radaraddon.ai.AiMissileDbg.esc(String.valueOf(t)) + "\"}");
				// #endregion
			}
		}
	}
}
