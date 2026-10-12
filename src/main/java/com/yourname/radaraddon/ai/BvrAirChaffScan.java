package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.function.Consumer;

/** 扫同船箔条发射器。顶层 Consumer，勿写成 BE 内部 lambda。 */
public final class BvrAirChaffScan implements Consumer<BlockEntity> {

	private final List<BlockPos> out;

	public BvrAirChaffScan(List<BlockPos> out) {
		this.out = out;
	}

	public static void collect(ServerLevel sl, AABB yard, List<BlockPos> out) {
		if (sl == null || yard == null || out == null) return;
		out.clear();
		int minX = (int) Math.floor(yard.minX) - 1;
		int minY = (int) Math.floor(yard.minY) - 1;
		int minZ = (int) Math.floor(yard.minZ) - 1;
		int maxX = (int) Math.ceil(yard.maxX) + 1;
		int maxY = (int) Math.ceil(yard.maxY) + 1;
		int maxZ = (int) Math.ceil(yard.maxZ) + 1;
		ExistingBlockEntities.forEachBox(sl, minX, minY, minZ, maxX, maxY, maxZ, new BvrAirChaffScan(out));
	}

	@Override
	public void accept(BlockEntity be) {
		if (be == null || out == null) return;
		if (CountermeasureLauncherOps.isLauncher(be.getBlockState().getBlock())) {
			out.add(be.getBlockPos().immutable());
		}
	}
}
