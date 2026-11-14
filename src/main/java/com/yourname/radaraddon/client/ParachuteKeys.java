package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;

/**
 * PC-6: "pull the T-5 pack" (Options -> Controls; unbound by default, so it takes nobody's key): pulls the worn pack in
 * the air when both hands hold something (Fable r1 #12). Registered by ParachuteClientSetup, read by
 * ParachuteClientEvents. Top-level class.
 */
public final class ParachuteKeys {
	private ParachuteKeys() {}

	public static final KeyMapping PULL = new KeyMapping("key.radaraddon.pull_chute", KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.radaraddon");
}
