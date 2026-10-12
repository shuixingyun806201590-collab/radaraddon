package com.yourname.radaraddon.island;

import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.MinerBuildingData;
import com.verr1.taov.util.TaovTradeUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * OP 矿山产物：详情显示名走 extra NBT；金库 key 用产物物品 id；提取时套 SNBT。
 */
public final class IslandMineHook {

	private static final ThreadLocal<BuildingData> CURRENT = new ThreadLocal<>();

	private IslandMineHook() {}

	public static void rememberBoost(BuildingData building) {
		if (building instanceof MinerBuildingData) {
			CURRENT.set(building);
		} else {
			CURRENT.remove();
		}
	}

	/** Mixin 织进 taov_core 后不能硬引用本类，走反射时用 Object 签名。 */
	public static void rememberBoostObj(Object building) {
		try {
			if (building instanceof BuildingData b) rememberBoost(b);
		} catch (Throwable ignored) {}
	}

	public static String consumeVaultKeyObj(String fallback) {
		try {
			return consumeVaultKey(fallback);
		} catch (Throwable ignored) {
			return null;
		}
	}

	public static String displayNameObj(Object building) {
		try {
			return building instanceof BuildingData b ? displayName(b) : "";
		} catch (Throwable ignored) {
			return "";
		}
	}

	public static List<ItemStack> stacksObj(Object level, String registryName, int count) {
		try {
			ServerLevel sl = level instanceof ServerLevel s ? s : null;
			return stacks(sl, registryName, count);
		} catch (Throwable ignored) {
			return TaovTradeUtils.registryNameToStacks(registryName, count);
		}
	}

	/** {@code MinerResourceType.getMine()} — consume the building remembered from boost. */
	public static String consumeVaultKey(String fallback) {
		BuildingData b = CURRENT.get();
		CURRENT.remove();
		if (!(b instanceof MinerBuildingData miner)) return null;
		String key = vaultKey(miner, fallback);
		return key == null || key.isBlank() || key.equals(fallback) ? null : key;
	}

	public static String vaultKey(MinerBuildingData miner, String fallback) {
		if (!(miner instanceof IMinerProductOverride o) || !o.radaraddon$hasMineOverride()) {
			return fallback;
		}
		ItemStack st = IslandOutputOverrides.parse(o.radaraddon$mineNbt(), o.radaraddon$mineName());
		if (st.isEmpty()) return fallback;
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(st.getItem());
		return id == null ? fallback : id.toString();
	}

	public static String displayName(BuildingData building) {
		if (!(building instanceof IMinerProductOverride o)) return "";
		String n = o.radaraddon$mineName();
		return n == null ? "" : n.trim();
	}

	public static List<ItemStack> stacks(ServerLevel sl, String registryName, int count) {
		IslandOutputOverrides.Product p = findProduct(sl, registryName);
		ItemStack proto = p == null ? ItemStack.EMPTY : IslandOutputOverrides.parse(p.snbt, p.name);
		if (proto.isEmpty()) {
			return TaovTradeUtils.registryNameToStacks(registryName, count);
		}
		List<ItemStack> out = new ArrayList<>();
		int left = Math.max(0, count);
		int max = Math.max(1, proto.getMaxStackSize());
		while (left > 0) {
			ItemStack s = proto.copy();
			int n = Math.min(left, max);
			s.setCount(n);
			out.add(s);
			left -= n;
		}
		return out;
	}

	private static IslandOutputOverrides.Product findProduct(ServerLevel sl, String registryName) {
		if (sl == null || registryName == null || registryName.isBlank()) return null;
		try {
			TaovIslandStatsStorage store = TaovIslandStatsStorage.get(sl);
			if (store == null || store.getMap() == null) return null;
			for (TaovIslandStatsData island : store.getMap().values()) {
				if (island == null || island.buildings == null) continue;
				for (BuildingData b : island.buildings.values()) {
					if (!(b instanceof MinerBuildingData miner)) continue;
					if (!(miner instanceof IMinerProductOverride o) || !o.radaraddon$hasMineOverride()) continue;
					IslandOutputOverrides.Product p = new IslandOutputOverrides.Product();
					p.name = o.radaraddon$mineName();
					p.snbt = o.radaraddon$mineNbt();
					ItemStack st = IslandOutputOverrides.parse(p.snbt, p.name);
					if (!st.isEmpty()) {
						ResourceLocation id = ForgeRegistries.ITEMS.getKey(st.getItem());
						if (id != null && registryName.equals(id.toString())) return p;
					} else if (miner.resourceType != null && registryName.equals(miner.resourceType.getMine())) {
						return p;
					}
				}
			}
		} catch (Throwable ignored) {}
		return null;
	}
}
