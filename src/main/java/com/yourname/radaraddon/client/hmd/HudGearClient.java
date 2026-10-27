package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.vehicle.wheel.LandingGearClientIndex;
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

	/** EM-1 P2：弹射键（默认 \）/ HUD 上的 CAT 钮 → 发 "CAT"，服务端让本机挂着的弹射器发令（预检照做）。 */
	public static void catapult(BlockPos radarPos) {
		if (radarPos == null) return;
		RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(radarPos, "CAT", 0f, 0f, true));
	}

	public static boolean catapultHooked(BlockPos radarPos) {
		return LandingGearClientIndex.catapultHooked(Minecraft.getInstance().level, radarPos);
	}

	private static final long DOUBLE_TAP_MS = 350L;
	private static final int BRAKE_RESEND_TICKS = 10;
	private static BlockPos brakePos;
	private static boolean braking, parked;
	private static int brakeResend;
	private static long lastPressMs;

	/**
	 * 刹车键（每客户端 tick，HUD 在用时）：按住 = 满刹（按下立刻发、按住每 10 tick 续一次，服务端 20 tick 没续自动松开），
	 * 松开发一次松开；350 ms 内连按两下 = 停机刹车切换。
	 */
	public static void tickBrake(BlockPos radarPos, int presses, boolean down) {
		if (radarPos == null) return;
		for (int i = 0; i < presses; i++) {
			long now = System.currentTimeMillis();
			if (now - lastPressMs <= DOUBLE_TAP_MS) {
				togglePark(radarPos);
				lastPressMs = 0L;
			} else {
				lastPressMs = now;
			}
		}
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
