package com.yourname.radaraddon.ops;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;

/** vsphys 清扫页状态。挂在 PhysDiag 包后面，不改 Snapshot 字段。 */
public final class OpsDiag {

	public static final OpsDiag EMPTY = new OpsDiag(100, false, false, 120, 200, 80,
			List.of(), 0, 0, 0, true, false);

	public final int aiBoost;
	public final boolean autoItems;
	public final boolean autoMobs;
	public final int intervalSec;
	public final int itemCap;
	public final int mobCap;
	public final List<String> filters;
	public final int worldItems;
	public final int worldMobs;
	public final int binItems;
	public final boolean allowPlayerMyship;
	public final boolean strikeZoneEnabled;
	public final boolean aiWreckEnabled;
	/** 战役基地空袭开关（/vsphys baseraid）；协议 360 起追加在包尾。 */
	public boolean baseRaidEnabled;

	public OpsDiag(int aiBoost, boolean autoItems, boolean autoMobs, int intervalSec,
			int itemCap, int mobCap, List<String> filters, int worldItems, int worldMobs, int binItems) {
		this(aiBoost, autoItems, autoMobs, intervalSec, itemCap, mobCap, filters,
				worldItems, worldMobs, binItems, true, false);
	}

	public OpsDiag(int aiBoost, boolean autoItems, boolean autoMobs, int intervalSec,
			int itemCap, int mobCap, List<String> filters, int worldItems, int worldMobs, int binItems,
			boolean allowPlayerMyship) {
		this(aiBoost, autoItems, autoMobs, intervalSec, itemCap, mobCap, filters,
				worldItems, worldMobs, binItems, allowPlayerMyship, false);
	}

	public OpsDiag(int aiBoost, boolean autoItems, boolean autoMobs, int intervalSec,
			int itemCap, int mobCap, List<String> filters, int worldItems, int worldMobs, int binItems,
			boolean allowPlayerMyship, boolean strikeZoneEnabled) {
		this(aiBoost, autoItems, autoMobs, intervalSec, itemCap, mobCap, filters,
				worldItems, worldMobs, binItems, allowPlayerMyship, strikeZoneEnabled, true);
	}

	public OpsDiag(int aiBoost, boolean autoItems, boolean autoMobs, int intervalSec,
			int itemCap, int mobCap, List<String> filters, int worldItems, int worldMobs, int binItems,
			boolean allowPlayerMyship, boolean strikeZoneEnabled, boolean aiWreckEnabled) {
		this.aiBoost = aiBoost;
		this.autoItems = autoItems;
		this.autoMobs = autoMobs;
		this.intervalSec = intervalSec;
		this.itemCap = itemCap;
		this.mobCap = mobCap;
		this.filters = filters == null ? List.of() : List.copyOf(filters);
		this.worldItems = worldItems;
		this.worldMobs = worldMobs;
		this.binItems = binItems;
		this.allowPlayerMyship = allowPlayerMyship;
		this.strikeZoneEnabled = strikeZoneEnabled;
		this.aiWreckEnabled = aiWreckEnabled;
	}

	public static OpsDiag from(MinecraftServer server) {
		if (server == null) return EMPTY;
		return ServerOpsControl.diag(server);
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeVarInt(aiBoost);
		buf.writeBoolean(autoItems);
		buf.writeBoolean(autoMobs);
		buf.writeVarInt(intervalSec);
		buf.writeVarInt(itemCap);
		buf.writeVarInt(mobCap);
		int n = Math.min(24, filters.size());
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) buf.writeUtf(filters.get(i), 96);
		buf.writeVarInt(worldItems);
		buf.writeVarInt(worldMobs);
		buf.writeVarInt(binItems);
		buf.writeBoolean(allowPlayerMyship);
		buf.writeBoolean(strikeZoneEnabled);
		buf.writeBoolean(aiWreckEnabled);
		buf.writeBoolean(baseRaidEnabled);
	}

	public static OpsDiag read(FriendlyByteBuf buf) {
		int boost = buf.readVarInt();
		boolean ai = buf.readBoolean();
		boolean am = buf.readBoolean();
		int interval = buf.readVarInt();
		int itemCap = buf.readVarInt();
		int mobCap = buf.readVarInt();
		int n = buf.readVarInt();
		List<String> f = new ArrayList<>(n);
		for (int i = 0; i < n; i++) f.add(buf.readUtf(96));
		int worldItems = buf.readVarInt();
		int worldMobs = buf.readVarInt();
		int binItems = buf.readVarInt();
		boolean allowMyship = !buf.isReadable() || buf.readBoolean();
		boolean strikeZone = buf.isReadable() && buf.readBoolean();
		boolean aiWreck = !buf.isReadable() || buf.readBoolean();
		boolean baseRaid = buf.isReadable() && buf.readBoolean();
		OpsDiag out = new OpsDiag(boost, ai, am, interval, itemCap, mobCap, f,
				worldItems, worldMobs, binItems, allowMyship, strikeZone, aiWreck);
		out.baseRaidEnabled = baseRaid;
		return out;
	}
}
