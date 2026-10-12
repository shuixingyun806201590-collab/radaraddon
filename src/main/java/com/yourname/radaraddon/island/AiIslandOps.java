package com.yourname.radaraddon.island;

import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.runtime.AirportRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.FactoryRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.HarborRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.ShipyardRuntimeState;
import com.verr1.taov.experimental_island.gameplay.IslandIndustryKind;
import com.verr1.taov.experimental_island.runtime.IslandLevelRuntime;
import com.verr1.taov.foundation.data.islands.IslandCargo;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.AirportBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.IndustrialBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.IndustryType;
import com.verr1.taov.foundation.data.islands.buildings.MinerBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ShipdockBuildingData;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTeamUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 读写 TAOV 0.7.2 岛屿。
 * 主数据是经典 {@link TaovIslandStatsData}（已无 status 字段；友好度/战争状态在阵营 relation）。
 * 实验岛 {@link IslandState} 仅作补充。
 */
public final class AiIslandOps {

	public static final int PERM = 2;
	private static final int AFFECT = 2500;
	private static final String STOCK_BM = "building_material";
	private static final String STOCK_LUX = "luxury";
	private static final String STOCK_MP = "mechanical_parts";
	private static final String STOCK_SS = "ship_steel";

	private AiIslandOps() {}

	public static boolean isOp(ServerPlayer player) {
		return player != null && player.hasPermissions(PERM);
	}

	public static Optional<Hit> islandAt(ServerLevel sl, BlockPos pos) {
		Hit best = nearest(sl, pos);
		return best == null ? Optional.empty() : Optional.of(best);
	}

	public static Hit getHit(ServerLevel sl, long key) {
		if (sl == null || key == 0L) return null;
		TaovIslandStatsData classic = classicGet(sl, key);
		if (classic != null) return hitOfClassic(sl, key, classic, BlockPos.of(key));
		IslandState exp = expGet(sl, key);
		return exp == null ? null : hitOfExp(exp, BlockPos.of(key));
	}

	public static AiIslandSnapshot snapshot(ServerPlayer player, long key) {
		ServerLevel sl = player.serverLevel();
		TaovIslandStatsData classic = classicGet(sl, key);
		if (classic != null) {
			AiIslandSnapshot s = snapshotClassic(player, key, classic);
			fillStructureMeta(sl, s);
			IslandOutputOverrides.copyInto(sl, key, s);
			return s;
		}
		IslandState exp = expGet(sl, key);
		if (exp == null) return new AiIslandSnapshot();
		AiIslandSnapshot s = snapshotExp(player, exp);
		fillStructureMeta(sl, s);
		IslandOutputOverrides.copyInto(sl, key, s);
		return s;
	}

	public static String apply(ServerLevel sl, ServerPlayer player, long key, AiIslandSnapshot in) {
		try {
			String msg;
			long posKey = 0L;
			if (classicGet(sl, key) != null) {
				TaovIslandStatsData classic = classicGet(sl, key);
				if (classic != null && classic.pos != null) posKey = classic.pos.asLong();
				msg = applyClassic(sl, player, key, in);
			} else if (expGet(sl, key) != null) {
				IslandState exp = expGet(sl, key);
				if (exp != null && exp.corePos() != null) posKey = exp.corePos().asLong();
				msg = applyExp(sl, key, in);
			} else {
				return "§c找不到岛屿";
			}
			IslandOutputOverrides.saveFrom(sl, key, in, posKey);
			return msg;
		} catch (Throwable t) {
			return "§c写入失败: " + t.getMessage();
		}
	}

	public static String action(ServerLevel sl, ServerPlayer player, long key, Action action) {
		try {
			if (classicGet(sl, key) != null) return actionClassic(sl, player, key, action);
			if (expGet(sl, key) != null) return actionExp(sl, player, key, action);
			return "§c找不到岛屿";
		} catch (Throwable t) {
			return "§c操作失败: " + t.getMessage();
		}
	}

	public static String listNear(ServerPlayer player) {
		try {
			BlockPos at = player.blockPosition();
			StringBuilder sb = new StringBuilder();
			int n = 0;
			for (Hit hit : allNear(player.serverLevel(), at, AFFECT)) {
				n++;
				sb.append("§7- §f").append(hit.displayName)
						.append(" §8").append(hit.status)
						.append(" §7lv").append(hit.level)
						.append(" d=").append(hit.dist)
						.append(hit.classic ? " §e经典" : " §d实验")
						.append(" @").append(hit.x).append(",").append(hit.z)
						.append('\n');
			}
			if (n == 0) return "§7附近没有 TAOV 岛屿（经典 SavedData / 实验岛皆空）";
			return "§a附近岛屿 " + n + ":\n" + sb;
		} catch (Throwable t) {
			return "§c岛屿存储不可用: " + t.getClass().getSimpleName() + ": " + t.getMessage();
		}
	}

	public static final class Hit {
		public final long key;
		public final int dist;
		public final int range;
		public final int affectRange;
		public final String displayName;
		public final String status;
		public final int level;
		public final int x, z;
		public final boolean classic;
		public final BlockPos core;

		Hit(long key, int dist, int range, int affectRange, String displayName, String status,
			int level, BlockPos core, boolean classic) {
			this.key = key;
			this.dist = dist;
			this.range = range;
			this.affectRange = affectRange;
			this.displayName = displayName;
			this.status = status;
			this.level = level;
			this.core = core == null ? BlockPos.ZERO : core;
			this.x = this.core.getX();
			this.z = this.core.getZ();
			this.classic = classic;
		}
	}

	private static Hit nearest(ServerLevel sl, BlockPos pos) {
		Hit best = null;
		for (Hit hit : allNear(sl, pos, AFFECT)) {
			if (best == null || hit.dist < best.dist || (hit.dist == best.dist && hit.classic && !best.classic)) {
				best = hit;
			}
		}
		return best;
	}

	private static List<Hit> allNear(ServerLevel sl, BlockPos pos, int maxDist) {
		List<Hit> out = new ArrayList<>();
		try {
			TaovIslandStatsStorage store = TaovIslandStatsStorage.get(sl);
			if (store != null && store.getMap() != null) {
				store.getMap().long2ObjectEntrySet().forEach(e -> {
					TaovIslandStatsData d = e.getValue();
					if (d == null) return;
					Hit hit = hitOfClassic(sl, e.getLongKey(), d, pos);
					if (hit.dist <= maxDist) out.add(hit);
				});
			}
		} catch (Throwable ignored) {}
		try {
			for (IslandState island : expAll(sl)) {
				if (island == null || island.corePos() == null) continue;
				Hit hit = hitOfExp(island, pos);
				if (hit.dist <= maxDist) out.add(hit);
			}
		} catch (Throwable ignored) {}
		return out;
	}

