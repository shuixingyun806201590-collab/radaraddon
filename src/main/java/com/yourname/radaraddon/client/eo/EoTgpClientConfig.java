package com.yourname.radaraddon.client.eo;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Client-only targeting-pod preferences. Spec only: no Minecraft types, so a dedicated server can
 * load the class. Values are applied when entering the pod.
 */
public final class EoTgpClientConfig {
	public static final ForgeConfigSpec SPEC;
	public static final ForgeConfigSpec.BooleanValue FULL_HUD;
	public static final ForgeConfigSpec.BooleanValue BLACK_HOT;
	public static final ForgeConfigSpec.DoubleValue SLEW_SENS_MUL;
	public static final ForgeConfigSpec.BooleanValue CUES;
	public static final ForgeConfigSpec.BooleanValue WEAPON_CAM_AUTO;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("tgp");
		FULL_HUD = b.comment("Full display (RWR/ESM/stores). X toggles.")
				.define("fullHud", false);
		BLACK_HOT = b.comment("IR polarity. N cycles TV / white-hot / black-hot.")
				.define("blackHot", false);
		SLEW_SENS_MUL = b.comment("Mouse slew multiplier while in the pod.")
				.defineInRange("slewSensMul", 1.0, 0.20, 3.00);
		CUES = b.comment("Play vanilla lock/laser cue sounds.")
				.define("cues", true);
		b.pop();
		b.push("weaponCam");
		WEAPON_CAM_AUTO = b.comment("Follow your own guided missile / bomb automatically right after launch. Shift+B toggles.")
				.define("autoFollow", false);
		b.pop();
		SPEC = b.build();
	}

	private EoTgpClientConfig() {}

	public static boolean loaded() {
		return SPEC.isLoaded();
	}

	public static boolean fullHud() {
		return loaded() ? FULL_HUD.get() : false;
	}

	public static boolean blackHot() {
		return loaded() ? BLACK_HOT.get() : false;
	}

	public static float slewSensMul() {
		return loaded() ? SLEW_SENS_MUL.get().floatValue() : 1.0f;
	}

	public static boolean cues() {
		return !loaded() || CUES.get();
	}

	public static void setFullHud(boolean value) {
		if (loaded()) FULL_HUD.set(value);
	}

	public static void setBlackHot(boolean value) {
		if (loaded()) BLACK_HOT.set(value);
	}

	public static boolean weaponCamAuto() {
		return loaded() && WEAPON_CAM_AUTO.get();
	}

	public static void setWeaponCamAuto(boolean value) {
		if (loaded()) WEAPON_CAM_AUTO.set(value);
	}

	public static void setSlewSensMul(float value) {
		if (loaded()) SLEW_SENS_MUL.set((double) value);
	}
}
