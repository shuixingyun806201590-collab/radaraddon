package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.CatapultNetwork;
import com.yourname.radaraddon.network.TaxiInputPacket;
import com.yourname.radaraddon.vehicle.wheel.LandingGearClientIndex;
import com.yourname.radaraddon.vehicle.wheel.TaxiInputState;
import com.yourname.radaraddon.vehicle.wheel.TaxiSeat;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** 只读物理方向键，不注册或消费 TEL 的 KeyMapping。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TaxiInputClient {
	private static final TaxiKeySender SENDER = new TaxiKeySender();

	private TaxiInputClient() {}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		boolean active = mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null && mc.isWindowActive()
				&& mc.player.isPassenger();
		int keys = active ? read(mc.getWindow().getWindow()) : 0;
		boolean seated = keys != 0 && TaxiSeat.allowed(mc.player);
		boolean ready = seated && LandingGearClientIndex.taxiReady(mc.level, VsPhysics.shipId(VsPhysics.seatedShip(mc.player)));
		int send = SENDER.poll(keys, seated, ready);
		if (send >= 0 && mc.getConnection() != null) CatapultNetwork.CHANNEL.sendToServer(new TaxiInputPacket(send));
	}

	private static int read(long window) {
		int keys = 0;
		if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_UP)) keys |= TaxiInputState.FORWARD;
		if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_DOWN)) keys |= TaxiInputState.BACK;
		if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT)) keys |= TaxiInputState.LEFT;
		if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT)) keys |= TaxiInputState.RIGHT;
		return keys;
	}
}
