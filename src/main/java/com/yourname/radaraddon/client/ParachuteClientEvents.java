package com.yourname.radaraddon.client;

import com.yourname.radaraddon.parachute.ParachuteItem;
import com.yourname.radaraddon.parachute.ParachuteNetwork;
import com.yourname.radaraddon.parachute.ParachutePacks;
import com.yourname.radaraddon.parachute.ParachuteRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PC-6 (user 11-14 "保留右键"): pulling the worn T-5 pack by hand, in the air - an empty main hand's right click, a right
 * click on a block while falling (down a ship's side), or the "pull pack" key (ParachuteKeys) - each asks the server
 * (ParachutePullPacket), which checks it all again; the hand-held pack's right click stays ParachuteItem.use. And the
 * client's PC-6 state cleared on logout. Forge bus, client. Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class ParachuteClientEvents {
	private ParachuteClientEvents() {}

	/** Falling at least this fast (blocks a tick) before a right click on a block pulls the pack instead. */
	static final double BLOCK_FALL = 0.3;

	private static final EjectionInput RESERVE = new EjectionInput();

	public static void reserve(int seatId) {
		var mc = Minecraft.getInstance();
		RESERVE.sync(seatId, mc.options.keyJump.isDown() || mc.screen != null || !mc.isWindowActive());
	}

	private static boolean falling(Player p) {
		return p != null && p.isAlive() && ParachuteItem.canDeploy(p) && p.getDeltaMovement().y < 0;
	}

	@SubscribeEvent
	public static void hint(RenderGuiEvent.Post e) {
		if (!RESERVE.ready()) return;
		var mc = Minecraft.getInstance();
		if (mc.options.hideGui || mc.screen != null || !falling(mc.player)) return;
		var gui = e.getGuiGraphics();
		String key = mc.options.keyJump.getTranslatedKeyMessage().getString();
		gui.drawCenteredString(mc.font, "自由落体中 · 按 [" + key + "] 开伞", gui.guiWidth() / 2, gui.guiHeight() - 84, 0xFFFFFF55);
	}

	static boolean canPull(Player p) {
		return !RESERVE.ready() && p != null && p == Minecraft.getInstance().player && ParachutePacks.worn(p) && ParachuteItem.canDeploy(p)
				&& !p.getCooldowns().isOnCooldown(ParachuteRegistry.PACK.get());
	}

	@SubscribeEvent
	public static void emptyClick(PlayerInteractEvent.RightClickEmpty e) {
		if (e.getHand() == InteractionHand.MAIN_HAND && canPull(e.getEntity())) {
			ParachuteNetwork.pull();
		}
	}

	@SubscribeEvent
	public static void blockClick(PlayerInteractEvent.RightClickBlock e) {
		if (e.getLevel().isClientSide() && e.getHand() == InteractionHand.MAIN_HAND && canPull(e.getEntity())
				&& e.getEntity().getDeltaMovement().y < -BLOCK_FALL) {
			ParachuteNetwork.pull();
			e.setCanceled(true);
			e.setCancellationResult(InteractionResult.SUCCESS);
		}
	}

	@SubscribeEvent
	public static void tick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		if (RESERVE.ready()) {
			var mc = Minecraft.getInstance();
			int seat = RESERVE.poll(mc.options.keyJump.isDown(), mc.screen == null && mc.isWindowActive(), falling(mc.player));
			if (seat != 0) ParachuteNetwork.pull(seat);
		}
		while (ParachuteKeys.PULL.consumeClick()) {
			if (canPull(Minecraft.getInstance().player)) {
				ParachuteNetwork.pull();
			}
		}
	}

	@SubscribeEvent
	public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
		RESERVE.sync(0, false);
		StaticLineClient.clear();
		LandingRoll.clear();
	}
}
