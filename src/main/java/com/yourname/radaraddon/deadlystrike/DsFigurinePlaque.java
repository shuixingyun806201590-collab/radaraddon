package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/**
 * 手办铭牌。写在方块实体上，背包读物品里的 BlockEntityTag。
 * 小船不掷也不占名额。同一玩家同一艘船只掷一次。
 */
public final class DsFigurinePlaque {

	public static final int NONE = 0;
	public static final int CHEST = 1;
	public static final int CHEQUE = 2;
	public static final int MINERAL = 3;
	public static final int RADIUS = 150;
	public static final int SPAN_MIN = 32;
	public static final int CELLS_MIN = 400;

	private DsFigurinePlaque() {}

	public static void write(DsFigurineBlockEntity be, CompoundTag tag) {
		if (be == null || tag == null || be.plaqueName == null || be.plaqueName.isEmpty()) {
			return;
		}
		CompoundTag fig = new CompoundTag();
		fig.putString("name", be.plaqueName);
		fig.putString("who", be.plaqueWho == null ? "" : be.plaqueWho);
		fig.putByte("rare", (byte) be.plaqueRare);
		fig.putByte("kind", (byte) be.plaqueKind);
		fig.putByte("mon", (byte) be.plaqueMon);
		fig.putByte("day", (byte) be.plaqueDay);
		tag.put("fig", fig);
	}

	public static void read(DsFigurineBlockEntity be, CompoundTag tag) {
		if (be == null) {
			return;
		}
		be.plaqueName = "";
		be.plaqueWho = "";
		be.plaqueRare = 0;
		be.plaqueKind = 0;
		be.plaqueMon = 0;
		be.plaqueDay = 0;
		if (tag == null || !tag.contains("fig")) {
			return;
		}
		CompoundTag fig = tag.getCompound("fig");
		be.plaqueName = fig.getString("name");
		be.plaqueWho = fig.getString("who");
		be.plaqueRare = fig.getByte("rare") & 255;
		be.plaqueKind = fig.getByte("kind") & 255;
		be.plaqueMon = fig.getByte("mon") & 255;
		be.plaqueDay = fig.getByte("day") & 255;
		if (be.plaqueRare < 0 || be.plaqueRare > 3) {
			be.plaqueRare = 0;
		}
		if (be.plaqueKind < 0 || be.plaqueKind > 3) {
			be.plaqueKind = 0;
		}
	}

	/** 拓印完成时写入。返回动作栏要接上的那一句。 */
	public static String stamp(DsFigurineBlockEntity be, ServerLevel world, ServerPlayer player) {
		if (be == null) {
			return "";
		}
		String shipName = "未命名";
		Object ship = null;
		if (world != null && be.sourceShip != 0L) {
			ship = VS2ReflectionHelper.getLoadedShipById(world, be.sourceShip);
			if (ship == null) {
				ship = VS2ReflectionHelper.getShipById(world, be.sourceShip);
			}
		}
		if (ship != null) {
			String slug = VS2ReflectionHelper.getShipSlug(ship);
			if (slug != null && !slug.isBlank() && !slug.equals(Long.toString(be.sourceShip))) {
				shipName = clip(slug, 48);
			}
		}
		be.plaqueName = shipName;
		be.plaqueWho = player == null ? "未知" : clip(player.getScoreboardName(), 32);
		be.plaqueRare = 0;
		be.plaqueKind = 0;
		java.time.LocalDate today = java.time.LocalDate.now();
		be.plaqueMon = today.getMonthValue();
		be.plaqueDay = today.getDayOfMonth();
		String note;
		if (plain(be)) {
			note = "。没有加成";
		} else if (player == null || world == null || world.getServer() == null) {
			note = "。没有加成";
		} else if (!DsFigurineClaims.get(world.getServer()).claim(player.getUUID(), be.sourceShip)) {
			note = "。这艘船你已经拓过，没有加成";
		} else {
			be.plaqueRare = 1 + world.getRandom().nextInt(3);
			be.plaqueKind = 1 + world.getRandom().nextInt(3);
			note = "。" + roman(be.plaqueRare) + " " + kindName(be.plaqueKind);
		}
		DsFigurineLuckyIndex.sync(be);
		// #region agent log
		DsNdjson.log("P", "DsFigurinePlaque.stamp", "roll",
				"{\"ship\":" + be.sourceShip + ",\"rare\":" + be.plaqueRare + ",\"kind\":" + be.plaqueKind
						+ ",\"span\":" + Math.max(be.spanX, Math.max(be.spanY, be.spanZ))
						+ ",\"cells\":" + be.count + "}");
		// #endregion
		return note;
	}