	private static Hit hitOfClassic(ServerLevel sl, long key, TaovIslandStatsData d, BlockPos from) {
		BlockPos core = d.pos != null ? d.pos : BlockPos.of(key);
		int dist = chebyshev(core, from);
		int range = Math.max(16, d.range);
		int affect = Math.max(range, Math.max(d.affectRange, AFFECT));
		return new Hit(key, dist, range, affect, displayClassic(d, key),
				classicStatus(sl, d, null), classicLevel(d), core, true);
	}

	private static Hit hitOfExp(IslandState island, BlockPos from) {
		BlockPos core = island.corePos() == null ? BlockPos.ZERO : island.corePos();
		long key = island.id() == null ? core.asLong() : island.id().value();
		int dist = chebyshev(core, from);
		int range = expCoreRange(island);
		return new Hit(key, dist, range, Math.max(range, AFFECT), displayExp(island),
				island.status() == null ? "NORMAL" : island.status().name(),
				island.islandTier(), core, false);
	}

	private static TaovIslandStatsData classicGet(ServerLevel sl, long key) {
		try {
			return TaovIslandStatsStorage.get(sl).get(key);
		} catch (Throwable t) {
			return null;
		}
	}

	private static IslandState expGet(ServerLevel sl, long key) {
		try {
			Optional<IslandState> byId = IslandLevelRuntime.get(sl).findIsland(IslandId.of(key));
			if (byId != null && byId.isPresent()) return byId.get();
		} catch (Throwable ignored) {}
		return null;
	}

	private static AiIslandSnapshot snapshotClassic(ServerPlayer player, long key, TaovIslandStatsData island) {
		AiIslandSnapshot s = new AiIslandSnapshot();
		BlockPos core = island.pos == null ? BlockPos.of(key) : island.pos;
		s.key = key;
		s.x = core.getX();
		s.y = core.getY();
		s.z = core.getZ();
		s.dist = chebyshev(core, player.blockPosition());
		s.range = Math.max(16, island.range);
		s.affectRange = Math.max(s.range, island.affectRange);
		s.inCore = s.dist < s.range;
		s.structure = nz(island.islandStructure);
		s.name = nz(island.name);
		s.secondName = nz(island.second_name);
		s.displayName = displayClassic(island, key);
		s.status = classicStatus(player.serverLevel(), island, player);
		s.timeLeft = classicTimeLeft(player.serverLevel(), island, player);
		s.islandLevel = classicLevel(island);
		s.maxLevel = island.attributes == null ? 5 : island.attributes.maxLevel;
		s.friendliness = classicFriendliness(player.serverLevel(), island, player);
		if (island.properties != null) {
			s.productivity = island.properties.productivity;
			s.development = island.properties.development;
			s.progress = island.properties.progress;
			s.food = island.properties.food;
		}
		s.vault = classicVault(player.serverLevel(), island);
		if (island.attributes != null) {
			s.aggressiveness = island.attributes.aggressiveness;
			s.attractiveness = island.attributes.attractiveness;
			s.foodResource = island.attributes.foodResource;
			s.oreResource = island.attributes.oreResource;
		}
		if (island.cargo != null) {
			s.buildingMaterial = island.cargo.buildingMaterial;
			s.luxury = island.cargo.luxury;
			s.mechanicalParts = island.cargo.mechanical_parts;
			s.shipSteel = island.cargo.ship_steel;
		}
		if (island.buildings != null) {
			s.buildingCount = island.buildings.size();
			for (Map.Entry<Long, BuildingData> e : island.buildings.entrySet()) {
				BuildingData b = e.getValue();
				if (b == null) continue;
				AiIslandSnapshot.Building row = new AiIslandSnapshot.Building();
				row.key = e.getKey();
				row.type = b.type == null ? "?" : b.type.name();
				if (b.pos != null) {
					row.x = b.pos.getX();
					row.y = b.pos.getY();
					row.z = b.pos.getZ();
				}
				row.level = b.level;
				row.progress = b.progress;
				if (b instanceof HarborBuildingData h) {
					row.harborSize = h.size;
					row.harborShips = h.harbor == null ? 0 : h.harbor.size();
					s.harborShips += row.harborShips;
					row.note = harborNote(h);
				} else if (b instanceof AirportBuildingData ap) {
					row.fighters = ap.fighters;
					row.attackers = ap.attackers;
					row.bombers = ap.bombers;
					row.fighterSize = ap.fighterSize;
					row.attackerSize = ap.attackerSize;
					row.bomberSize = ap.bomberSize;
					s.airportCraft += (int) (ap.fighters + ap.attackers + ap.bombers);
				} else if (b instanceof ShipdockBuildingData d) {
					row.dockComplete = d.completion;
					row.dockEmpty = d.isEmpty;
					row.dockOrder = d.isOrder;
					row.dockName = d.shipdock == null ? "" : nz(d.shipdock.name);
				} else if (b instanceof IndustrialBuildingData ind && ind.industry_type != null) {
					row.industry = ind.industry_type.name();
				} else if (b instanceof MinerBuildingData && b instanceof IMinerProductOverride o) {
					row.mineName = nz(o.radaraddon$mineName());
					row.mineNbt = nz(o.radaraddon$mineNbt());
				}
				s.buildings.add(row);
			}
		}
		return s;
	}

	private static void fillStructureMeta(ServerLevel sl, AiIslandSnapshot s) {
		if (s == null) return;
		try {
			IslandStructureIndex.Info info = IslandStructureIndex.inspect(sl, s.structure);
			s.naturalStructure = info.natural;
			s.structureTemplateReady = info.templateReady;
			if (!info.structureId.isBlank()) s.structureId = info.structureId;
			else if (!info.templateId.isBlank()) s.structureId = info.templateId;
			else s.structureId = "";
		} catch (Throwable ignored) {
			s.naturalStructure = false;
			s.structureTemplateReady = false;
			s.structureId = "";
		}
	}

