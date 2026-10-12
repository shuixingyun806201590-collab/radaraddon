package com.yourname.radaraddon.client.ops;

import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.network.OpsMapSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.OpsMapHot;

/** 客户端运维 GPS 状态。专用服钩子类，勿在服务端加载 Screen。 */
public final class OpsMapClient {

	public static volatile int aiPct = 100;
	public static volatile int vanillaPct = 100;
	public static volatile boolean autoItems;
	public static volatile boolean autoMobs;
	public static volatile List<OpsMapHot> hot = List.of();

	private OpsMapClient() {}

	public static void onSync(OpsMapSyncPacket p) {
		Minecraft mc = Minecraft.getInstance();
		if (!p.allowed) {
			if (mc.screen instanceof com.yourname.radaraddon.client.screen.WorldMapScreen map && map.isOpsMap()) {
				map.onClose();
			}
			if (mc.player != null) {
				mc.player.displayClientMessage(Component.literal(
						"§c运维 GPS（J）仅 OP。机载火控 GPS 请从雷达屏幕进入。"), true);
			}
			return;
		}
		aiPct = p.aiPct;
		vanillaPct = p.vanillaPct;
		autoItems = p.autoItems;
		autoMobs = p.autoMobs;
		hot = new ArrayList<>(p.hot);
		if (p.open) {
			WorldMapApi.openOps(mc.screen);
		}
	}
}
