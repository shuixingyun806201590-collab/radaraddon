package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public class FlashProcedure {

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onGui(RenderGuiEvent.Post event) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		MianbaosModernwarfareModVariables.PlayerVariables vars = player
				.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null)
				.orElse(null);
		if (vars == null || !vars.flashed) return;
		int alpha = Mth.clamp((int) Math.round(vars.flash_time), 0, 255);
		if (alpha <= 0) return;
		int w = event.getWindow().getGuiScaledWidth();
		int h = event.getWindow().getGuiScaledHeight();
		event.getGuiGraphics().fill(0, 0, w, h, (alpha << 24) | 0x00FFFFFF);
	}
}