	private static String applyClassic(ServerLevel sl, ServerPlayer player, long key, AiIslandSnapshot in) {
		if (in == null) return "§c空快照";
		TaovIslandStatsData island = classicGet(sl, key);
		if (island == null) return "§c找不到岛屿";
		island.name = in.name;
		island.second_name = in.secondName;
		island.islandStructure = in.structure;
		island.range = Math.max(8, in.range);
		island.affectRange = Math.max(island.range, in.affectRange);
		if (island.properties != null) {
			island.properties.islandLevel = Mth.clamp(in.islandLevel, 1, 10);
			island.properties.productivity = clamp01(in.productivity);
			island.properties.development = Math.max(0, in.development);
			island.properties.progress = Math.max(0, in.progress);
			island.properties.food = Math.max(0, in.food);
		}
		if (island.attributes != null) {
			island.attributes.aggressiveness = clamp01(in.aggressiveness);
			island.attributes.attractiveness = clamp01(in.attractiveness);
			island.attributes.foodResource = clamp01(in.foodResource);
			island.attributes.oreResource = clamp01(in.oreResource);
			island.attributes.maxLevel = Mth.clamp(in.maxLevel, 1, 10);
		}
		if (island.cargo != null) {
			island.cargo.buildingMaterial = Math.max(0, in.buildingMaterial);
			island.cargo.luxury = Math.max(0, in.luxury);
			island.cargo.mechanical_parts = Math.max(0, in.mechanicalParts);
			island.cargo.ship_steel = Math.max(0, in.shipSteel);
		}
		if (in.buildings != null && island.buildings != null) {
			for (AiIslandSnapshot.Building row : in.buildings) {
				BuildingData b = island.buildings.get(row.key);
				if (b == null) continue;
				b.level = Mth.clamp(row.level, 0, 5);
				b.progress = Mth.clamp(row.progress, 0, 2);
				if (b instanceof HarborBuildingData h) {
					h.size = Math.max(b.level, Math.max(0, row.harborSize));
				} else if (b instanceof AirportBuildingData ap) {
					ap.fighters = Math.max(0, row.fighters);
					ap.attackers = Math.max(0, row.attackers);
					ap.bombers = Math.max(0, row.bombers);
					ap.fighterSize = Math.max(ap.fighters, row.fighterSize);
					ap.attackerSize = Math.max(ap.attackers, row.attackerSize);
					ap.bomberSize = Math.max(ap.bombers, row.bomberSize);
				} else if (b instanceof ShipdockBuildingData d) {
					d.completion = Mth.clamp(row.dockComplete, 0, 1);
					d.isEmpty = row.dockEmpty;
					d.isOrder = row.dockOrder;
				} else if (b instanceof IndustrialBuildingData ind && row.industry != null && !row.industry.isBlank()) {
					try {
						ind.industry_type = IndustryType.valueOf(row.industry.trim().toUpperCase(Locale.ROOT));
					} catch (IllegalArgumentException ignored) {}
				} else if (b instanceof MinerBuildingData && b instanceof IMinerProductOverride o) {
					o.radaraddon$setMineProduct(row.mineName, row.mineNbt);
				}
			}
		}
		classicWriteRelation(sl, player, island, in.status, in.timeLeft, in.friendliness);
		classicWriteVault(sl, island, in.vault);
		TaovIslandStatsStorage.get(sl).put(key, island);
		return "§a已写入 " + displayClassic(island, key);
	}

