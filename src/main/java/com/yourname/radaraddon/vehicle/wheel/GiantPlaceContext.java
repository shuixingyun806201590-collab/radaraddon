package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * GT-1 R2 巨型部件的放置上下文（顶层类，{@link GiantPartItem#place}；GT-1 R3 起每次放置都用它）：根格换成 {@link GiantPlacement#root}（命中格 = 根格、
 * 根格可替换 → 原版直接放在它上面），水平朝向换成接着的那件的朝向（{@link GiantParts#placement} 按 {@link #getHorizontalDirection} 定 FACING）。
 */
public final class GiantPlaceContext extends BlockPlaceContext {
	private final Direction facing;

	public GiantPlaceContext(BlockPlaceContext ctx, GiantPlacement plan) {
		super(ctx.getLevel(), ctx.getPlayer(), ctx.getHand(), ctx.getItemInHand(),
				new BlockHitResult(Vec3.atCenterOf(plan.root), ctx.getClickedFace(), plan.root, false));
		this.facing = plan.facing;
	}

	@Override
	public Direction getHorizontalDirection() {
		return facing;
	}
}
