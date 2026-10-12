package com.yourname.radaraddon.island;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OP 自定义 AI 岛四类货物对应的真实物品（显示名 + SNBT）。
 * 不写入 TAOV SavedData；贸易中心卖出时替换原版贸易券。
 */
public final class IslandOutputOverrides extends SavedData {

	public static final String KEY = "radaraddon_island_outputs";
	public static final String MARKER = "radaraddon_island_stock";
	public static final int NAME_MAX = 80;
	public static final int SNBT_MAX = 8192;

	public static final String K_BM = "building_material";
	public static final String K_LUX = "luxury";
	public static final String K_MP = "mechanical_parts";
	public static final String K_SS = "ship_steel";

	private final Map<Long, Row> rows = new ConcurrentHashMap<>();

	public static final class Product {
		public String name = "";
		public String snbt = "";

		public boolean blank() {
			return (name == null || name.isBlank()) && (snbt == null || snbt.isBlank());
		}
	}

	public static final class Row {
		public final Product bm = new Product();
		public final Product lux = new Product();
		public final Product mp = new Product();
		public final Product ss = new Product();
	}

	public IslandOutputOverrides() {}

	public static IslandOutputOverrides get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(IslandOutputOverrides::load, IslandOutputOverrides::new, KEY);
	}

	public static void copyInto(ServerLevel sl, long key, AiIslandSnapshot snap) {
		if (sl == null || snap == null) return;
		Row row = get(sl).rows.get(key);
		if (row == null && snap.x != 0) {
			row = get(sl).rows.get(BlockPosKey(snap.x, snap.y, snap.z));
		}
		if (row == null) return;
		snap.outBmName = nz(row.bm.name);
		snap.outBmNbt = nz(row.bm.snbt);
		snap.outLuxName = nz(row.lux.name);
		snap.outLuxNbt = nz(row.lux.snbt);
		snap.outMpName = nz(row.mp.name);
		snap.outMpNbt = nz(row.mp.snbt);
		snap.outSsName = nz(row.ss.name);
		snap.outSsNbt = nz(row.ss.snbt);
	}

	public static void saveFrom(ServerLevel sl, long key, AiIslandSnapshot in, long posKey) {
		if (sl == null || in == null || key == 0L) return;
		IslandOutputOverrides store = get(sl);
		Row row = new Row();
		fill(row.bm, in.outBmName, in.outBmNbt);
		fill(row.lux, in.outLuxName, in.outLuxNbt);
		fill(row.mp, in.outMpName, in.outMpNbt);
		fill(row.ss, in.outSsName, in.outSsNbt);
		boolean empty = row.bm.blank() && row.lux.blank() && row.mp.blank() && row.ss.blank();
		if (empty) {
			store.rows.remove(key);
			if (posKey != 0L && posKey != key) store.rows.remove(posKey);
		} else {
			store.rows.put(key, row);
			if (posKey != 0L && posKey != key) store.rows.put(posKey, row);
		}
		store.setDirty();
	}

	public Product get(long key, String kind) {
		Row row = rows.get(key);
		if (row == null) return null;
		return switch (kind) {
			case K_BM -> row.bm;
			case K_LUX -> row.lux;
			case K_MP -> row.mp;
			case K_SS -> row.ss;
			default -> null;
		};
	}

	public static ItemStack stackFor(ServerLevel sl, long islandKey, long posKey, String kind) {
		if (sl == null || kind == null) return ItemStack.EMPTY;
		IslandOutputOverrides store = get(sl);
		Product p = store.get(islandKey, kind);
		if (p == null || p.blank()) p = store.get(posKey, kind);
		if (p == null || p.blank()) return ItemStack.EMPTY;
		ItemStack stack = parse(p.snbt, p.name);
		if (stack.isEmpty()) return ItemStack.EMPTY;
		stack.getOrCreateTag().putString(MARKER, kind);
		return stack;
	}

	public static ItemStack parse(String snbt, String displayName) {
		ItemStack stack = parseSnbt(snbt);
		if (stack.isEmpty()) return ItemStack.EMPTY;
		if (displayName != null && !displayName.isBlank()) {
			stack.setHoverName(Component.literal(clip(displayName.trim(), NAME_MAX)));
		}
		return stack;
	}

	private static ItemStack parseSnbt(String snbt) {
		if (snbt == null) return ItemStack.EMPTY;
		String raw = snbt.trim();
		if (raw.isEmpty()) return ItemStack.EMPTY;
		try {
			if (raw.startsWith("{")) {
				CompoundTag tag = TagParser.parseTag(clip(raw, SNBT_MAX));
				ItemStack stack = ItemStack.of(tag);
				return stack.isEmpty() ? ItemStack.EMPTY : stack;
			}
			ResourceLocation id = ResourceLocation.tryParse(raw);
			if (id == null) return ItemStack.EMPTY;
			Item item = ForgeRegistries.ITEMS.getValue(id);
			if (item == null) return ItemStack.EMPTY;
			return new ItemStack(item);
		} catch (Exception e) {
			return ItemStack.EMPTY;
		}
	}

	public static String kindOfStockItem(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return "";
		CompoundTag tag = stack.getTag();
		if (tag != null) {
			String m = tag.getString(MARKER);
			if (!m.isBlank()) return m;
		}
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
		if (id == null) return "";
		String path = id.getPath().toLowerCase(Locale.ROOT);
		if (path.contains("building_material_trade_stock")) return K_BM;
		if (path.contains("luxury_trade_stock")) return K_LUX;
		if (path.contains("mechanical_parts_trade_stock")) return K_MP;
		if (path.contains("ship_steel_trade_stock")) return K_SS;
		return "";
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (Map.Entry<Long, Row> e : rows.entrySet()) {
			CompoundTag row = new CompoundTag();
			row.putLong("K", e.getKey());
			writeProduct(row, "Bm", e.getValue().bm);
			writeProduct(row, "Lx", e.getValue().lux);
			writeProduct(row, "Mp", e.getValue().mp);
			writeProduct(row, "Ss", e.getValue().ss);
			list.add(row);
		}
		tag.put("Rows", list);
		return tag;
	}

	public static IslandOutputOverrides load(CompoundTag tag) {
		IslandOutputOverrides s = new IslandOutputOverrides();
		ListTag list = tag.getList("Rows", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag rowTag = list.getCompound(i);
			Row row = new Row();
			readProduct(rowTag, "Bm", row.bm);
			readProduct(rowTag, "Lx", row.lux);
			readProduct(rowTag, "Mp", row.mp);
			readProduct(rowTag, "Ss", row.ss);
			s.rows.put(rowTag.getLong("K"), row);
		}
		return s;
	}

	private static void fill(Product p, String name, String snbt) {
		p.name = clip(nz(name), NAME_MAX);
		p.snbt = clip(nz(snbt), SNBT_MAX);
	}

	private static void writeProduct(CompoundTag tag, String prefix, Product p) {
		if (p == null || p.blank()) return;
		tag.putString(prefix + "N", nz(p.name));
		tag.putString(prefix + "S", nz(p.snbt));
	}

	private static void readProduct(CompoundTag tag, String prefix, Product p) {
		p.name = tag.getString(prefix + "N");
		p.snbt = tag.getString(prefix + "S");
	}

	private static long BlockPosKey(int x, int y, int z) {
		return net.minecraft.core.BlockPos.asLong(x, y, z);
	}

	private static String nz(String v) {
		return v == null ? "" : v;
	}

	private static String clip(String v, int max) {
		if (v == null) return "";
		return v.length() <= max ? v : v.substring(0, max);
	}
}