	private static String actionClassic(ServerLevel sl, ServerPlayer player, long key, Action action) {
		TaovIslandStatsData island = classicGet(sl, key);
		if (island == null) return "§c找不到岛屿";
		return switch (action) {
			case REFRESH -> "§a已刷新";
			case CLIP_CARGO -> {
				double cap = cargoCap(classicLevel(island));
				if (island.cargo != null) {
					island.cargo.buildingMaterial = Math.min(island.cargo.buildingMaterial, cap);
					island.cargo.luxury = Math.min(island.cargo.luxury, cap);
					island.cargo.mechanical_parts = Math.min(island.cargo.mechanical_parts, cap);
					island.cargo.ship_steel = Math.min(island.cargo.ship_steel, cap);
				}
				saveClassic(sl, key, island);
				yield "§a货物已按等级上限裁剪";
			}
			case STEP_UPGRADE -> {
				int n = 0;
				if (island.buildings != null) {
					for (BuildingData b : island.buildings.values()) {
						if (b == null) continue;
						TaovIslandUtils.stepAndUpgradeBuilding(b, 1.1);
						n++;
					}
				}
				saveClassic(sl, key, island);
				yield "§a建筑推进升级 " + n + " 座";
			}
			case ORDER_DOCK -> {
				int n = 0;
				IslandShipdockUnit unit = pickClassicTemplate(island);
				if (island.buildings != null) {
					for (BuildingData b : island.buildings.values()) {
						if (!(b instanceof ShipdockBuildingData d)) continue;
						if (unit != null) {
							d.shipdock = unit;
							d.isEmpty = false;
							d.isOrder = true;
							d.completion = 0;
							n++;
						}
					}
				}
				saveClassic(sl, key, island);
				yield "§a船坞下单 " + n;
			}
			case LEVEL_UP -> {
				if (island.properties != null) {
					island.properties.islandLevel = Mth.clamp(island.properties.islandLevel + 1, 1, 10);
				}
				saveClassic(sl, key, island);
				yield "§a岛屿等级 " + classicLevel(island);
			}
			case LEVEL_DOWN -> {
				if (island.properties != null) {
					island.properties.islandLevel = Mth.clamp(island.properties.islandLevel - 1, 1, 10);
				}
				saveClassic(sl, key, island);
				yield "§a岛屿等级 " + classicLevel(island);
			}
			case FILL_CARGO -> {
				double cap = cargoCap(classicLevel(island));
				if (island.cargo == null) island.cargo = new IslandCargo(cap, cap, cap, cap);
				else {
					island.cargo.buildingMaterial = cap;
					island.cargo.luxury = cap;
					island.cargo.mechanical_parts = cap;
					island.cargo.ship_steel = cap;
				}
				saveClassic(sl, key, island);
				yield "§a货物已拉满 cap=" + (int) cap;
			}
			case MAX_FRIEND -> {
				classicWriteRelation(sl, player, island, "NORMAL", 0, 1.0);
				saveClassic(sl, key, island);
				yield "§a友好度 1.0";
			}
			case HOSTILE -> {
				classicWriteRelation(sl, player, island, "CONFLICT", 0, 0.30);
				saveClassic(sl, key, island);
				yield "§e友好度 0.30（敌对）";
			}
			case FILL_VAULT -> {
				int lvl = classicLevel(island);
				classicWriteVault(sl, island, lvl * 500 + 200 + lvl * 8000);
				saveClassic(sl, key, island);
				yield "§a金库 " + classicVault(sl, island);
			}
			case MAX_FOOD -> {
				if (island.properties != null) {
					island.properties.food = Math.max(8, classicLevel(island) * 4);
				}
				saveClassic(sl, key, island);
				yield "§a粮食 " + String.format(Locale.ROOT, "%.1f", island.properties == null ? 0 : island.properties.food);
			}
			case MAX_ECON -> {
				if (island.properties != null) {
					island.properties.productivity = 1.0;
					island.properties.development = Math.max(island.properties.development, 1.2);
					island.properties.progress = Math.max(island.properties.progress, 0.95);
				}
				saveClassic(sl, key, island);
				yield "§a生产力/发展/进度已拉高";
			}
			case PEACE -> {
				classicWriteRelation(sl, player, island, "NORMAL", 0, -1);
				saveClassic(sl, key, island);
				yield "§a状态 NORMAL";
			}
			case CONFLICT -> {
				classicWriteRelation(sl, player, island, "CONFLICT", Math.max(8, classicLevel(island) * 4 + 8) * 20, -1);
				saveClassic(sl, key, island);
				yield "§e状态 CONFLICT";
			}
			case RECONCILE -> {
				classicWriteRelation(sl, player, island, "RECONCILING", Math.max(4, classicLevel(island) * 2) * 20, -1);
				saveClassic(sl, key, island);
				yield "§e状态 RECONCILING";
			}
			case START_WAR -> {
				try {
					TaovIslandUtils.declareWarToIsland(key, sl, player);
				} catch (Throwable t) {
					classicWriteRelation(sl, player, island, "CONFLICT",
							(classicLevel(island) * 4 + 8) * 20, 0.30);
					saveClassic(sl, key, island);
					yield "§c宣战 API 失败，已写 CONFLICT: " + t.getMessage();
				}
				yield "§c已向 " + displayClassic(island, key) + " 宣战";
			}
			case MAX_BUILDINGS -> {
				int n = 0;
				if (island.buildings != null) {
					for (BuildingData b : island.buildings.values()) {
						if (b == null) continue;
						b.level = 5;
						b.progress = 0;
						if (b instanceof HarborBuildingData h) h.size = 5;
						n++;
					}
				}
				saveClassic(sl, key, island);
				yield "§a建筑升满 " + n + " 座";
			}
			case FILL_AIRPORT -> {
				int n = 0;
				if (island.buildings != null) {
					for (BuildingData b : island.buildings.values()) {
						if (!(b instanceof AirportBuildingData ap)) continue;
						ap.fighters = ap.fighterSize;
						ap.attackers = ap.attackerSize;
						ap.bombers = ap.bomberSize;
						n++;
					}
				}
				saveClassic(sl, key, island);
				yield "§a机场补满 " + n + " 座";
			}
			case RESTOCK_HARBOR -> {
				int added = restockClassicHarbor(island);
				saveClassic(sl, key, island);
				yield "§a港口补舰 +" + added;
			}
			case CLEAR_HARBOR -> {
				int n = 0;
				if (island.buildings != null) {
					for (BuildingData b : island.buildings.values()) {
						if (!(b instanceof HarborBuildingData h) || h.harbor == null) continue;
						n += h.harbor.size();
						h.harbor.clear();
					}
				}
				saveClassic(sl, key, island);
				yield "§e港口已清空 " + n + " 艘";
			}
			case FINISH_DOCK -> {
				int n = 0;
				if (island.buildings != null) {
					for (BuildingData b : island.buildings.values()) {
						if (!(b instanceof ShipdockBuildingData d)) continue;
						d.completion = 1.0;
						d.isEmpty = false;
						n++;
					}
				}
				saveClassic(sl, key, island);
				yield "§a船坞完工 " + n;
			}
			case RANDOM_ATTR -> {
				if (island.attributes != null) {
					island.attributes.aggressiveness = clamp01(0.35 + 0.55 * Math.random());
					island.attributes.attractiveness = clamp01(0.2 + 0.6 * Math.random());
					island.attributes.foodResource = clamp01(0.3 + 0.4 * Math.random());
					island.attributes.oreResource = clamp01(0.2 + 0.6 * Math.random());
					island.attributes.maxLevel = 3 + (int) (Math.random() * 3);
				}
				saveClassic(sl, key, island);
				yield "§a属性已重随";
			}
			case DEFAULT_PROPS -> {
				int lvl = classicLevel(island);
				if (island.properties != null) {
					island.properties.productivity = 0.1;
					island.properties.development = 0.3;
					island.properties.progress = 0;
					island.properties.food = (0.95 + Math.random()) * lvl;
				}
				classicWriteRelation(sl, player, island, "NORMAL", 0, 0.5);
				classicWriteVault(sl, island, lvl * 500 + 200);
				double cap = cargoCap(lvl) * 0.4;
				if (island.cargo != null) {
					island.cargo.buildingMaterial = cap * Math.random();
					island.cargo.luxury = cap * Math.random();
					island.cargo.mechanical_parts = cap * Math.random();
					island.cargo.ship_steel = cap * Math.random();
				}
				saveClassic(sl, key, island);
				yield "§a经济/货物已重置";
			}
			case REROLL_NAME -> {
				island.second_name = "OP-" + Integer.toHexString((int) (Math.random() * 0xfffff));
				saveClassic(sl, key, island);
				yield "§a副名 " + island.second_name;
			}
			case TELEPORT -> {
				Vec3 t = Vec3.atBottomCenterOf(island.pos == null ? BlockPos.of(key) : island.pos).add(0, 2, 0);
				player.teleportTo(sl, t.x, t.y, t.z, player.getYRot(), player.getXRot());
				yield "§a已传送到岛屿核心";
			}
			case RESTORE_STRUCTURE -> IslandStructureRestore.enqueue(sl, player, island);
		};
	}

	private static void saveClassic(ServerLevel sl, long key, TaovIslandStatsData island) {
		TaovIslandStatsStorage.get(sl).put(key, island);
	}

	private static int restockClassicHarbor(TaovIslandStatsData island) {
		int added = 0;
		if (island.buildings == null) return 0;
		IslandShipdockUnit tpl = pickClassicTemplate(island);
		if (tpl == null) return 0;
		for (BuildingData b : island.buildings.values()) {
			if (!(b instanceof HarborBuildingData h)) continue;
			if (h.harbor == null) h.harbor = new ArrayList<>();
			int cap = Math.max(h.size, Math.max(b.level, 1));
			int guard = 0;
			while (h.harbor.size() < cap && guard++ < 32) {
				h.harbor.add(new IslandShipdockUnit(
						tpl.namespace, tpl.name, tpl.vehicleType, tpl.strengthReference,
						tpl.profession, tpl.weight, tpl.generateDistance, tpl.cost, tpl.multiuse));
				added++;
			}
		}
		return added;
	}

