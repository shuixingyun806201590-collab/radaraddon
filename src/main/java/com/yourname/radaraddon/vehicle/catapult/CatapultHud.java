package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vs2.CatapultLinks;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 机载雷达 HUD 直接操作弹射器（服务端）。操作的是雷达所在飞机**挂着**的弹射器，或前轮正停在其**挂钩区**里的那一台。
 * <ul>
 *   <li>{@link #HUD_MAIN}（弹射键 {@code \} / HOOK·LNCH 钮）：在挂钩区里 → 立即挂钩；已挂上 → 弹射（照做预检）；</li>
 *   <li>{@link #HUD_SPEED}（末速钮）：末速换下一档（循环）；</li>
 *   <li>{@link #HUD_UNHOOK}（UNH 钮）：脱钩；</li>
 *   <li>{@link #HUD_HOOK}（AG-1 尾钩键 {@code -} / HOOK 钮）：放下 / 收起本机尾钩（飞机车轮 inducer 上的 HUD 手柄）。</li>
 * </ul>
 * 只置请求位，弹射器本体下一 tick 执行并提示。顶层类。
 */
public final class CatapultHud {
	public static final int HUD_MAIN = 1, HUD_SPEED = 2, HUD_UNHOOK = 3, HUD_HOOK = 4;

	private CatapultHud() {}

	/** 兼容主通道 SetAirborneMode 码 12（协议 371）："CAT" = 主操作。 */
	public static void fire(ServerPlayer player, BlockEntity radar) {
		action(player, radar, HUD_MAIN);
	}

	public static void action(ServerPlayer player, BlockEntity radar, int action) {
		if (player == null || radar == null || radar.getLevel() == null) return;
		Object ship = VsPhysics.shipAt(radar.getLevel(), radar.getBlockPos());
		long id = VsPhysics.shipId(ship);
		if (action == HUD_HOOK) {
			com.yourname.radaraddon.vs2.VsWheelInducer ind = VsPhysics.wheelControllerIfPresent(ship);
			if (ind == null || ind.hookCount() == 0) {
				player.displayClientMessage(Component.translatable("radaraddon.arrest.hud_none"), true);
				return;
			}
			boolean down = ind.toggleHudHookDown();
			player.displayClientMessage(Component.translatable(down ? "radaraddon.arrest.hud_down" : "radaraddon.arrest.hud_up"), true);
			return;
		}
		CatapultLink hooked = CatapultLinks.get(id);
		CatapultLink l = hooked != null ? hooked : CatapultLinks.zone(id, radar.getLevel().getGameTime());
		if (l == null) {
			player.displayClientMessage(Component.translatable("radaraddon.emals.hud_none"), true);
			return;
		}
		if (action == HUD_SPEED) {
			l.requestSpeedStep(1);
		} else if (action == HUD_UNHOOK) {
			l.requestUnhook();
		} else if (hooked == null) {
			l.requestHook(id);
		} else if (hooked.phase() == CatapultPhase.HOOKED) {
			hooked.requestFire();
		} else {
			player.displayClientMessage(Component.translatable("radaraddon.emals.busy"), true);
		}
	}
}
