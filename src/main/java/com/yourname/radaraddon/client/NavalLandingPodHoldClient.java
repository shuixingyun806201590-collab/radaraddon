package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodBlock;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 登陆仓长按设定穿甲、短按进出。仓内镜头见 {@link NavalLandingPodCabinClient}。顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class NavalLandingPodHoldClient {

	public static final int LONG_PRESS_TICKS = 12;

	private static boolean holding;
	private static int holdTicks;
	private static boolean blockMode;
	private static BlockPos blockPos;
	private static Direction face;
	private static Vec3 clickLoc;
	private static int entityId = -1;
	private static InteractionHand hand = InteractionHand.MAIN_HAND;
	private static boolean rideHolding;
	private static int rideHoldTicks;
	private static boolean rideSawRelease;

	private NavalLandingPodHoldClient() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (!event.getLevel().isClientSide()) {
			return;
		}
		if (event.getHand() != InteractionHand.MAIN_HAND) {
			return;
		}
		if (event.getEntity() != null && event.getEntity().getVehicle() instanceof NavalLandingPodProjectile) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.SUCCESS);
			return;
		}
		if (event.getItemStack() != null && !event.getItemStack().isEmpty()) {
			return;
		}
		if (!(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof NavalLandingPodBlock)) {
			return;
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		holding = true;
		holdTicks = 0;
		blockMode = true;
		blockPos = event.getPos().immutable();
		face = event.getFace() == null ? Direction.UP : event.getFace();
		clickLoc = event.getHitVec() != null ? event.getHitVec().getLocation() : Vec3.atCenterOf(blockPos);
		entityId = -1;
		hand = event.getHand();
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
		if (!event.getLevel().isClientSide()) {
			return;
		}
		if (event.getHand() != InteractionHand.MAIN_HAND) {
			return;
		}
		if (event.getEntity() != null && event.getEntity().getVehicle() instanceof NavalLandingPodProjectile) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.SUCCESS);
			return;
		}
		if (event.getItemStack() != null && !event.getItemStack().isEmpty()) {
			return;
		}
		if (!(event.getTarget() instanceof NavalLandingPodProjectile pod)) {
			return;
		}
		if (pod.isInFlight()) {
			return;
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		holding = true;
		holdTicks = 0;
		blockMode = false;
		blockPos = null;
		entityId = pod.getId();
		hand = event.getHand();
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (tickRideClick(mc)) {
			holding = false;
			return;
		}
		if (!holding) {
			return;
		}
		if (mc.player == null || mc.gameMode == null || mc.screen != null) {
			holding = false;
			return;
		}
		long win = mc.getWindow().getWindow();
		boolean rmb = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
		if (!rmb) {
			if (holdTicks < LONG_PRESS_TICKS) {
				sendUse(mc, false);
			}
			holding = false;
			return;
		}
		holdTicks++;
		if (holdTicks == LONG_PRESS_TICKS) {
			holding = false;
			sendUse(mc, true);
		}
	}

	private static boolean tickRideClick(Minecraft mc) {
		if (mc == null || mc.player == null || mc.gameMode == null) {
			rideHolding = false;
			return false;
		}
		Entity vehicle = mc.player.getVehicle();
		if (!(vehicle instanceof NavalLandingPodProjectile pod)) {
			rideHolding = false;
			rideSawRelease = false;
			return false;
		}
		boolean canExit = pod.isLanded() || pod.isCradled() || pod.isExperienceRide();
		if (mc.screen != null || !mc.player.getMainHandItem().isEmpty() || !canExit) {
			rideHolding = false;
			return true;
		}
		long win = mc.getWindow().getWindow();
		boolean rmb = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
		if (!rmb) {
			rideSawRelease = true;
		}
		if (!rideSawRelease) {
			rideHolding = false;
			return true;
		}
		if (rmb) {
			if (!rideHolding) {
				rideHolding = true;
				rideHoldTicks = 0;
			}
			rideHoldTicks++;
			if (rideHoldTicks == LONG_PRESS_TICKS) {
				rideHolding = false;
				sendRideUse(mc, pod, true);
			}
			return true;
		}
		if (rideHolding) {
			if (rideHoldTicks < LONG_PRESS_TICKS) {
				sendRideUse(mc, pod, false);
			}
			rideHolding = false;
		}
		return true;
	}

	private static void sendRideUse(Minecraft mc, NavalLandingPodProjectile pod, boolean sneakCycle) {
		if (mc.player == null || mc.gameMode == null || mc.getConnection() == null || pod == null) {
			return;
		}
		if (sneakCycle) {
			mc.getConnection().send(new ServerboundPlayerCommandPacket(
					mc.player, ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
		}
		mc.gameMode.interact(mc.player, pod, InteractionHand.MAIN_HAND);
		if (sneakCycle) {
			mc.getConnection().send(new ServerboundPlayerCommandPacket(
					mc.player, ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
		}
	}

	private static void sendUse(Minecraft mc, boolean sneakCycle) {
		if (mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
			return;
		}
		if (sneakCycle) {
			mc.getConnection().send(new ServerboundPlayerCommandPacket(
					mc.player, ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
		}
		if (blockMode && blockPos != null) {
			BlockHitResult hit = new BlockHitResult(
					clickLoc != null ? clickLoc : Vec3.atCenterOf(blockPos),
					face != null ? face : Direction.UP,
					blockPos,
					false);
			mc.gameMode.useItemOn(mc.player, hand, hit);
		} else if (!blockMode && entityId >= 0) {
			Entity e = mc.level != null ? mc.level.getEntity(entityId) : null;
			if (e instanceof NavalLandingPodProjectile) {
				mc.gameMode.interact(mc.player, e, hand);
			}
		}
		if (sneakCycle) {
			mc.getConnection().send(new ServerboundPlayerCommandPacket(
					mc.player, ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
		}
	}
}
