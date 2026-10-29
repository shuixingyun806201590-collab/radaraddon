package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-6 E 履带悬挂点方块调（用户要求去界面 / 按键，红石驱动液气；服务端说了算，不走包）。空手 = 主手空着。独立顶层类。
 * <ul>
 *   <li>空手右键（不潜行）：动作栏显示本格行程比例、当前 / 目标升高、顶面红石、本排悬挂样式（TR-6 F），端格再加端轮 dy / dz；</li>
 *   <li>空手潜行右键<b>顶面</b>：本格行程 +25%（封顶 +100%）；空手潜行左键<b>顶面</b>：−25%（封底 −100%），动作栏回显；
 *       按住连续调，同一格最快每 {@link TrackHydro#GAIN_REPEAT_TICKS} tick 一档；</li>
 *   <li>空手潜行右键其他面：原加速度档（{@link WheelBlockUse#cycleAccel}）；</li>
 *   <li>潜行空手左键顶面双端取消挖掘（同 {@link TrackWrenchEvents} 的左键写法：所有动作都取消，服务端 START 才调），创造模式不会一下拆掉；
 *       其余左键照常（不潜行、手里有东西、点别的面）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class TrackHydroClicks {

	private TrackHydroClicks() {}

	/** {@link TrackBlock#use} 先问这里：管了 → 结果；不管（PASS）→ 照旧走加速度档。 */
	public static InteractionResult use(Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
		boolean sneak = player.isShiftKeyDown();
		if (sneak && (hit == null || hit.getDirection() != Direction.UP)) return InteractionResult.PASS;
		if (!level.isClientSide && VS2ReflectionHelper.isLiveMinecraftLevel(level) && level.getBlockEntity(pos) instanceof TrackBlockEntity t) {
			if (sneak) step(t, 1, player);
			else player.displayClientMessage(status(t), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
		Player player = event.getEntity();
		if (player == null || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || event.getFace() != Direction.UP) return;
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (level == null || pos == null || !(level.getBlockState(pos).getBlock() instanceof TrackBlock)) return;
		event.setCanceled(true);
		if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || level.isClientSide) return;
		if (VS2ReflectionHelper.isLiveMinecraftLevel(level) && level.getBlockEntity(pos) instanceof TrackBlockEntity t) step(t, -1, player);
	}

	/** 服务端：本格行程比例挪一档并回显（按住太快的那几下不挪也不刷屏）。 */
	private static void step(TrackBlockEntity t, int dir, Player player) {
		if (!t.stepGain(dir)) return;
		double g = t.hydroGain();
		String full = px(TrackPose.hydroMax(t.kind()) * Math.abs(g));
		Component mode = g > 0 ? Component.translatable("radaraddon.track.hydro.mode.up", full)
				: g < 0 ? Component.translatable("radaraddon.track.hydro.mode.down", full)
				: Component.translatable("radaraddon.track.hydro.mode.off");
		player.displayClientMessage(Component.translatable("radaraddon.track.hydro.gain", TrackHydro.gainText(g), mode), true);
	}

	/** 本格悬挂读数：行程比例、当前 / 目标升高 px（满行程）、顶面红石、本排悬挂样式（TR-6 F 扭杆独立 / 平衡肘）；端格加端轮偏移。 */
	private static Component status(TrackBlockEntity t) {
		Component line = Component.translatable("radaraddon.track.hydro.status", TrackHydro.gainText(t.hydroGain()), px(t.hydroNow()),
				px(t.hydroTarget()), px(TrackPose.hydroMax(t.kind())), t.hydroSignal(),
				Component.translatable(t.rowBogie() ? "radaraddon.track.bogie.style.1" : "radaraddon.track.bogie.style.0"));
		int type = t.cellType();
		if (type != TrackPose.FRONT_END && type != TrackPose.REAR_END) return line;
		return Component.translatable("radaraddon.track.hydro.status_end", line,
				Component.translatable(type == TrackPose.FRONT_END ? "radaraddon.track.idler" : "radaraddon.track.sprocket"), t.endDy(), t.endDz());
	}

	/** m → px，一位小数。 */
	private static String px(double m) {
		return String.format(Locale.ROOT, "%.1f", m * 16.0);
	}
}
