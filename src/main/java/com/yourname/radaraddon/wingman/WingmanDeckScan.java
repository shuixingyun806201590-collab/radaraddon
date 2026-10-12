package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 站旁挂架上的胶粘机体（甲板）。只扫已有挂架 BE，禁止 {@code getBlockEntity}。
 */
public final class WingmanDeckScan {

	public static final int RANGE = 24;

	private WingmanDeckScan() {}

	public static List<LoyalWingmanScanResult> near(@Nullable ServerLevel sl, @Nullable BlockPos station) {
		List<LoyalWingmanScanResult> out = new ArrayList<>();
		if (sl == null || station == null) return out;
		ExistingBlockEntities.forEach(sl, station, RANGE, RANGE, RANGE, be -> {
			if (!(be instanceof LoyalWingmanRackBlockEntity)) return;
			BlockPos rack = be.getBlockPos();
			if (rack.distSqr(station) > (double) RANGE * RANGE) return;
			BlockState st = be.getBlockState();
			if (!(st.getBlock() instanceof LoyalWingmanRackBlock)) return;
			Direction facing = st.getValue(LoyalWingmanRackBlock.FACING);
			LoyalWingmanScanResult scan;
			try {
				scan = LoyalWingmanGlueScan.scan(sl, rack, facing);
			} catch (Throwable t) {
				return;
			}
			if (scan != null && scan.ok()) out.add(scan);
		});
		return out;
	}

	public static List<BlockPos> clusterBlocks(@Nullable ServerLevel sl, @Nullable BlockPos station) {
		Set<BlockPos> unique = new LinkedHashSet<>();
		for (LoyalWingmanScanResult scan : near(sl, station)) {
			if (scan.blocks == null) continue;
			for (BlockPos p : scan.blocks) {
				if (p != null) unique.add(p.immutable());
			}
		}
		return new ArrayList<>(unique);
	}

	public static Vec3 centerOf(LoyalWingmanScanResult scan) {
		if (scan == null || scan.blocks == null || scan.blocks.isEmpty()) return Vec3.ZERO;
		return LoyalWingmanGlueScan.clusterCenter(scan.blocks);
	}
}
