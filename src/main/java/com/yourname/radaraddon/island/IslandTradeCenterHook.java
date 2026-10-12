package com.yourname.radaraddon.island;

import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.buildings.IndustryType;
import com.verr1.taov.util.TaovIslandUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.Optional;

/** 贸易中心货单：把四类贸易券换成 OP 填的 NBT 物品，并在成交时扣岛屿货物。 */
public final class IslandTradeCenterHook {

	private IslandTradeCenterHook() {}

	public static void patchOffers(BlockEntity be, List<HarborShopOffersV1> offers) {
		if (be == null || !(be.getLevel() instanceof ServerLevel sl) || offers == null || offers.isEmpty()) {
			return;
		}
		Optional<TaovIslandStatsData> islandOpt = TaovIslandUtils.getIslandAt(sl, be.getBlockPos());
		if (islandOpt.isEmpty()) return;
		TaovIslandStatsData island = islandOpt.get();
		long posKey = island.pos == null ? be.getBlockPos().asLong() : island.pos.asLong();
		long storeKey = posKey;
		boolean changed = false;
		for (HarborShopOffersV1 o : offers) {
			if (o == null || o.itemSold == null || o.itemSold.isEmpty()) continue;
			if (!o.isCharging) continue;
			if (o.itemSold.getTag() != null && o.itemSold.getTag().contains(IslandOutputOverrides.MARKER)) {
				continue;
			}
			String kind = IslandOutputOverrides.kindOfStockItem(o.itemSold);
			if (kind.isEmpty()) continue;
			ItemStack custom = IslandOutputOverrides.stackFor(sl, storeKey, posKey, kind);
			if (custom.isEmpty()) continue;
			custom.setCount(Math.max(1, o.itemSold.getCount()));
			o.itemSold = custom;
			changed = true;
		}
		if (changed) be.setChanged();
	}

	public static void afterSold(BlockEntity be, HarborShopOffersV1 offer, int tradeAmount) {
		if (be == null || offer == null || tradeAmount <= 0) return;
		if (!(be.getLevel() instanceof ServerLevel sl)) return;
		ItemStack sold = offer.itemSold;
		if (sold == null || sold.isEmpty() || sold.getTag() == null
				|| !sold.getTag().contains(IslandOutputOverrides.MARKER)) {
			return;
		}
		String kind = sold.getTag().getString(IslandOutputOverrides.MARKER);
		Optional<TaovIslandStatsData> islandOpt = TaovIslandUtils.getIslandAt(sl, be.getBlockPos());
		if (islandOpt.isEmpty()) return;
		TaovIslandStatsData island = islandOpt.get();
		IndustryType type = industry(kind);
		if (type == null || island.cargo == null) return;
		double have = type.getAmountInCargo(island);
		double take = Math.min(have, tradeAmount);
		if (take > 0) {
			type.produceOrConsume(island, -take);
			try {
				com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage.get(sl).setDirty();
			} catch (Throwable ignored) {}
		}
	}

	private static IndustryType industry(String kind) {
		return switch (kind) {
			case IslandOutputOverrides.K_BM -> IndustryType.BUILDING_MATERIAL;
			case IslandOutputOverrides.K_LUX -> IndustryType.LUXURY;
			case IslandOutputOverrides.K_MP -> IndustryType.MECHANICAL_PARTS;
			case IslandOutputOverrides.K_SS -> IndustryType.SHIP_STEEL;
			default -> null;
		};
	}
}
