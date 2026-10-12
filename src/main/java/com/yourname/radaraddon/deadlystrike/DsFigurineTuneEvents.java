package com.yourname.radaraddon.deadlystrike;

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
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 潜行左键隐藏底座。扳手点击沿面挪动模型，潜行反向。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class DsFigurineTuneEvents {

	private DsFigurineTuneEvents() {
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
		Player player = event.getEntity();
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (player == null || level == null || pos == null) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof DsFigurineBlock)) {
			return;
		}
		boolean wrench = SensorDisplayWrench.held(player);
		boolean shift = player.isShiftKeyDown();
		if (!wrench && !shift) {
			return;
		}
		event.setCanceled(true);
		if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || level.isClientSide) {
			return;
		}
		if (wrench) {
			DsFigurineTune.nudge(level, pos, face(event.getFace()), shift, player);
		} else {
			DsFigurineTune.toggleBase(level, pos, player);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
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
		if (!(state.getBlock() instanceof DsFigurineBlock)) {
			return;
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		event.setUseBlock(Event.Result.DENY);
		event.setUseItem(Event.Result.DENY);
		if (level.isClientSide) {
			return;
		}
		DsFigurineTune.nudge(level, pos, face(event.getFace()), player.isShiftKeyDown(), player);
	}

	@SubscribeEvent
	public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
		Player player = event.getEntity();
		BlockState state = event.getState();
		if (player == null || state == null || !(state.getBlock() instanceof DsFigurineBlock)) {
			return;
		}
		if (SensorDisplayWrench.held(player) || player.isShiftKeyDown()) {
			event.setNewSpeed(0.0F);
		}
	}

	private static Direction face(Direction face) {
		return face == null ? Direction.UP : face;
	}
}