	private static IslandShipdockUnit pickClassicTemplate(TaovIslandStatsData island) {
		try {
			String arch = island == null ? "" : nz(island.islandStructure);
			IslandShipdockUnit unit = TaovIslandUtils.setShipForConstruct(arch, 1, 9999);
			if (unit == null) {
				List<IslandShipdockUnit> pool = TaovIslandUtils.getShipdockShipsForIsland(arch);
				if (pool == null || pool.isEmpty()) pool = TaovIslandUtils.getShipdockPool("taov_core:common_island");
				unit = TaovIslandUtils.pickRandomElite(pool);
			}
			return unit;
		} catch (Throwable t) {
			return null;
		}
	}

	private static String displayClassic(TaovIslandStatsData island, long key) {
		if (island == null) return "?";
		String n = nz(island.name);
		if (!n.isBlank()) {
			String s = nz(island.second_name);
			return s.isBlank() ? n : n + " " + s;
		}
		String st = nz(island.islandStructure);
		return st.isBlank() ? ("岛 " + key) : st;
	}

	private static int classicLevel(TaovIslandStatsData island) {
		return island != null && island.properties != null ? Math.max(1, island.properties.islandLevel) : 1;
	}

	private static TaovFactionData factionOf(ServerLevel sl, TaovIslandStatsData island) {
		try {
			long id = island.faction;
			if (id == 0L) return null;
			return TaovFactionStorage.get(sl).get(id);
		} catch (Throwable t) {
			return null;
		}
	}

	private static IslandPlayerRelationData relationOf(ServerLevel sl, ServerPlayer player, TaovIslandStatsData island) {
		TaovFactionData fac = factionOf(sl, island);
		if (fac == null || fac.playerRelations == null) return null;
		String pk = playerKey(player);
		if (pk == null || pk.isBlank()) return null;
		try {
			TaovIslandUtils.buildRelationIfAbsent(fac, pk);
		} catch (Throwable ignored) {}
		return fac.playerRelations.get(pk);
	}

	private static String classicStatus(ServerLevel sl, TaovIslandStatsData island, ServerPlayer player) {
		try {
			IslandPlayerRelationData rel = relationOf(sl, player, island);
			if (rel != null && rel.status != null) return rel.status.name();
		} catch (Throwable ignored) {}
		return "NORMAL";
	}

	private static int classicTimeLeft(ServerLevel sl, TaovIslandStatsData island, ServerPlayer player) {
		try {
			IslandPlayerRelationData rel = relationOf(sl, player, island);
			return rel == null ? 0 : rel.timeLeft;
		} catch (Throwable ignored) {
			return 0;
		}
	}

	private static double classicFriendliness(ServerLevel sl, TaovIslandStatsData island, ServerPlayer player) {
		try {
			IslandPlayerRelationData rel = relationOf(sl, player, island);
			if (rel != null) return rel.friendliness;
		} catch (Throwable ignored) {}
		return 0.5;
	}

	private static int classicVault(ServerLevel sl, TaovIslandStatsData island) {
		try {
			TaovFactionData fac = factionOf(sl, island);
			if (fac != null && fac.factionProperties != null) return fac.factionProperties.vault;
		} catch (Throwable ignored) {}
		return 0;
	}

	private static void classicWriteVault(ServerLevel sl, TaovIslandStatsData island, int vault) {
		try {
			TaovFactionData fac = factionOf(sl, island);
			if (fac == null || fac.factionProperties == null) return;
			fac.factionProperties.vault = Math.max(0, vault);
			TaovFactionStorage.get(sl).put(island.faction, fac);
		} catch (Throwable ignored) {}
	}

	private static void classicWriteRelation(ServerLevel sl, ServerPlayer player, TaovIslandStatsData island,
											 String status, int timeLeft, double friendliness) {
		try {
			TaovFactionData fac = factionOf(sl, island);
			if (fac == null) return;
			IslandPlayerRelationData rel = relationOf(sl, player, island);
			if (rel == null) return;
			if (status != null && !status.isBlank()) {
				String u = status.trim().toUpperCase(Locale.ROOT);
				if ("RECOVERING".equals(u) || "RECONCILE".equals(u)) u = "RECONCILING";
				if ("COLLAPSING".equals(u)) u = "CONDEMN";
				try {
					rel.status = IslandStatus.valueOf(u);
				} catch (IllegalArgumentException ignored) {}
			}
			if (timeLeft >= 0) rel.timeLeft = timeLeft;
			if (friendliness >= 0) {
				rel.friendliness = clamp01(friendliness);
				rel.limitFriendliness();
			}
			TaovFactionStorage.get(sl).put(island.faction, fac);
		} catch (Throwable ignored) {}
	}

	private static String playerKey(ServerPlayer player) {
		if (player == null) return null;
		try {
			return TaovTeamUtils.getPlayerDataKey(player);
		} catch (Throwable t) {
			return player.getStringUUID();
		}
	}

	private static String harborNote(HarborBuildingData h) {
		if (h.harbor == null || h.harbor.isEmpty()) return "";
		StringBuilder sb = new StringBuilder();
		int n = Math.min(6, h.harbor.size());
		for (int i = 0; i < n; i++) {
			IslandShipdockUnit u = h.harbor.get(i);
			if (u == null) continue;
			if (sb.length() > 0) sb.append(',');
			sb.append(nz(u.name));
		}
		if (h.harbor.size() > n) sb.append("…");
		return sb.toString();
	}

