package com.yourname.radaraddon.wingman;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 强力胶连通扫描结果。顶层类，禁止做成挂架 BE 内部 record。
 */
public final class LoyalWingmanScanResult {
	public final List<BlockPos> blocks;
	public final List<AABB> glueBoxes;
	public final BlockPos origin;
	@Nullable
	public final String error;

	private LoyalWingmanScanResult(List<BlockPos> blocks, List<AABB> glueBoxes, BlockPos origin, @Nullable String error) {
		this.blocks = blocks;
		this.glueBoxes = glueBoxes;
		this.origin = origin;
		this.error = error;
	}

	public static LoyalWingmanScanResult fail(String error) {
		return new LoyalWingmanScanResult(List.of(), List.of(), BlockPos.ZERO, error);
	}

	public static LoyalWingmanScanResult ok(List<BlockPos> blocks, List<AABB> glueBoxes, BlockPos origin) {
		return new LoyalWingmanScanResult(List.copyOf(blocks), List.copyOf(glueBoxes), origin.immutable(), null);
	}

	public boolean ok() {
		return error == null && !blocks.isEmpty();
	}
}
