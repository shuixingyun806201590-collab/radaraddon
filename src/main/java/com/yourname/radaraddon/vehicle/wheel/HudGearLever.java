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

	/** HUD 刹车：on = 按住（续期 1 s），off = 松开。不提示（按住时每 0.5 s 一包）。 */
	public static void brake(ServerPlayer player, BlockEntity radar, boolean on) {
		VsWheelInducer ind = inducer(radar);
		if (ind != null && radar.getLevel() != null) ind.hudBrake(on, radar.getLevel().getGameTime());
	}

	/** HUD 停机刹车（停机刹车键，默认 = / 点 BRK 钮）：锁存满刹，再切一次解除。 */
	public static void park(ServerPlayer player, BlockEntity radar) {
		VsWheelInducer ind = inducer(radar);
		if (player == null) return;
		if (ind == null) {
			player.displayClientMessage(Component.translatable("radaraddon.gear.hud_none"), true);
			return;
		}
		player.displayClientMessage(Component.translatable(ind.toggleHudPark() ? "radaraddon.gear.park_on" : "radaraddon.gear.park_off"), true);
	}

	private static VsWheelInducer inducer(BlockEntity radar) {
		if (radar == null || radar.getLevel() == null) return null;
		VsWheelInducer ind = VsPhysics.wheelControllerIfPresent(VsPhysics.shipAt(radar.getLevel(), radar.getBlockPos()));
		return ind != null && ind.wheelCount() > 0 ? ind : null;
	}
}
