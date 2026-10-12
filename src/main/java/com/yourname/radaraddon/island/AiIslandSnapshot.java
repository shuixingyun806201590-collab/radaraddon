package com.yourname.radaraddon.island;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/** OP 岛屿编辑器快照（不直接塞 TAOV NBT，避免 0.6.14/0.6.18 序列化差）。 */
public final class AiIslandSnapshot {

	public long key;
	public int x, y, z;
	public int dist;
	public boolean inCore;
	public String displayName = "";
	public String name = "";
	public String secondName = "";
	public String structure = "";
	public String status = "NORMAL";
	public int timeLeft;
	public int range;
	public int affectRange;

	public int islandLevel;
	public double friendliness;
	public double productivity;
	public double development;
	public double progress;
	public int vault;
	public double food;

	public double aggressiveness;
	public double attractiveness;
	public double foodResource;
	public double oreResource;
	public int maxLevel;

	public double buildingMaterial;
	public double luxury;
	public double mechanicalParts;
	public double shipSteel;

	public String outBmName = "";
	public String outBmNbt = "";
	public String outLuxName = "";
	public String outLuxNbt = "";
	public String outMpName = "";
	public String outMpNbt = "";
	public String outSsName = "";
	public String outSsNbt = "";
	public boolean naturalStructure;
	public boolean structureTemplateReady;
	public String structureId = "";

	public int buildingCount;
	public int harborShips;
	public int airportCraft;

	public final List<Building> buildings = new ArrayList<>();