	public static boolean plain(DsFigurineBlockEntity be) {
		if (be == null || be.sourceShip == 0L || be.count <= 0) {
			return true;
		}
		int span = Math.max(be.spanX, Math.max(be.spanY, be.spanZ));
		return span < SPAN_MIN || be.count < CELLS_MIN;
	}

	/** 有铭牌时画成一栏，并返回 true。没有铭牌返回 false，调用方再补操作说明。 */
	public static boolean hover(ItemStack stack, List<Component> tooltip) {
		if (stack == null || tooltip == null) {
			return false;
		}
		CompoundTag root = stack.getTagElement("BlockEntityTag");
		if (root == null || !root.contains("fig")) {
			return false;
		}
		CompoundTag fig = root.getCompound("fig");
		int rare = fig.getByte("rare") & 255;
		int kind = fig.getByte("kind") & 255;
		ChatFormatting color = color(rare);
		String name = fig.getString("name");
		String who = fig.getString("who");
		if (name.isEmpty()) {
			name = "未命名";
		}
		if (who.isEmpty()) {
			who = "未知";
		}
		int sx = root.getInt("sx");
		int sy = root.getInt("sy");
		int sz = root.getInt("sz");
		tooltip.add(Component.literal("✦ " + name).withStyle(color, ChatFormatting.BOLD));
		row(tooltip, "拓印", who, color);
		row(tooltip, "尺寸", sx + " × " + sy + " × " + sz, color);
		int mon = fig.getByte("mon") & 255;
		int day = fig.getByte("day") & 255;
		if (mon >= 1 && mon <= 12 && day >= 1 && day <= 31) {
			row(tooltip, "日期", mon + "月" + day + "日", color);
		}
		boolean bonus = rare >= 1 && rare <= 3 && kind >= 1 && kind <= 3;
		row(tooltip, "加成", bonus ? roman(rare) + " · " + kindName(kind) : "无", bonus ? color : ChatFormatting.GRAY);
		tooltip.add(Component.literal("潜行右键转台 · 潜行滚轮缩放").withStyle(ChatFormatting.DARK_GRAY));
		return true;
	}

	private static void row(List<Component> tooltip, String label, String value, ChatFormatting valueColor) {
		tooltip.add(Component.literal("  " + label + "  ").withStyle(ChatFormatting.DARK_GRAY)
				.append(Component.literal(value).withStyle(valueColor)));
	}

	public static ItemStack item(BlockEntity be) {
		ItemStack stack = new ItemStack(RadarAddonMod.DS_FIGURINE_BLOCK.get());
		if (be instanceof DsFigurineBlockEntity fig) {
			stack.addTagElement("BlockEntityTag", fig.saveWithoutMetadata());
		}
		return stack;
	}

	public static int extraCount(int rare) {
		if (rare < 1) {
			return 0;
		}
		if (rare > 3) {
			rare = 3;
		}
		return rare * 2;
	}

	private static ChatFormatting color(int rare) {
		if (rare <= 0) {
			return ChatFormatting.GRAY;
		}
		if (rare == 1) {
			return ChatFormatting.WHITE;
		}
		if (rare == 2) {
			return ChatFormatting.GREEN;
		}
		return ChatFormatting.AQUA;
	}

	private static String roman(int rare) {
		if (rare == 1) {
			return "幸运儿 Ⅰ";
		}
		if (rare == 2) {
			return "幸运儿 Ⅱ";
		}
		if (rare == 3) {
			return "幸运儿 Ⅲ";
		}
		return "";
	}

	private static String kindName(int kind) {
		if (kind == CHEST) {
			return "沉船箱";
		}
		if (kind == CHEQUE) {
			return "绿宝石券";
		}
		if (kind == MINERAL) {
			return "矿物";
		}
		return "";
	}

	private static String clip(String text, int max) {
		if (text == null) {
			return "";
		}
		String s = text.replace('\n', ' ').replace('\r', ' ').trim();
		if (s.length() > max) {
			return s.substring(0, max);
		}
		return s;
	}
}
