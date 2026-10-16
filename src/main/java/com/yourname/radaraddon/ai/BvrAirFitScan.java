package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.FighterAirBrainBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Consumer;

/** 扫同船 BVR 脑 / 空空挂架 / 跟踪雷达。顶层 Consumer，勿写成内部类。 */
public final class BvrAirFitScan implements Consumer<BlockEntity> {

	public boolean brain;
	public boolean gear;

	public static BvrAirFitScan scan(ServerLevel sl, BlockPos origin) {
		BvrAirFitScan scan = new BvrAirFitScan();
		if (sl == null || origin == null) return scan;
		ExistingBlockEntities.forEach(sl, origin, 32, 24, 32, scan);
		return scan;
	}

	@Override
	public void accept(BlockEntity be) {
		if (be == null) return;
		if (be instanceof BvrAirBrainBlockEntity || be instanceof FighterAirBrainBlockEntity) {
			brain = true;
			return;
		}
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
		if (id == null || !"radaraddon".equals(id.getNamespace())) return;
		String p = id.getPath();
		if (p.contains("far_missile") || p.contains("close_missile")
				// Named AAM racks (fleet catalog): aim54c_rack / aim260a_rack / r37m_rack
				|| "aim54c_rack".equals(p) || "aim260a_rack".equals(p) || "r37m_rack".equals(p)
				|| p.contains("farmissile") || p.contains("closemissile")
				|| "tracking_radar".equals(p) || p.contains("aesa")
				|| p.contains("heli_rotor")) {
			gear = true;
		}
	}
}
