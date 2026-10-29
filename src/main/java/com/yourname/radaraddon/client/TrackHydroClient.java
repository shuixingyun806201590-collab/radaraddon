package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.TrackHydroPacket;
import com.yourname.radaraddon.network.TrackNetwork;
import com.yourname.radaraddon.vehicle.wheel.TrackHydroControl;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-3 液气悬挂按键发包：没开界面时读 {@link TrackHydroKeys}，按住期间每 2 tick 发一次掩码（服务端几 tick 收不到算松开），
 * 松开发一次 0；复位按一下发一次。服务端按玩家所在那辆车生效。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class TrackHydroClient {
	private static int lastMask, ticks;

	private TrackHydroClient() {}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.getConnection() == null) {
			lastMask = 0;
			return;
		}
		int mask = 0;
		boolean reset = false;
		if (mc.screen == null) {
			for (int c = 0; c < TrackHydroControl.CHANNELS; c++) {
				if (TrackHydroKeys.UP[c].isDown()) mask |= 1 << (2 * c);
				if (TrackHydroKeys.DOWN[c].isDown()) mask |= 1 << (2 * c + 1);
			}
			while (TrackHydroKeys.RESET.consumeClick()) reset = true;
		}
		ticks++;
		if (reset || mask != lastMask || (mask != 0 && ticks % 2 == 0)) TrackNetwork.sendToServer(new TrackHydroPacket(mask, reset));
		lastMask = mask;
	}
}