	private static AiIslandSnapshot snapshotExp(ServerPlayer player, IslandState island) {
		AiIslandSnapshot s = new AiIslandSnapshot();
		if (island == null) return s;
		BlockPos core = island.corePos() == null ? BlockPos.ZERO : island.corePos();
		s.key = island.id() == null ? 0L : island.id().value();
		s.x = core.getX();
		s.y = core.getY();
		s.z = core.getZ();
		s.dist = chebyshev(core, player.blockPosition());
		s.range = expCoreRange(island);
		s.affectRange = Math.max(s.range, AFFECT);
		s.inCore = s.dist < s.range;
		s.structure = nz(island.archetypeId());
		s.name = s.structure;
		s.secondName = "";
		s.displayName = displayExp(island);
		s.status = island.status() == null ? "NORMAL" : island.status().name();
		s.timeLeft = island.statusTicksRemaining();
		s.islandLevel = island.islandTier();
		s.maxLevel = island.maxIslandTier();
		s.friendliness = island.friendliness();
		s.productivity = island.productivity();
		s.development = island.development();
		s.progress = island.tierProgress();
		s.vault = (int) Math.round(island.treasury());
		s.food = island.food();
		s.aggressiveness = island.aggressiveness();
		s.attractiveness = island.attractiveness();
		s.foodResource = island.foodResource();
		s.oreResource = island.oreResource();
		s.buildingMaterial = island.stockpile(STOCK_BM);
		s.luxury = island.stockpile(STOCK_LUX);
		s.mechanicalParts = island.stockpile(STOCK_MP);
		s.shipSteel = island.stockpile(STOCK_SS);
		s.buildingCount = island.buildingCount();
		for (BuildingInstance b : island.buildingValues()) {
			if (b == null) continue;
			AiIslandSnapshot.Building row = new AiIslandSnapshot.Building();
			row.key = b.anchorPos() == null ? 0L : b.anchorPos().asLong();
			row.type = shortType(b.definitionId());
			if (b.anchorPos() != null) {
				row.x = b.anchorPos().getX();
				row.y = b.anchorPos().getY();
				row.z = b.anchorPos().getZ();
			}
			row.level = b.level();
			row.progress = b.upgradeProgress();
			Object rs = b.runtimeState();
			if (rs instanceof HarborRuntimeState h) {
				row.harborSize = h.capacity();
				row.harborShips = h.shipTemplateIds() == null ? 0 : h.shipTemplateIds().size();
				s.harborShips += row.harborShips;
				row.note = join(h.shipTemplateIds(), 6);
			} else if (rs instanceof AirportRuntimeState ap) {
				row.fighters = ap.fighters();
				row.attackers = ap.attackers();
				row.bombers = ap.bombers();
				row.fighterSize = ap.fighterCapacity();
				row.attackerSize = ap.attackerCapacity();
				row.bomberSize = ap.bomberCapacity();
				s.airportCraft += (int) (ap.fighters() + ap.attackers() + ap.bombers());
			} else if (rs instanceof ShipyardRuntimeState d) {
				row.dockComplete = d.completion();
				row.dockEmpty = d.isIdle();
				row.dockOrder = d.playerOrder();
				row.dockName = nz(d.queuedShipTemplateId());
			} else if (rs instanceof FactoryRuntimeState f && f.industryKind() != null) {
				row.industry = f.industryKind().name();
			}
			s.buildings.add(row);
		}
		return s;
	}

	private static String applyExp(ServerLevel sl, long key, AiIslandSnapshot in) {
		if (in == null) return "§c空快照";
		IslandState island = expGet(sl, key);
		if (island == null) return "§c找不到岛屿";
		island.setStatus(parseExpStatus(in.status));
		island.setStatusTicksRemaining(Math.max(0, in.timeLeft));
		island.setIslandTier(Mth.clamp(in.islandLevel, 1, 10));
		island.setMaxIslandTier(Mth.clamp(in.maxLevel, 1, 10));
		island.setFriendliness(clamp01(in.friendliness));
		island.setProductivity(clamp01(in.productivity));
		island.setDevelopment(Math.max(0, in.development));
		island.setTierProgress(Math.max(0, in.progress));
		island.setTreasury(Math.max(0, in.vault));
		island.setFood(Math.max(0, in.food));
		island.setAggressiveness(clamp01(in.aggressiveness));
		island.setAttractiveness(clamp01(in.attractiveness));
		island.setFoodResource(clamp01(in.foodResource));
		island.setOreResource(clamp01(in.oreResource));
		island.setStockpile(STOCK_BM, Math.max(0, in.buildingMaterial));
		island.setStockpile(STOCK_LUX, Math.max(0, in.luxury));
		island.setStockpile(STOCK_MP, Math.max(0, in.mechanicalParts));
		island.setStockpile(STOCK_SS, Math.max(0, in.shipSteel));
		if (in.buildings != null) {
			for (AiIslandSnapshot.Building row : in.buildings) {
				BuildingInstance b = buildingAt(island, row.key);
				if (b == null) continue;
				b.setLevel(Mth.clamp(row.level, 0, 5));
				b.setUpgradeProgress(Mth.clamp(row.progress, 0, 2));
				Object rs = b.runtimeState();
				if (rs instanceof HarborRuntimeState h) {
					h.setCapacity(Math.max(b.level(), Math.max(0, row.harborSize)));
				} else if (rs instanceof AirportRuntimeState ap) {
					ap.addFighters(row.fighters - ap.fighters());
					ap.addAttackers(row.attackers - ap.attackers());
					ap.addBombers(row.bombers - ap.bombers());
				} else if (rs instanceof ShipyardRuntimeState d) {
					d.setCompletion(Mth.clamp(row.dockComplete, 0, 1));
					if (row.dockEmpty) d.clearQueue();
				} else if (rs instanceof FactoryRuntimeState f && row.industry != null && !row.industry.isBlank()) {
					try {
						f.setIndustryKind(IslandIndustryKind.valueOf(row.industry.trim().toUpperCase(Locale.ROOT)));
					} catch (IllegalArgumentException ignored) {}
				}
			}
		}
		saveExp(sl, island);
		return "§a已写入 " + displayExp(island);
	}

