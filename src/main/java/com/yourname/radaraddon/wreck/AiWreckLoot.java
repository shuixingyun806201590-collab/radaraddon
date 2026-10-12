package com.yourname.radaraddon.wreck;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.deadlystrike.DsFigurineLuckyAura;
import com.yourname.radaraddon.deadlystrike.DsFigurinePlaque;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** 残骸奖励箱开出来的东西。模组没装的物品跳过。 */
public final class AiWreckLoot {

	private static final ResourceLocation CHEQUE_ID = new ResourceLocation("taov_core", "emerald_cheque");
	private static final ResourceLocation FISH_ID = new ResourceLocation("casualness_delight", "bowl_of_paper_wrapped_fish");
	private static final ResourceLocation ADMIRAL_ID = new ResourceLocation("taov_core", "admiral_box");
	private static final ResourceLocation SLATE_ID = new ResourceLocation("taov_core", "slateburg_box");
	private static final String ADMIRAL_TABLE = "taov_core:chests/box/admirals";
	private static final String SLATE_TABLE = "radaraddon:chests/slateburg_box";

	private static List<Item> junkItems;
	private static List<Item> discItems;
	private static List<Item> mineralItems;
	private static List<Item> munitionItems;
	private static boolean ready;

	private AiWreckLoot() {}

	public static void drop(ServerLevel level, BlockPos pos, AiWreckSite site, boolean inside, Player player) {
		ensure();
		RandomSource r = level.getRandom();
		int chest = DsFigurineLuckyAura.level(player, DsFigurinePlaque.CHEST);
		int junkAt = Math.max(20, 70 - chest * 8);
		int munAt = Math.max(junkAt + 8, 92 - chest * 4);
		int rolls = 5 + r.nextInt(4);
		for (int i = 0; i < rolls; i++) {
			int w = r.nextInt(100);
			ItemStack stack = w < junkAt ? junk(r) : (w < munAt ? munition(r) : cheque(r));
			if (stack != null && !stack.isEmpty()) {
				Block.popResource(level, pos, stack);
			}
		}
		boolean rare = inside || site.inside.isEmpty();
		if (rare && site.admiralLeft > 0) {
			ItemStack box = packet(ADMIRAL_ID, ADMIRAL_TABLE);
			if (box != null) {
				Block.popResource(level, pos, box);
				site.admiralLeft--;
			}
		}
		if (rare && site.slateburgLeft > 0) {
			ItemStack box = packet(SLATE_ID, SLATE_TABLE);
			if (box != null) {
				Block.popResource(level, pos, box);
				site.slateburgLeft--;
			}
		}
	}

	private static ItemStack junk(RandomSource r) {
		int kind = r.nextInt(5);
		if (kind == 0 && discItems != null && !discItems.isEmpty()) {
			return new ItemStack(discItems.get(r.nextInt(discItems.size())));
		}
		if (kind == 1 && mineralItems != null && !mineralItems.isEmpty()) {
			return new ItemStack(mineralItems.get(r.nextInt(mineralItems.size())), 1 + r.nextInt(6));
		}
		if (junkItems == null || junkItems.isEmpty()) return ItemStack.EMPTY;
		Item item = junkItems.get(r.nextInt(junkItems.size()));
		int count = item.getFoodProperties() != null ? 1 + r.nextInt(4) : 2 + r.nextInt(7);
		return new ItemStack(item, count);
	}

	private static ItemStack munition(RandomSource r) {
		if (munitionItems == null || munitionItems.isEmpty()) return junk(r);
		Item item = munitionItems.get(r.nextInt(munitionItems.size()));
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
		String path = id == null ? "" : id.getPath();
		boolean part = path.contains("barrel") || path.contains("breech") || path.contains("chamber");
		int count = part ? 1 : 2 + r.nextInt(5);
		return new ItemStack(item, count);
	}

	private static ItemStack cheque(RandomSource r) {
		return chequeStack(1 + r.nextInt(3));
	}

	public static ItemStack chequeStack(int count) {
		if (count < 1) return ItemStack.EMPTY;
		Item item = ForgeRegistries.ITEMS.getValue(CHEQUE_ID);
		if (item == null || item == Items.AIR) return ItemStack.EMPTY;
		return new ItemStack(item, Math.min(64, count));
	}

