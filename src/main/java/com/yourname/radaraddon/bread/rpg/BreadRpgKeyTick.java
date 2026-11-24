package com.yourname.radaraddon.bread.rpg;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

/** Rising edge of the reload key, no screen open, empty RPG in hand → one empty reload packet. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class BreadRpgKeyTick {
	private static boolean wasDown;

	private BreadRpgKeyTick() {}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		boolean down = mc.player != null && BreadRpgKeys.rawDown(mc);
		boolean rising = down && !wasDown;
		wasDown = down;
		if (rising && mc.screen == null && BreadRpgKeys.emptyRpgInHand()) {
			MianbaosModernwarfareMod.PACKET_HANDLER.sendToServer(new BreadRpgReloadPacket());
		}
	}
}
