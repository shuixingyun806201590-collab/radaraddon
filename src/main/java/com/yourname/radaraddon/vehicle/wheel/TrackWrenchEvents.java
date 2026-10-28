package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-2：拿 Create 扳手左键点履带 = 调端轮 / 换外形 / 拆装侧裙（{@link TrackAdjust}），不挖方块。同挂架武器的
 * {@code RackVisualShiftEvents}（右键留给 Create 扳手原有的换边 / 转向）。独立顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class TrackWrenchEvents {

	private TrackWrenchEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
		Player player = event.getEntity();
		if (!SensorDisplayWrench.held(player)) return;
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (level == null || pos == null) return;
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof TrackBlock)) return;
		event.setCanceled(true);
		if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || level.isClientSide) return;
		Direction face = event.getFace();
		TrackAdjust.apply(level, pos, face == null ? Direction.UP : face, player);
	}

	@SubscribeEvent
	public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
		if (!SensorDisplayWrench.held(event.getEntity())) return;
		BlockState state = event.getState();
		if (state != null && state.getBlock() instanceof TrackBlock) event.setNewSpeed(0.0F);
	}
}
