package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vs2.CatapultLinks;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 机载雷达 HUD 的弹射键（服务端）：{@code SetAirborneModePacket} "CAT" → 雷达控制台所在飞机挂着的弹射器发令。
 * 只置一个请求位，控制台下一 tick 照常预检（储能 / 过载 / 推力不够就拒绝并提示）。顶层类。
 */
public final class CatapultHud {
	private CatapultHud() {}

	public static void fire(ServerPlayer player, BlockEntity radar) {
		if (player == null || radar == null || radar.getLevel() == null) return;
		long id = VsPhysics.shipId(VsPhysics.shipAt(radar.getLevel(), radar.getBlockPos()));
		CatapultLink link = CatapultLinks.get(id);
		if (link == null || link.phase() != CatapultPhase.HOOKED) {
			player.displayClientMessage(Component.translatable("radaraddon.emals.not_hooked"), true);
			return;
		}
		link.requestFire();
	}
}
