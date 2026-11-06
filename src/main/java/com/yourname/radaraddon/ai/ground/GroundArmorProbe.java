package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.AiCombatMass;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.LongPredicate;

/**
 * CBU-AT：告诉 {@link AiCombatMass} 哪条船是本模组的地面 AI 车（坦克 / 步战车），集束子弹直接命中它们时破甲加成。
 * 判据 = 这条船有 GV 驾驶员（{@link GroundPilots#pilot}：车里的 GV 核心方块每 tick 建 / 续，闲着也在；600 tick 没跑就丢）。
 * 开服时注册；不进 {@link GroundPilots} 的 tick 路径（那里不许 lambda / 方法引用）。服务端主线程调用。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundArmorProbe implements LongPredicate {

	@Override
	public boolean test(long shipId) {
		return shipId > 0L && GroundPilots.pilot(shipId) != null;
	}

	@SubscribeEvent
	public static void onStarting(ServerStartingEvent event) {
		AiCombatMass.groundAi(new GroundArmorProbe());
	}
}
