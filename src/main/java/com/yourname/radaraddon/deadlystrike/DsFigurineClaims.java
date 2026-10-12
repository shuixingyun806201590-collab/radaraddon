package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 每个玩家对每艘船的第一次合格拓印。小船不写进来。 */
public final class DsFigurineClaims extends SavedData {

	public static final String NAME = "radaraddon_figurine_claims";

	private final List<long[]> rows = new ArrayList<>();

	public static DsFigurineClaims get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(
				DsFigurineClaims::load, DsFigurineClaims::new, NAME);
	}

	public static DsFigurineClaims load(CompoundTag tag) {
		DsFigurineClaims data = new DsFigurineClaims();
		ListTag list = tag.getList("rows", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag row = list.getCompound(i);
			long ship = row.getLong("ship");
			if (ship == 0L) {
				continue;
			}
			data.rows.add(new long[] {row.getLong("m"), row.getLong("l"), ship});
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (long[] row : rows) {
			CompoundTag one = new CompoundTag();
			one.putLong("m", row[0]);
			one.putLong("l", row[1]);
			one.putLong("ship", row[2]);
			list.add(one);
		}
		tag.put("rows", list);
		return tag;
	}

	/** 第一次返回 true。已经有过返回 false，不改存档。 */
	public boolean claim(UUID player, long ship) {
		if (player == null || ship == 0L) {
			return false;
		}
		long m = player.getMostSignificantBits();
		long l = player.getLeastSignificantBits();
		for (long[] row : rows) {
			if (row[0] == m && row[1] == l && row[2] == ship) {
				return false;
			}
		}
		rows.add(new long[] {m, l, ship});
		setDirty();
		return true;
	}
}
