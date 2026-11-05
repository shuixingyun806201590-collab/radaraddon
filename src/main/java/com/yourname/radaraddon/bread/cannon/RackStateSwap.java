package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 换挂架方块（空架↔满架）时带上旧方块实体数据（频道、坐标模式/锁定模式、target_x/y/z 等 ForgeData 及库存）。
 * 与旧的 RackreloadProcedure / *goProcedure 写法一致：存全量 → 标记旧 BE 移除（避免 onRemove 掉落库存）→ 换方块 → 读回。
 */
public final class RackStateSwap {

	private RackStateSwap() {}

	public static void setKeepingData(LevelAccessor world, BlockPos pos, BlockState next) {
        if (world.getBlockState(pos).getBlock() == next.getBlock()) {
            world.setBlock(pos, next, 3);
            return; // Same-block ammo changes retain the live BE; never mark it removed.
        }
		BlockEntity old = world.getBlockEntity(pos);
		CompoundTag saved = null;
		if (old != null) {
			saved = old.saveWithFullMetadata();
			old.setRemoved();
		}
		world.setBlock(pos, next, 3);
		if (saved == null) {
			return;
		}
		BlockEntity fresh = world.getBlockEntity(pos);
		if (fresh == null) {
			return;
		}
		try {
			fresh.load(saved);
			fresh.setChanged();
		} catch (RuntimeException e) {
			MianbaosModernwarfareMod.LOGGER.warn("rack swap at {} could not restore block entity data", pos, e);
		}
	}
}
