package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vs2.ArrestRegistry;
import com.yourname.radaraddon.vs2.CatapultHookIndex;
import com.yourname.radaraddon.vs2.CatapultLinks;
import com.yourname.radaraddon.vs2.DeckRegistry;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 关服清掉 EM-1 / AG-1 的静态表：挂钩索引、飞机关联、甲板快照 / 反作用力、控制台绑定模式、在用的阻拦索
 * （不跨存档残留 inducer 引用、不撞船 id）。顶层类。
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CatapultServerEvents {
	private CatapultServerEvents() {}

	@SubscribeEvent
	public static void stopped(ServerStoppedEvent e) {
		CatapultHookIndex.clear();
		CatapultLinks.clear();
		DeckRegistry.clear();
		EmalsBindMode.clear();
		ArrestRegistry.clear();
		com.yourname.radaraddon.vehicle.arrest.LandingLensIndex.clear();
	}
}
