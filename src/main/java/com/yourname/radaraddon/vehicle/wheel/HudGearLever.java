package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 机载雷达 HUD 的起落架手柄（服务端）：玩家在 HUD 按键/点 GR 钮 → {@code SetAirborneModePacket} "GEAR" → 这里切换
 * 雷达控制台所在船的手柄（{@link VsWheelInducer#toggleHudGearUp}）。手柄与红石"收起"取或；地面防收锁照旧。
 * 手柄在 VS 附件上，不存盘：重进世界后回到"放下"。顶层类。
 */
public final class HudGearLever {
	private HudGearLever() {}

	public static void toggle(ServerPlayer player, BlockEntity radar) {
		if (player == null || radar == null || radar.getLevel() == null) return;
		Object ship = VsPhysics.shipAt(radar.getLevel(), radar.getBlockPos());
		VsWheelInducer ind = VsPhysics.wheelControllerIfPresent(ship);
		if (ind == null || ind.wheelCount() == 0) {
			player.displayClientMessage(Component.translatable("radaraddon.gear.hud_none"), true);
			return;
		}
		boolean up = ind.toggleHudGearUp();
		String key = !up ? "radaraddon.gear.hud_down"
				: ind.weightOnWheels() ? "radaraddon.gear.hud_wow" : "radaraddon.gear.hud_up";
		player.displayClientMessage(Component.translatable(key), true);
	}
}
