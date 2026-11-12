package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.network.CatapultActionPacket;
import com.yourname.radaraddon.network.CatapultNetwork;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.vehicle.catapult.CatapultHud;
import com.yourname.radaraddon.vehicle.wheel.LandingGearClientIndex;
import com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * 机载雷达 HUD 的起落架手柄（客户端）：按键 {@code HUD_GEAR}（默认 '）或点 HUD 上的 GR 钮 → 发 "GEAR" 给服务端切换本机手柄；
 * 钮上显示本机起落架状态（DN 放好 / UP 收好 / 正在放、收时闪 v ^）。顶层类。
 */
public final class HudGearClient {
	private HudGearClient() {}

	public static void toggle(BlockPos radarPos) {
		if (radarPos == null) return;
		RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, "GEAR", 0f, 0f, true));
	}

	/**
	 * EM-1：弹射键（默认 \）/ HUD 的 HOOK·LNCH 钮 → 弹射器通道发"主操作"：前轮在挂钩区里 = 立即挂钩，已挂上 = 弹射（服务端照做预检）。
	 */
	public static void catapult(BlockPos radarPos) {
		sendCatapult(radarPos, CatapultHud.HUD_MAIN);
	}

	/** HUD 的 V 钮：末速换下一档（循环）。 */
	public static void catapultSpeed(BlockPos radarPos) {
		sendCatapult(radarPos, CatapultHud.HUD_SPEED);
	}

	/** HUD 的 UNH 钮：脱钩。 */
	public static void catapultUnhook(BlockPos radarPos) {
		sendCatapult(radarPos, CatapultHud.HUD_UNHOOK);
	}

	/** AG-1：尾钩键（默认 -）/ HUD 的 HOOK 钮：放下 / 收起本机尾钩。 */
	public static void tailhook(BlockPos radarPos) {
		sendCatapult(radarPos, CatapultHud.HUD_HOOK);
	}

	/** PC-5 r5：减速伞键（默认 Backspace）：本机减速伞拉出 / 抛掉（独立通道 radaraddon:drag_chute，服务端 DragChuteHud）。 */
	public static void chute(BlockPos radarPos) {
		if (radarPos == null) return;
		com.yourname.radaraddon.parachute.DragChuteNetwork.sendToServer(new com.yourname.radaraddon.parachute.DragChuteHudPacket(radarPos));
	}

	/** 本机尾钩（没有返回 null）。 */
	public static com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity tailhookOf(BlockPos radarPos) {
		return com.yourname.radaraddon.vehicle.arrest.TailhookClientIndex.forRadar(Minecraft.getInstance().level, radarPos);
	}

	/** 尾钩钮：HOOK（亮 = 放下）/ TRAP（钩住）/ BOLT 闪（4 s 内没钩上，复飞）。 */
	public static String tailhookLabel(com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity hook) {
		if (hook == null) return "";
		if (hook.engaged()) return "TRAP";
		net.minecraft.world.level.Level level = hook.getLevel();
		if (level != null && level.getGameTime() - hook.eventTick() < 80 && hook.lastEvent().startsWith("BOLTER")) {
			return (System.currentTimeMillis() / 300L) % 2L == 0L ? "BOLT" : "";
		}
		return "HOOK";
	}

	private static void sendCatapult(BlockPos radarPos, int action) {
		if (radarPos == null) return;
		CatapultNetwork.sendToServer(new CatapultActionPacket(radarPos, CatapultActionPacket.SOURCE_HUD, action));
	}

	/** 本机弹射器状态 {CAT_*, 设定末速 m/s}（本机前起落架同步来的）。 */
	public static int[] catapultState(BlockPos radarPos) {
		return LandingGearClientIndex.catapult(Minecraft.getInstance().level, radarPos);
	}

	public static String catapultLabel(int state) {
		if (state == WheelBlockEntityBase.CAT_ZONE) return "HOOK";
		if (state == WheelBlockEntityBase.CAT_ALIGN) return (System.currentTimeMillis() / 400L) % 2L == 0L ? "ALGN" : "....";  // 对正 / 落杆中
		if (state == WheelBlockEntityBase.CAT_HOOKED) return "LNCH";
		return (System.currentTimeMillis() / 250L) % 2L == 0L ? "CAT" : ">>>";
	}

	private static final int BRAKE_RESEND_TICKS = 10;
	private static BlockPos brakePos;
	private static boolean braking, parked;
	private static int brakeResend;

	/**
	 * 刹车键（每客户端 tick，HUD 在用时）：按住 = 满刹（按下立刻发、按住每 10 tick 续一次，服务端 20 tick 没续自动松开），
	 * 松开发一次松开。停机刹车是单独的键（KeyBindings.HUD_PARK_BRAKE → {@link #togglePark}，用户 10-27），不再双击。
	 */
	public static void tickBrake(BlockPos radarPos, boolean down) {
		if (radarPos == null) return;
		if (down) {
			if (!braking || --brakeResend <= 0 || !radarPos.equals(brakePos)) {
				send(radarPos, "BRAKE", 1f);
				brakeResend = BRAKE_RESEND_TICKS;
			}
			braking = true;
			brakePos = radarPos;
		} else if (braking) {
			releaseBrake();
		}
	}

	/** 离开 HUD / 进镜头视角时松开（服务端到期也会松开）。 */
	public static void releaseBrake() {
		if (braking && brakePos != null) send(brakePos, "BRAKE", 0f);
		braking = false;
	}

	public static void togglePark(BlockPos radarPos) {
		if (radarPos == null) return;
		parked = !parked;
		send(radarPos, "PARK", 0f);
	}

	/** HUD 刹车钮文字：PRK 停机刹车 / BRK 按住刹车中 / 否则 BRK（暗）。 */
	public static boolean brakeOn() { return braking || parked; }

	public static String brakeLabel() { return parked ? "PRK" : "BRK"; }

	private static void send(BlockPos pos, String mode, float arg) {
		RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(pos, mode, arg, 0f, true));
	}

	public static int state(BlockPos radarPos) {
		Minecraft mc = Minecraft.getInstance();
		return LandingGearClientIndex.state(mc.level, radarPos);
	}

	public static String label(int state) {
		boolean blink = (System.currentTimeMillis() / 400L) % 2L == 0L;
		if (state == LandingGearClientIndex.DOWN) return "DN";
		if (state == LandingGearClientIndex.UP) return "UP";
		if (state == LandingGearClientIndex.MOVING_DOWN) return blink ? "v" : "DN";
		if (state == LandingGearClientIndex.MOVING_UP) return blink ? "^" : "UP";
		return "";
	}
}