	private static String actionExp(ServerLevel sl, ServerPlayer player, long key, Action action) {
		IslandState island = expGet(sl, key);
		if (island == null) return "§c找不到岛屿";
		return switch (action) {
			case REFRESH -> "§a已刷新";
			case CLIP_CARGO -> {
				double cap = cargoCap(island.islandTier());
				clipStock(island, STOCK_BM, cap);
				clipStock(island, STOCK_LUX, cap);
				clipStock(island, STOCK_MP, cap);
				clipStock(island, STOCK_SS, cap);
				saveExp(sl, island);
				yield "§a货物已按等级上限裁剪";
			}
			case STEP_UPGRADE -> {
				int n = 0;
				for (BuildingInstance b : island.buildingValues()) {
					if (b == null) continue;
					b.advanceUpgrade(1.1, 5);
					n++;
				}
				saveExp(sl, island);
				yield "§a建筑推进升级 " + n + " 座";
			}
			case ORDER_DOCK -> {
				int n = 0;
				String tpl = pickExpTemplate(island);
				for (BuildingInstance b : island.buildingValues()) {
					if (!(b.runtimeState() instanceof ShipyardRuntimeState d)) continue;
					if (tpl != null) d.queueShip(tpl, true);
					n++;
				}
				saveExp(sl, island);
				yield "§a船坞下单 " + n;
			}
			case LEVEL_UP -> {
				island.setIslandTier(Mth.clamp(island.islandTier() + 1, 1, 10));
				saveExp(sl, island);
				yield "§a岛屿等级 " + island.islandTier();
			}
			case LEVEL_DOWN -> {
				island.setIslandTier(Mth.clamp(island.islandTier() - 1, 1, 10));
				saveExp(sl, island);
				yield "§a岛屿等级 " + island.islandTier();
			}
			case FILL_CARGO -> {
				double cap = cargoCap(island.islandTier());
				island.setStockpile(STOCK_BM, cap);
				island.setStockpile(STOCK_LUX, cap);
				island.setStockpile(STOCK_MP, cap);
				island.setStockpile(STOCK_SS, cap);
				saveExp(sl, island);
				yield "§a货物已拉满 cap=" + (int) cap;
			}
			case MAX_FRIEND -> {
				island.setFriendliness(1.0);
				saveExp(sl, island);
				yield "§a友好度 1.0";
			}
			case HOSTILE -> {
				island.setFriendliness(0.30);
				saveExp(sl, island);
				yield "§e友好度 0.30（敌对）";
			}
			case FILL_VAULT -> {
				int lvl = Math.max(1, island.islandTier());
				island.setTreasury(lvl * 500 + 200 + lvl * 8000);
				saveExp(sl, island);
				yield "§a金库 " + (int) island.treasury();
			}
			case MAX_FOOD -> {
				island.setFood(Math.max(8, island.islandTier() * 4));
				saveExp(sl, island);
				yield "§a粮食 " + String.format(Locale.ROOT, "%.1f", island.food());
			}
			case MAX_ECON -> {
				island.setProductivity(1.0);
				island.setDevelopment(Math.max(island.development(), 1.2));
				island.setTierProgress(Math.max(island.tierProgress(), 0.95));
				saveExp(sl, island);
				yield "§a生产力/发展/进度已拉高";
			}
			case PEACE -> {
				island.setStatus(IslandLifecycleStatus.NORMAL);
				island.setStatusTicksRemaining(0);
				saveExp(sl, island);
				yield "§a状态 NORMAL";
			}
			case CONFLICT -> {
				island.setStatus(IslandLifecycleStatus.CONFLICT);
				island.setStatusTicksRemaining(Math.max(8, island.islandTier() * 4 + 8) * 20);
				saveExp(sl, island);
				yield "§e状态 CONFLICT";
			}
			case RECONCILE -> {
				island.setStatus(IslandLifecycleStatus.RECOVERING);
				island.setStatusTicksRemaining(Math.max(4, island.islandTier() * 2) * 20);
				saveExp(sl, island);
				yield "§e状态 RECOVERING";
			}
			case START_WAR -> {
				island.setStatus(IslandLifecycleStatus.CONFLICT);
				island.setFriendliness(Math.min(island.friendliness(), 0.30));
				island.setStatusTicksRemaining((island.islandTier() * 4 + 8) * 20);
				saveExp(sl, island);
				yield "§c已把 " + displayExp(island) + " 设为 CONFLICT（实验岛无旧版海战点 API）";
			}
			case MAX_BUILDINGS -> {
				int n = 0;
				for (BuildingInstance b : island.buildingValues()) {
					if (b == null) continue;
					b.setLevel(5);
					b.setUpgradeProgress(0);
					n++;
				}
				saveExp(sl, island);
				yield "§a建筑升满 " + n + " 座";
			}
			case FILL_AIRPORT -> {
				int n = 0;
				for (BuildingInstance b : island.buildingValues()) {
					if (!(b.runtimeState() instanceof AirportRuntimeState ap)) continue;
					ap.syncCapacityFromLevel(b.level());
					ap.addFighters(ap.fighterCapacity() - ap.fighters());
					ap.addAttackers(ap.attackerCapacity() - ap.attackers());
					ap.addBombers(ap.bomberCapacity() - ap.bombers());
					n++;
				}
				saveExp(sl, island);
				yield "§a机场补满 " + n + " 座";
			}
			case RESTOCK_HARBOR -> {
				int added = restockExpHarbor(island);
				saveExp(sl, island);
				yield "§a港口补舰 +" + added;
			}
			case CLEAR_HARBOR -> {
				int n = 0;
				for (BuildingInstance b : island.buildingValues()) {
					if (!(b.runtimeState() instanceof HarborRuntimeState h)) continue;
					List<String> ids = new ArrayList<>(h.shipTemplateIds());
					for (String id : ids) {
						if (h.removeShip(id)) n++;
					}
				}
				saveExp(sl, island);
				yield "§e港口已清空 " + n + " 艘";
			}
			case FINISH_DOCK -> {
				int n = 0;
				for (BuildingInstance b : island.buildingValues()) {
					if (!(b.runtimeState() instanceof ShipyardRuntimeState d)) continue;
					d.setCompletion(1.0);
					n++;
				}
				saveExp(sl, island);
				yield "§a船坞完工 " + n;
			}
			case RANDOM_ATTR -> {
				island.setAggressiveness(clamp01(0.35 + 0.55 * Math.random()));
				island.setAttractiveness(clamp01(0.2 + 0.6 * Math.random()));
				island.setFoodResource(clamp01(0.3 + 0.4 * Math.random()));
				island.setOreResource(clamp01(0.2 + 0.6 * Math.random()));
				island.setMaxIslandTier(3 + (int) (Math.random() * 3));
				saveExp(sl, island);
				yield "§a属性已重随";
			}
			case DEFAULT_PROPS -> {
				int lvl = Math.max(1, island.islandTier());
				island.setFriendliness(0.5);
				island.setProductivity(0.1);
				island.setDevelopment(0.3);
				island.setTierProgress(0);
				island.setTreasury(lvl * 500 + 200);
				island.setFood((0.95 + Math.random()) * lvl);
				double cap = cargoCap(lvl) * 0.4;
				island.setStockpile(STOCK_BM, cap * Math.random());
				island.setStockpile(STOCK_LUX, cap * Math.random());
				island.setStockpile(STOCK_MP, cap * Math.random());
				island.setStockpile(STOCK_SS, cap * Math.random());
				saveExp(sl, island);
				yield "§a经济/货物已重置";
			}
			case REROLL_NAME -> "§e实验岛没有独立岛名，当前 archetype=" + nz(island.archetypeId());
			case TELEPORT -> {
				Vec3 t = Vec3.atBottomCenterOf(island.corePos()).add(0, 2, 0);
				player.teleportTo(sl, t.x, t.y, t.z, player.getYRot(), player.getXRot());
				yield "§a已传送到岛屿核心";
			}
			case RESTORE_STRUCTURE -> IslandStructureRestore.enqueue(sl, player, island.corePos(),
					expCoreRange(island), nz(island.archetypeId()));
		};
	}

