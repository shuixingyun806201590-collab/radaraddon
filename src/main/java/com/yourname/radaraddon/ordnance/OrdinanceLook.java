package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.block.SensorDisplayWrench;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Function;

/**
 * 模块化弹段新旧外观。必须顶层类，禁止做成内部 record/内部类。
 */
public final class OrdinanceLook {

	public static final BooleanProperty LEGACY = BooleanProperty.create("legacy");

	private OrdinanceLook() {
	}

	public static boolean heldWrench(@Nullable Player player) {
		return SensorDisplayWrench.held(player);
	}

	public static InteractionResult toggle(BlockState state, UseOnContext ctx) {
		if (state == null || ctx == null || !state.hasProperty(LEGACY)) {
			return InteractionResult.PASS;
		}
		Level level = ctx.getLevel();
		BlockPos pos = ctx.getClickedPos();
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		BlockState next = state.cycle(LEGACY);
		level.setBlock(pos, next, 3);
		Player player = ctx.getPlayer();
		if (player != null) {
			player.displayClientMessage(Component.translatable(next.getValue(LEGACY)
					? "block.radaraddon.ordinance_look.legacy"
					: "block.radaraddon.ordinance_look.modern"), true);
		}
		return InteractionResult.SUCCESS;
	}

	public static BlockState copyFrom(BlockState from, BlockState to) {
		if (from == null || to == null || !from.hasProperty(LEGACY) || !to.hasProperty(LEGACY)) {
			return to;
		}
		return to.setValue(LEGACY, from.getValue(LEGACY));
	}

	public static BlockState apply(BlockState state, boolean legacy) {
		if (state == null || !state.hasProperty(LEGACY)) {
			return state;
		}
		return state.setValue(LEGACY, legacy);
	}

	public static int maskFromStates(@Nullable Function<BlockPos, BlockState> at, @Nullable List<BlockPos> fromTail) {
		if (at == null || fromTail == null || fromTail.isEmpty()) {
			return 0;
		}
		int mask = 0;
		int n = Math.min(fromTail.size(), 16);
		for (int i = 0; i < n; i++) {
			BlockState st = at.apply(fromTail.get(i));
			if (st != null && st.hasProperty(LEGACY) && Boolean.TRUE.equals(st.getValue(LEGACY))) {
				mask |= 1 << i;
			}
		}
		return mask;
	}
}
