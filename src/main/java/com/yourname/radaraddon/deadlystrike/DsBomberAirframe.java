package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;

/**
 * 伊尔-28 轰炸机 / AGM 变体识别。顶层类，禁止做成内部类型。
 */
public final class DsBomberAirframe {

	private DsBomberAirframe() {
	}

	public static boolean named(String raw) {
		return bombNamed(raw) || agmNamed(raw);
	}

	public static boolean agmNamed(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("il-28agm") || s.contains("il28agm") || s.contains("il_28agm")
				|| s.contains("il-28-agm") || s.contains("il28-agm");
	}

	public static boolean bombNamed(String raw) {
		if (raw == null || raw.isBlank() || agmNamed(raw)) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("ye28") || s.contains("il-28bomb") || s.contains("il28bomb")
				|| s.contains("il_28bomb") || s.contains("il28") || s.contains("il-28")
				|| s.contains("il_28") || s.contains("bomber") || s.contains("beagle");
	}

	public static boolean around(Level level, BlockPos pos) {
		return aroundKind(level, pos, false);
	}

	public static boolean aroundAgm(Level level, BlockPos pos) {
		return aroundKind(level, pos, true);
	}

	private static boolean aroundKind(Level level, BlockPos pos, boolean agm) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipManagingPos(level, pos);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		}
		String slug = VS2ReflectionHelper.getShipSlug(ship);
		if (agm ? agmNamed(slug) : bombNamed(slug)) {
			return true;
		}
		boolean[] hit = {false};
		ExistingBlockEntities.forEach(level, pos, 48, 32, 48, be -> {
			if (!hit[0] && schematicNamed(be, agm)) {
				hit[0] = true;
			}
		});
		return hit[0];
	}

	private static boolean schematicNamed(BlockEntity be, boolean agm) {
		if (be == null) {
			return false;
		}
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
		String path = id == null ? "" : id.getPath();
		String cn = be.getClass().getName();
		boolean schematic = path.contains("schematic")
				|| cn.contains("AiSchematic") || cn.contains("AISchematic")
				|| cn.contains("ai_schematic") || cn.contains(".schematic");
		if (!schematic) {
			return false;
		}
		try {
			CompoundTag tag = be.saveWithoutMetadata();
			return namedIn(tag, 0, agm);
		} catch (Throwable ignored) {
			return agm ? agmNamed(path) || agmNamed(cn) : bombNamed(path) || bombNamed(cn);
		}
	}

	private static boolean namedIn(Tag tag, int depth, boolean agm) {
		if (tag == null || depth > 5) {
			return false;
		}
		byte type = tag.getId();
		if (type == Tag.TAG_STRING) {
			return agm ? agmNamed(tag.getAsString()) : bombNamed(tag.getAsString());
		}
		if (type == Tag.TAG_COMPOUND) {
			CompoundTag c = (CompoundTag) tag;
			for (String key : c.getAllKeys()) {
				if ((agm ? agmNamed(key) : bombNamed(key)) || namedIn(c.get(key), depth + 1, agm)) {
					return true;
				}
			}
			return false;
		}
		if (type == Tag.TAG_LIST) {
			ListTag list = (ListTag) tag;
			int n = Math.min(list.size(), 24);
			for (int i = 0; i < n; i++) {
				if (namedIn(list.get(i), depth + 1, agm)) {
					return true;
				}
			}
		}
		return false;
	}
}
