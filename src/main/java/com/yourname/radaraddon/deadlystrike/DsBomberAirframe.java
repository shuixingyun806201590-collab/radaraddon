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
		return bombNamed(raw) || agmNamed(raw) || torpedoNamed(raw) || mineNamed(raw) || armNamed(raw)
				|| jdamNamed(raw);
	}

	public static boolean agmNamed(String raw) {
		if (raw == null || raw.isBlank() || torpedoNamed(raw) || mineNamed(raw) || armNamed(raw)
				|| jdamNamed(raw)) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("il-28agm") || s.contains("il28agm") || s.contains("il_28agm")
				|| s.contains("il-28-agm") || s.contains("il28-agm");
	}

	public static boolean torpedoNamed(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("il-28torpedo") || s.contains("il28torpedo") || s.contains("il_28torpedo")
				|| s.contains("il-28-torpedo") || s.contains("il28-torpedo");
	}

	public static boolean mineNamed(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("il-28mine") || s.contains("il28mine") || s.contains("il_28mine")
				|| s.contains("il-28-mine") || s.contains("il28-mine");
	}

	public static boolean armNamed(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("il-28arm") || s.contains("il28arm") || s.contains("il_28arm")
				|| s.contains("il-28-arm") || s.contains("il28-arm")
				|| s.contains("il-28kh58") || s.contains("il28kh58");
	}

	public static boolean jdamNamed(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("il-28jdam") || s.contains("il28jdam") || s.contains("il_28jdam")
				|| s.contains("il-28-jdam") || s.contains("il28-jdam")
				|| s.contains("il-28pgm") || s.contains("il28pgm");
	}

	public static boolean bombNamed(String raw) {
		if (raw == null || raw.isBlank() || agmNamed(raw) || torpedoNamed(raw)
				|| mineNamed(raw) || armNamed(raw) || jdamNamed(raw)) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("ye28") || s.contains("il-28bomb") || s.contains("il28bomb")
				|| s.contains("il_28bomb") || s.contains("il28") || s.contains("il-28")
				|| s.contains("il_28") || s.contains("bomber") || s.contains("beagle");
	}

	public static boolean around(Level level, BlockPos pos) {
		return aroundKind(level, pos, 0);
	}

	public static boolean aroundAgm(Level level, BlockPos pos) {
		return aroundKind(level, pos, 1);
	}

	public static boolean aroundTorpedo(Level level, BlockPos pos) {
		return aroundKind(level, pos, 2);
	}

	public static boolean aroundMine(Level level, BlockPos pos) {
		return aroundKind(level, pos, 3);
	}

	public static boolean aroundArm(Level level, BlockPos pos) {
		return aroundKind(level, pos, 4);
	}

	public static boolean aroundJdam(Level level, BlockPos pos) {
		return aroundKind(level, pos, 5);
	}

	private static boolean aroundKind(Level level, BlockPos pos, int mode) {
		if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipManagingPos(level, pos);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		}
		String slug = VS2ReflectionHelper.getShipSlug(ship);
		if (modeHit(slug, mode)) {
			return true;
		}
		boolean[] hit = {false};
		ExistingBlockEntities.forEach(level, pos, 48, 32, 48, be -> {
			if (!hit[0] && schematicNamed(be, mode)) {
				hit[0] = true;
			}
		});
		return hit[0];
	}

	private static boolean modeHit(String raw, int mode) {
		if (mode == 5) {
			return jdamNamed(raw);
		}
		if (mode == 4) {
			return armNamed(raw);
		}
		if (mode == 3) {
			return mineNamed(raw);
		}
		if (mode == 2) {
			return torpedoNamed(raw);
		}
		if (mode == 1) {
			return agmNamed(raw);
		}
		return bombNamed(raw);
	}

	private static boolean schematicNamed(BlockEntity be, int mode) {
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
			return namedIn(tag, 0, mode);
		} catch (Throwable ignored) {
			return modeHit(path, mode) || modeHit(cn, mode);
		}
	}

	private static boolean namedIn(Tag tag, int depth, int mode) {
		if (tag == null || depth > 5) {
			return false;
		}
		byte type = tag.getId();
		if (type == Tag.TAG_STRING) {
			return modeHit(tag.getAsString(), mode);
		}
		if (type == Tag.TAG_COMPOUND) {
			CompoundTag c = (CompoundTag) tag;
			for (String key : c.getAllKeys()) {
				if (modeHit(key, mode) || namedIn(c.get(key), depth + 1, mode)) {
					return true;
				}
			}
			return false;
		}
		if (type == Tag.TAG_LIST) {
			ListTag list = (ListTag) tag;
			int n = Math.min(list.size(), 24);
			for (int i = 0; i < n; i++) {
				if (namedIn(list.get(i), depth + 1, mode)) {
					return true;
				}
			}
		}
		return false;
	}
}