	public static ItemStack mineralStack(RandomSource r, int count) {
		ensure();
		if (count < 1 || r == null || mineralItems == null || mineralItems.isEmpty()) return ItemStack.EMPTY;
		return new ItemStack(mineralItems.get(r.nextInt(mineralItems.size())), Math.min(64, count));
	}

	/** 右键前补上战利品表。原版箱子认物品 NBT 里的 LootTable，没有就点了没反应。 */
	public static void stamp(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return;
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
		if (id == null || !"taov_core".equals(id.getNamespace())) return;
		String table = "admiral_box".equals(id.getPath()) ? ADMIRAL_TABLE
				: ("slateburg_box".equals(id.getPath()) ? SLATE_TABLE : null);
		if (table == null) return;
		CompoundTag tag = stack.getOrCreateTag();
		if (table.equals(tag.getString("LootTable"))) return;
		tag.putString("LootTable", table);
	}

	private static ItemStack packet(ResourceLocation itemId, String lootTable) {
		Item item = ForgeRegistries.ITEMS.getValue(itemId);
		if (item == null || item == Items.AIR) return null;
		ItemStack stack = new ItemStack(item);
		CompoundTag tag = new CompoundTag();
		tag.putString("LootTable", lootTable);
		stack.setTag(tag);
		return stack;
	}

	private static void ensure() {
		if (ready) return;
		ready = true;
		junkItems = new ArrayList<>();
		discItems = new ArrayList<>();
		mineralItems = new ArrayList<>();
		munitionItems = new ArrayList<>();
		addJunk("minecraft", "wheat", "carrot", "potato", "beetroot", "melon_slice", "pumpkin",
				"sweet_berries", "spider_eye", "string", "rotten_flesh", "cobweb", "bread", "bone");
		addItem(junkItems, FISH_ID);
		addMinerals("minecraft", "iron_ingot", "raw_iron", "iron_ore", "redstone", "diamond", "coal",
				"gold_ingot", "copper_ingot", "lapis_lazuli", "emerald");
		addMinerals("create", "crushed_raw_iron", "crushed_raw_gold", "crushed_raw_copper", "crushed_raw_zinc",
				"raw_zinc", "zinc_ingot", "brass_ingot", "andesite_alloy");
		for (Item item : ForgeRegistries.ITEMS) {
			ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
			if (id == null) continue;
			String ns = id.getNamespace();
			String path = id.getPath();
			if ("minecraft".equals(ns) && path.startsWith("music_disc_")) {
				discItems.add(item);
				continue;
			}
			if ("farmersdelight".equals(ns) && junkItems.size() < 80) {
				if (item.getFoodProperties() != null || path.contains("cabbage") || path.contains("tomato")
						|| path.contains("onion") || path.contains("rice") || path.contains("crop")
						|| path.endsWith("_seeds")) {
					junkItems.add(item);
				}
				continue;
			}
			if (isMunition(ns, path)) munitionItems.add(item);
		}
	}

	private static boolean isMunition(String ns, String path) {
		if (!"createbigcannons".equals(ns) && !"cbcmoreshells".equals(ns)) return false;
		if (path.contains("incomplete") || path.contains("partial") || path.contains("mould")
				|| path.contains("mold") || path.contains("sheet") || path.endsWith("_projectile")
				|| path.startsWith("empty_")) {
			return false;
		}
		return path.contains("shell") || path.contains("shot") || path.contains("cartridge")
				|| path.contains("barrel") || path.contains("breech") || path.contains("chamber");
	}

	private static void addJunk(String ns, String... paths) {
		for (String path : paths) addItem(junkItems, new ResourceLocation(ns, path));
	}

	private static void addMinerals(String ns, String... paths) {
		for (String path : paths) addItem(mineralItems, new ResourceLocation(ns, path));
	}

	private static void addItem(List<Item> into, ResourceLocation id) {
		Item item = ForgeRegistries.ITEMS.getValue(id);
		if (item != null && item != Items.AIR) into.add(item);
	}
}
