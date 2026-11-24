package com.yourname.radaraddon.bread.rpg;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.mojang.blaze3d.platform.InputConstants;

import org.lwjgl.glfw.GLFW;

/**
 * Client-only R reload binding (BREAD-B2A 3.1). The binding is only "active" while an empty RPG is in the main hand,
 * so Forge's key lookup leaves R to TEL_HOIST_UP otherwise; the press itself is read raw in {@link BreadRpgKeyTick}
 * (same-key bindings share clicks, so consumeClick is not used).
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BreadRpgKeys {
	public static final KeyMapping RELOAD = new KeyMapping("key.radaraddon.portable_rpg_reload", new EmptyRpgHeld(),
			InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.misc");

	private BreadRpgKeys() {}

	@SubscribeEvent
	public static void register(RegisterKeyMappingsEvent event) {
		event.register(RELOAD);
	}

	public static boolean emptyRpgInHand() {
		Player p = Minecraft.getInstance().player;
		return p != null && p.getMainHandItem().getItem() instanceof BreadRpgItem rpg && !rpg.load().loaded();
	}

	/** Raw state of whatever key or mouse button RELOAD is bound to now. */
	public static boolean rawDown(Minecraft mc) {
		InputConstants.Key key = RELOAD.getKey();
		if (key == null || key.getValue() < 0) {
			return false;
		}
		long window = mc.getWindow().getWindow();
		if (key.getType() == InputConstants.Type.MOUSE) {
			return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
		}
		return InputConstants.isKeyDown(window, key.getValue());
	}
}
