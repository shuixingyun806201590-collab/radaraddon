package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 直升机机体：蓝图名 rseji / 旋翼块。顶层类，禁止内部类型。
 */
public final class DsHeliAirframe {

	private static final int TTL = 40;
	private static final ConcurrentHashMap<Long, Boolean> HIT = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Boolean> HIT_AGM = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> AT = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> AT_AGM = new ConcurrentHashMap<>();

	private DsHeliAirframe() {
	}

	public static boolean named(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("rseji") || s.contains("rseaji") || s.contains("rsagm")
				|| s.contains("helicopter") || s.contains("heli_rotor")
				|| s.contains("heli-rotor");
	}

	public static boolean namedAgm(String raw) {
		if (!named(raw)) {
			return false;
		}
		String s = raw.toLowerCase(Locale.ROOT);
		return s.contains("agm") || s.contains("laser") || s.contains("rsagm");
	}

	public static boolean around(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel sl) || pos == null
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipManagingPos(sl, pos);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		}
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id != 0L) {
			long now = sl.getGameTime();
			Long at = AT.get(id);
			Boolean cached = HIT.get(id);
			if (cached != null && at != null && now - at < TTL) {
				return cached;
			}
			boolean found = scan(sl, pos, ship);
			HIT.put(id, found);
			AT.put(id, now);
			return found;
		}
		return scan(sl, pos, ship);
	}

	public static boolean aroundAgm(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel sl) || pos == null
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getLoadedShipManagingPos(sl, pos);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		}
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id != 0L) {
			long now = sl.getGameTime();
			Long at = AT_AGM.get(id);
			Boolean cached = HIT_AGM.get(id);
			if (cached != null && at != null && now - at < TTL) {
				return cached;
			}
			boolean found = scanAgm(sl, pos, ship);
			HIT_AGM.put(id, found);
			AT_AGM.put(id, now);
			return found;
		}
		return scanAgm(sl, pos, ship);
	}

	private static boolean scanAgm(ServerLevel sl, BlockPos pos, Object ship) {
		String slug = VS2ReflectionHelper.getShipSlug(ship);
		if (namedAgm(slug)) {
			return true;
		}
		boolean[] hit = {false};
		ExistingBlockEntities.forEach(sl, pos, 40, 32, 40, be -> {
			if (hit[0] || be == null) {
				return;
			}
			if (schematicNamedAgm(be)) {
				hit[0] = true;
			}
		});
		return hit[0];
	}

	private static boolean schematicNamedAgm(BlockEntity be) {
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
			return namedAgm(path) || namedAgm(cn);
		}
		try {
			return namedAgmIn(be.saveWithoutMetadata(), 0);
		} catch (Throwable ignored) {
			return namedAgm(path) || namedAgm(cn);
		}
	}

	private static boolean namedAgmIn(Tag tag, int depth) {
		if (tag == null || depth > 5) {
			return false;
		}
		byte type = tag.getId();
		if (type == Tag.TAG_STRING) {
			return namedAgm(tag.getAsString());
		}
		if (type == Tag.TAG_COMPOUND) {
			CompoundTag c = (CompoundTag) tag;
			for (String key : c.getAllKeys()) {
				if (namedAgm(key) || namedAgmIn(c.get(key), depth + 1)) {
					return true;
				}
			}
			return false;
		}
		if (type == Tag.TAG_LIST) {
			ListTag list = (ListTag) tag;
			int n = Math.min(list.size(), 24);
			for (int i = 0; i < n; i++) {
				if (namedAgmIn(list.get(i), depth + 1)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean scan(ServerLevel sl, BlockPos pos, Object ship) {
		String slug = VS2ReflectionHelper.getShipSlug(ship);
		if (named(slug)) {
			return true;
		}
		boolean[] hit = {false};
		ExistingBlockEntities.forEach(sl, pos, 40, 32, 40, be -> {
			if (hit[0] || be == null) {
				return;
			}
			if (be instanceof HeliRotorBlockEntity) {
				hit[0] = true;
				return;
			}
			ResourceLocation id = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
			if (id != null && "radaraddon".equals(id.getNamespace())
					&& id.getPath().contains("heli_rotor")) {
				hit[0] = true;
				return;
			}
			if (schematicNamed(be)) {
				hit[0] = true;
			}
		});
		return hit[0];
	}

	private static boolean schematicNamed(BlockEntity be) {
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
			return namedIn(be.saveWithoutMetadata(), 0);
		} catch (Throwable ignored) {
			return named(path) || named(cn);
		}
	}

	private static boolean namedIn(Tag tag, int depth) {
		if (tag == null || depth > 5) {
			return false;
		}
		byte type = tag.getId();
		if (type == Tag.TAG_STRING) {
			return named(tag.getAsString());
		}
		if (type == Tag.TAG_COMPOUND) {
			CompoundTag c = (CompoundTag) tag;
			for (String key : c.getAllKeys()) {
				if (named(key) || namedIn(c.get(key), depth + 1)) {
					return true;
				}
			}
			return false;
		}
		if (type == Tag.TAG_LIST) {
			ListTag list = (ListTag) tag;
			int n = Math.min(list.size(), 24);
			for (int i = 0; i < n; i++) {
				if (namedIn(list.get(i), depth + 1)) {
					return true;
				}
			}
		}
		return false;
	}
}