	public static final class Building {
		public long key;
		public String type = "";
		public int x, y, z;
		public int level;
		public double progress;
		public int harborSize;
		public int harborShips;
		public double fighters, attackers, bombers;
		public double fighterSize, attackerSize, bomberSize;
		public double dockComplete;
		public boolean dockEmpty;
		public boolean dockOrder;
		public String dockName = "";
		public String industry = "";
		public String note = "";
		public String mineName = "";
		public String mineNbt = "";
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeLong(key);
		buf.writeVarInt(x);
		buf.writeVarInt(y);
		buf.writeVarInt(z);
		buf.writeVarInt(dist);
		buf.writeBoolean(inCore);
		buf.writeUtf(nullToEmpty(displayName), 80);
		buf.writeUtf(nullToEmpty(name), 64);
		buf.writeUtf(nullToEmpty(secondName), 64);
		buf.writeUtf(nullToEmpty(structure), 96);
		buf.writeUtf(nullToEmpty(status), 24);
		buf.writeVarInt(timeLeft);
		buf.writeVarInt(range);
		buf.writeVarInt(affectRange);
		buf.writeVarInt(islandLevel);
		buf.writeDouble(friendliness);
		buf.writeDouble(productivity);
		buf.writeDouble(development);
		buf.writeDouble(progress);
		buf.writeVarInt(vault);
		buf.writeDouble(food);
		buf.writeDouble(aggressiveness);
		buf.writeDouble(attractiveness);
		buf.writeDouble(foodResource);
		buf.writeDouble(oreResource);
		buf.writeVarInt(maxLevel);
		buf.writeDouble(buildingMaterial);
		buf.writeDouble(luxury);
		buf.writeDouble(mechanicalParts);
		buf.writeDouble(shipSteel);
		buf.writeUtf(nullToEmpty(outBmName), 80);
		buf.writeUtf(nullToEmpty(outBmNbt), 8192);
		buf.writeUtf(nullToEmpty(outLuxName), 80);
		buf.writeUtf(nullToEmpty(outLuxNbt), 8192);
		buf.writeUtf(nullToEmpty(outMpName), 80);
		buf.writeUtf(nullToEmpty(outMpNbt), 8192);
		buf.writeUtf(nullToEmpty(outSsName), 80);
		buf.writeUtf(nullToEmpty(outSsNbt), 8192);
		buf.writeBoolean(naturalStructure);
		buf.writeBoolean(structureTemplateReady);
		buf.writeUtf(nullToEmpty(structureId), 96);
		buf.writeVarInt(buildingCount);
		buf.writeVarInt(harborShips);
		buf.writeVarInt(airportCraft);
		int n = Math.min(48, buildings.size());
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) {
			Building b = buildings.get(i);
			buf.writeLong(b.key);
			buf.writeUtf(nullToEmpty(b.type), 24);
			buf.writeVarInt(b.x);
			buf.writeVarInt(b.y);
			buf.writeVarInt(b.z);
			buf.writeVarInt(b.level);
			buf.writeDouble(b.progress);
			buf.writeVarInt(b.harborSize);
			buf.writeVarInt(b.harborShips);
			buf.writeDouble(b.fighters);
			buf.writeDouble(b.attackers);
			buf.writeDouble(b.bombers);
			buf.writeDouble(b.fighterSize);
			buf.writeDouble(b.attackerSize);
			buf.writeDouble(b.bomberSize);
			buf.writeDouble(b.dockComplete);
			buf.writeBoolean(b.dockEmpty);
			buf.writeBoolean(b.dockOrder);
			buf.writeUtf(nullToEmpty(b.dockName), 48);
			buf.writeUtf(nullToEmpty(b.industry), 24);
			buf.writeUtf(nullToEmpty(b.note), 96);
			buf.writeUtf(nullToEmpty(b.mineName), 80);
			buf.writeUtf(nullToEmpty(b.mineNbt), 8192);
		}
	}

	public static AiIslandSnapshot read(FriendlyByteBuf buf) {
		AiIslandSnapshot s = new AiIslandSnapshot();
		s.key = buf.readLong();
		s.x = buf.readVarInt();
		s.y = buf.readVarInt();
		s.z = buf.readVarInt();
		s.dist = buf.readVarInt();
		s.inCore = buf.readBoolean();
		s.displayName = buf.readUtf(80);
		s.name = buf.readUtf(64);
		s.secondName = buf.readUtf(64);
		s.structure = buf.readUtf(96);
		s.status = buf.readUtf(24);
		s.timeLeft = buf.readVarInt();
		s.range = buf.readVarInt();
		s.affectRange = buf.readVarInt();
		s.islandLevel = buf.readVarInt();
		s.friendliness = buf.readDouble();
		s.productivity = buf.readDouble();
		s.development = buf.readDouble();
		s.progress = buf.readDouble();
		s.vault = buf.readVarInt();
		s.food = buf.readDouble();
		s.aggressiveness = buf.readDouble();
		s.attractiveness = buf.readDouble();
		s.foodResource = buf.readDouble();
		s.oreResource = buf.readDouble();
		s.maxLevel = buf.readVarInt();
		s.buildingMaterial = buf.readDouble();
		s.luxury = buf.readDouble();
		s.mechanicalParts = buf.readDouble();
		s.shipSteel = buf.readDouble();
		s.outBmName = buf.readUtf(80);
		s.outBmNbt = buf.readUtf(8192);
		s.outLuxName = buf.readUtf(80);
		s.outLuxNbt = buf.readUtf(8192);
		s.outMpName = buf.readUtf(80);
		s.outMpNbt = buf.readUtf(8192);
		s.outSsName = buf.readUtf(80);
		s.outSsNbt = buf.readUtf(8192);
		s.naturalStructure = buf.readBoolean();
		s.structureTemplateReady = buf.readBoolean();
		s.structureId = buf.readUtf(96);
		s.buildingCount = buf.readVarInt();
		s.harborShips = buf.readVarInt();
		s.airportCraft = buf.readVarInt();
		int n = buf.readVarInt();
		for (int i = 0; i < n; i++) {
			Building b = new Building();
			b.key = buf.readLong();
			b.type = buf.readUtf(24);
			b.x = buf.readVarInt();
			b.y = buf.readVarInt();
			b.z = buf.readVarInt();
			b.level = buf.readVarInt();
			b.progress = buf.readDouble();
			b.harborSize = buf.readVarInt();
			b.harborShips = buf.readVarInt();
			b.fighters = buf.readDouble();
			b.attackers = buf.readDouble();
			b.bombers = buf.readDouble();
			b.fighterSize = buf.readDouble();
			b.attackerSize = buf.readDouble();
			b.bomberSize = buf.readDouble();
			b.dockComplete = buf.readDouble();
			b.dockEmpty = buf.readBoolean();
			b.dockOrder = buf.readBoolean();
			b.dockName = buf.readUtf(48);
			b.industry = buf.readUtf(24);
			b.note = buf.readUtf(96);
			b.mineName = buf.readUtf(80);
			b.mineNbt = buf.readUtf(8192);
			s.buildings.add(b);
		}
		return s;
	}

	private static String nullToEmpty(String v) {
		return v == null ? "" : v;
	}
}