	private static int expCoreRange(IslandState island) {
		int r = 96;
		if (island == null) return r;
		BlockPos core = island.corePos();
		if (core == null) return r;
		try {
			for (BuildingInstance b : island.buildingValues()) {
				if (b == null || b.anchorPos() == null) continue;
				r = Math.max(r, chebyshev(core, b.anchorPos()) + 24);
			}
		} catch (Throwable ignored) {}
		return Mth.clamp(r, 64, 4096);
	}

	private static String displayExp(IslandState island) {
		if (island == null) return "?";
		String a = nz(island.archetypeId());
		return a.isBlank() ? ("岛 " + (island.id() == null ? "?" : island.id().value())) : a;
	}

	@SuppressWarnings("unchecked")
	private static Collection<IslandState> expAll(ServerLevel sl) {
		Object repo = expRepo(sl);
		if (repo == null) return List.of();
		try {
			Object all = repo.getClass().getMethod("findAll").invoke(repo);
			if (all instanceof Collection<?> c) return (Collection<IslandState>) c;
		} catch (Throwable ignored) {}
		return List.of();
	}

	private static Object expRepo(ServerLevel sl) {
		try {
			IslandLevelRuntime rt = IslandLevelRuntime.get(sl);
			for (Field f : rt.getClass().getDeclaredFields()) {
				f.setAccessible(true);
				Object v = f.get(rt);
				if (v == null) continue;
				try {
					v.getClass().getMethod("findAll");
					return v;
				} catch (NoSuchMethodException ignored) {}
			}
		} catch (Throwable ignored) {}
		return null;
	}

	private static void saveExp(ServerLevel sl, IslandState island) {
		Object repo = expRepo(sl);
		if (repo == null) return;
		try {
			for (Method m : repo.getClass().getMethods()) {
				if (!"save".equals(m.getName()) || m.getParameterCount() != 1) continue;
				m.invoke(repo, island);
				return;
			}
		} catch (Throwable ignored) {}
	}

	private static BuildingInstance buildingAt(IslandState island, long key) {
		if (island == null) return null;
		for (BuildingInstance b : island.buildingValues()) {
			if (b != null && b.anchorPos() != null && b.anchorPos().asLong() == key) return b;
		}
		return null;
	}

	private static int restockExpHarbor(IslandState island) {
		int added = 0;
		String tpl = pickExpTemplate(island);
		if (tpl == null || tpl.isBlank()) tpl = "taov_core:common_island";
		for (BuildingInstance b : island.buildingValues()) {
			if (!(b.runtimeState() instanceof HarborRuntimeState h)) continue;
			int guard = 0;
			while (h.hasRoom() && guard++ < 32) {
				if (!h.addShip(tpl)) break;
				added++;
			}
		}
		return added;
	}

	private static String pickExpTemplate(IslandState island) {
		try {
			String arch = island == null ? "" : nz(island.archetypeId());
			IslandShipdockUnit unit = TaovIslandUtils.setShipForConstruct(arch, 1, 9999);
			if (unit == null) {
				List<IslandShipdockUnit> pool = TaovIslandUtils.getShipdockShipsForIsland(arch);
				if (pool == null || pool.isEmpty()) pool = TaovIslandUtils.getShipdockPool("taov_core:common_island");
				unit = TaovIslandUtils.pickRandomElite(pool);
			}
			if (unit == null) return null;
			if (unit.namespace != null && unit.name != null) return unit.namespace + ":" + unit.name;
			return unit.name;
		} catch (Throwable t) {
			return null;
		}
	}

	private static IslandLifecycleStatus parseExpStatus(String raw) {
		if (raw == null) return IslandLifecycleStatus.NORMAL;
		String u = raw.trim().toUpperCase(Locale.ROOT);
		if ("RECONCILING".equals(u) || "RECONCILE".equals(u)) u = "RECOVERING";
		if ("CONDEMN".equals(u)) u = "COLLAPSING";
		try {
			return IslandLifecycleStatus.valueOf(u);
		} catch (IllegalArgumentException e) {
			return IslandLifecycleStatus.NORMAL;
		}
	}

	private static String shortType(String def) {
		if (def == null) return "?";
		String u = def.toLowerCase(Locale.ROOT);
		if (u.contains("harbor")) return "HARBOR";
		if (u.contains("airport")) return "AIRPORT";
		if (u.contains("shipyard") || u.contains("shipdock")) return "SHIPYARD";
		if (u.contains("factory") || u.contains("industrial")) return "FACTORY";
		if (u.contains("arsenal")) return "ARSENAL";
		if (u.contains("barrack")) return "BARRACK";
		if (u.contains("trade")) return "TRADE_CENTER";
		int i = def.indexOf(':');
		return i >= 0 ? def.substring(i + 1).toUpperCase(Locale.ROOT) : def.toUpperCase(Locale.ROOT);
	}

	private static void clipStock(IslandState island, String key, double cap) {
		island.setStockpile(key, Math.min(island.stockpile(key), cap));
	}

	private static double cargoCap(int level) {
		return Math.max(1, level) * 10 + 5;
	}

	private static int chebyshev(BlockPos a, BlockPos b) {
		if (a == null || b == null) return Integer.MAX_VALUE;
		return Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getZ() - b.getZ()));
	}

	private static double clamp01(double v) {
		return Mth.clamp(v, 0.0, 1.0);
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	private static String join(List<String> ids, int max) {
		if (ids == null || ids.isEmpty()) return "";
		StringBuilder sb = new StringBuilder();
		int n = Math.min(max, ids.size());
		for (int i = 0; i < n; i++) {
			if (sb.length() > 0) sb.append(',');
			sb.append(ids.get(i));
		}
		if (ids.size() > n) sb.append("…");
		return sb.toString();
	}

	public enum Action {
		REFRESH, CLIP_CARGO, STEP_UPGRADE, ORDER_DOCK, LEVEL_UP, LEVEL_DOWN,
		FILL_CARGO, MAX_FRIEND, HOSTILE, FILL_VAULT, MAX_FOOD, MAX_ECON,
		PEACE, CONFLICT, RECONCILE, START_WAR,
		MAX_BUILDINGS, FILL_AIRPORT, RESTOCK_HARBOR, CLEAR_HARBOR, FINISH_DOCK,
		RANDOM_ATTR, DEFAULT_PROPS, REROLL_NAME, TELEPORT, RESTORE_STRUCTURE
	}
}
