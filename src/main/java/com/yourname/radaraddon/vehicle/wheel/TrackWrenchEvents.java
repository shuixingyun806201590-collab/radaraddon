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
 * {@code RackVisualShiftEvents}（右键留给 Create 扳手原有的换边 / 转向）。
 * TR-4：履带坏了（或这一排履带甩掉了）时扳手右键 = 修理（按住，{@code client.TrackRepairClient} 发包），不再转向 / 潜行拆走
 * （拆走会把损伤一起丢掉）。WD-1：受损的车轮 / 汽车轮胎 / 起落架机轮格同样（{@link WheelBlockEntityBase#damaged}）。GT-1 R1：受损的巨型履带
 * 任一部件格同样（{@link GiantSprocketBlockEntity#damaged}）。独立顶层类。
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

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
		Player player = event.getEntity();
		if (!SensorDisplayWrench.held(player)) return;
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (level == null || pos == null) return;
		if (level.getBlockState(pos).getBlock() instanceof com.yourname.radaraddon.block.TacticalRadioBlock) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.CONSUME);
            return;
        }
        if (GiantArmor.isGiant(level.getBlockState(pos))) {
			// GT-1 R1 巨型履带坏了：扳手右键 = 修理（不转向 / 不潜行拆走）
			GiantSprocketBlockEntity sp = GiantParts.master(level, pos);
			if (sp == null || !sp.damaged()) return;
		} else if (!(level.getBlockEntity(pos) instanceof WheelBlockEntityBase t) || !t.damaged()) return;
		event.setCanceled(true);
		event.setCancellationResult(net.minecraft.world.InteractionResult.CONSUME);
	}

	@SubscribeEvent
	public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
		if (!SensorDisplayWrench.held(event.getEntity())) return;
		BlockState state = event.getState();
		if (state != null && state.getBlock() instanceof TrackBlock) event.setNewSpeed(0.0F);
	}
}
