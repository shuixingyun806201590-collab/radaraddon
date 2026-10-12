package com.yourname.radaraddon.wreck;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/** 残骸坐标和到期时间。重启后还在。 */
public final class AiWreckSavedData extends SavedData {

	public static final String NAME = "radaraddon_ai_wrecks";

	public final List<AiWreckSite> sites = new ArrayList<>();

	public static AiWreckSavedData get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(
				AiWreckSavedData::load, AiWreckSavedData::new, NAME);
	}

	public static AiWreckSavedData load(CompoundTag tag) {
		AiWreckSavedData data = new AiWreckSavedData();
		ListTag list = tag.getList("sites", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			AiWreckSite site = readSite(list.getCompound(i));
			if (site.dim.isEmpty()) continue;
			data.sites.add(site);
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (AiWreckSite site : sites) {
			list.add(writeSite(site));
		}
		tag.put("sites", list);
		return tag;
	}

	public AiWreckSite begin(String dim, long expire, int admiralLeft, int slateburgLeft) {
		AiWreckSite site = new AiWreckSite();
		site.dim = dim;
		site.expireGameTime = expire;
		site.admiralLeft = admiralLeft;
		site.slateburgLeft = slateburgLeft;
		site.placing = true;
		sites.add(site);
		setDirty();
		return site;
	}

	private static CompoundTag writeSite(AiWreckSite site) {
		CompoundTag tag = new CompoundTag();
		tag.putString("dim", site.dim == null ? "" : site.dim);
		tag.putLong("expire", site.expireGameTime);
		tag.putInt("admiral", site.admiralLeft);
		tag.putInt("slateburg", site.slateburgLeft);
		tag.putInt("fish", site.fishToken);
		long[] packed = site.pos.toLongArray();
		int[] states = site.state.toIntArray();
		tag.putLongArray("pos", packed);
		tag.putIntArray("st", states);
		tag.putIntArray("rs", site.prior.toIntArray());
		tag.putLongArray("crates", site.crates.toLongArray());
		tag.putLongArray("inside", site.inside.toLongArray());
		tag.putLongArray("lamps", site.lamps.toLongArray());
		return tag;
	}

	private static AiWreckSite readSite(CompoundTag tag) {
		AiWreckSite site = new AiWreckSite();
		site.dim = tag.getString("dim");
		site.expireGameTime = tag.getLong("expire");
		site.admiralLeft = tag.getInt("admiral");
		site.slateburgLeft = tag.getInt("slateburg");
		site.fishToken = tag.getInt("fish");
		long[] packed = tag.getLongArray("pos");
		int[] states = tag.getIntArray("st");
		int[] backs = tag.getIntArray("rs");
		int n = Math.min(packed.length, states.length);
		for (int i = 0; i < n; i++) {
			int back = i < backs.length ? backs[i] : 0;
			site.add(packed[i], states[i], false, false, back);
		}
		for (long p : tag.getLongArray("crates")) {
			if (site.index.containsKey(p)) site.crates.add(p);
		}
		for (long p : tag.getLongArray("inside")) {
			if (site.index.containsKey(p)) site.inside.add(p);
		}
		for (long p : tag.getLongArray("lamps")) {
			if (site.index.containsKey(p)) site.lamps.add(p);
		}
		return site;
	}
}
