package com.yourname.radaraddon.aam;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 扳手点面推移挂架模型。独立顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class RackVisualShiftEvents {

	private RackVisualShiftEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
		Player player = event.getEntity();
		if (!SensorDisplayWrench.held(player)) {
			return;
		}
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (level == null || pos == null) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (!RackVisualShift.isTunable(state)) {
			return;
		}
		event.setCanceled(true);
		if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) {
			return;
		}
		if (level.isClientSide) {
			return;
		}
		Direction face = event.getFace();
		if (face == null) {
			face = Direction.UP;
		}
		RackVisualShift.applyNudge(level, pos, face, player);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
		if (event.isCanceled()) {
			return;
		}
		if (event.getHand() != InteractionHand.MAIN_HAND) {
			return;
		}
		Player player = event.getEntity();
		if (!SensorDisplayWrench.held(player)) {
			return;
		}
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (level == null || pos == null) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (!RackVisualShift.isTunable(state)) {
			return;
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		event.setUseBlock(Event.Result.DENY);
		event.setUseItem(Event.Result.DENY);
		if (player.isShiftKeyDown()) {
			return;
		}
		if (level.isClientSide) {
			return;
		}
		Direction face = event.getFace();
		if (face == null) {
			face = Direction.UP;
		}
		RackVisualShift.applyNudge(level, pos, face, player);
	}

	@SubscribeEvent
	public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
		if (!SensorDisplayWrench.held(event.getEntity())) {
			return;
		}
		BlockState state = event.getState();
		if (state != null && RackVisualShift.isTunable(state)) {
			event.setNewSpeed(0.0F);
		}
	}

	@SubscribeEvent
	public static void onBreak(BlockEvent.BreakEvent event) {
		if (!RackVisualShift.isTunable(event.getState())) {
			return;
		}
		if (event.getLevel() instanceof Level level) {
			RackVisualShift.forgetWorld(level, event.getPos());
		}
	}
}
