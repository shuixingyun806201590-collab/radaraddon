package com.yourname.radaraddon.munitions;

import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovTeamUtils;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.valkyrienskies.core.api.ships.ServerShip;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * 核弹（核航弹 / 核巡航）对 TAOV：强制胜利结算（保留宣战时的占领/立国后果）、
 * 无战区时的岛威慑、范围内 AI 船击沉。不拆方块。
 * 0.6 / 0.7 字段差异走反射，避免 NoSuchFieldError。
 */
public final class TaovNukeStrike {

	private static final String MOD = "taov_core";
	private static final double SHIP_RANGE = 100.0;
	private static final double PLAYER_RANGE = 400.0;
	private static final double RACK_OWNER_RANGE = 96.0;
	private static final double ISLAND_RANGE_MIN = 128.0;
	private static final double BUILDING_DAMAGE = 0.55;
	private static final int DETERRENCE_SUPPORT = 200;

	private static final String NBT_OWNER = "radaraddon_nuke_owner";


	private TaovNukeStrike() {}

	public static boolean isNuclearAirbomb(@Nullable Entity entity) {
		if (entity == null) return false;
		String n = entity.getClass().getName().toLowerCase();
		return n.contains("nuclearbombtanshe");
	}

	/** 核航弹、舰载核巡航、地面核巡航。 */
	public static boolean isNuclearWarhead(@Nullable Entity entity) {
		if (entity == null) return false;
		String n = entity.getClass().getName().toLowerCase();
		return n.contains("nuclear") && n.contains("tanshe");
	}

	public static void onNuclearBomb(LevelAccessor world, double x, double y, double z, @Nullable Entity bomb) {
        onNuclearBomb(world,x,y,z,bomb,bomb==null?UUID.randomUUID():bomb.getUUID());
    }

    public static void onNuclearBomb(LevelAccessor world,double x,double y,double z,@Nullable Entity bomb,UUID detonationId) {
		onNuclearBomb(world, x, y, z, bomb, detonationId, AiNukeTag.ai(bomb), AiNukeTag.node(bomb));
	}

	/** aiNuke / aiNode: the bomb's AiNukeTag marks (passed in so a detonation after the entity is gone still knows them). */
	public static void onNuclearBomb(LevelAccessor world, double x, double y, double z, @Nullable Entity bomb, UUID detonationId, boolean aiNuke, boolean aiNode) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) return;
		if (!ModList.get().isLoaded(MOD)) return;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;

        // Independent AI settlement identity; nearby other bombs are not duplicates.
        UUID event = UUID.nameUUIDFromBytes((detonationId
                + ":nuclear-ai").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!com.yourname.radaraddon.destruction.WeaponDestructionService.get(sl).claimTerminal(event)) return;

		Vec3 at = new Vec3(x, y, z);
		if (aiNuke) {
			com.yourname.radaraddon.campaign.DispatchWire.report(sl,"nuclear","nuke:"+detonationId,
					aiNode?"敌方核弹机":"对地攻击机",at,"核弹起爆，冲击波已抵达战区");
			// GA-7, user 10-25 "只算爆炸，不记到玩家头上": the ground-attack AI's nuke credits no player (actorOf would take the nearest one), settles
			// no TAOV battle / island and sinks no AI ships; only one aimed at a campaign node (GaDriver.nukeAt) strikes the campaign: the
			// stronghold's nuke mission is lost and its node rebuilds later (CZ-1, user 10-25), never CampaignNuke's permanent ruin
			if (aiNode) {
				try {
					com.yourname.radaraddon.campaign.CampaignFront.nukeHit(sl, at);
				} catch (Throwable t) {
					com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon/nuke] AI node strike failed", t);
				}
			}
			return;
		}
		ServerPlayer actor = actorOf(sl, bomb, at);
		com.yourname.radaraddon.campaign.DispatchCombat.nuclear(sl,detonationId,bomb,at,TaovHeBlast.aiNukeScale(bomb));
		String actorTeam = playerDataKey(actor);
		// Campaign nodes are blocks and virtual units: the nuke's TAOV settlement below never touched them (user 10-20).
		try {
			java.util.UUID owner = actor != null ? actor.getUUID() : com.yourname.radaraddon.campaign.CampaignCombat.owner(bomb);
			com.yourname.radaraddon.campaign.CampaignNuke.strike(sl, event, at, owner, TaovHeBlast.aiNukeScale(bomb));
		} catch (Throwable t) {
			com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon/nuke] campaign strike failed", t);
		}

		try {
			Object battle = battleContaining(sl, at);
			if (battle instanceof TaovBattleData b) {
				String team = rewardTeam(b, actorTeam);
				boolean occupy = hasPoliticalWin(b);
				finishBattle(sl, b, team, actor);
				TaovIslandStatsData linked = islandOfBattle(sl, b);
				if (linked != null) {
					afterBattleIsland(sl, linked, team, actor, occupy);
				}
				return;
			}

			TaovIslandStatsData island = nearestAiIsland(sl, at, actorTeam);
			if (island != null) {
				String[] reward = { actorTeam };
				boolean[] occupy = { false };
				boolean hadBattle = finishBattlesForIsland(sl, island, actorTeam, actor, reward, occupy);
				afterBattleIsland(sl, island, reward[0], actor, occupy[0]);
				if (!hadBattle) {
					payoutIndemnity(sl, island, reward[0]);
				}
				return;
			}

			sinkAiShips(sl, at, actorTeam, actor, new AABB(at, at).inflate(SHIP_RANGE * TaovHeBlast.aiNukeScale(bomb)));
		} catch (Throwable t) {
			System.err.println("[radaraddon/nuke] strike failed: " + t.getClass().getSimpleName() + " " + t.getMessage());
		}
	}


	/** 挂架投弹时记下 owner，爆炸时 {@link #playerDataKey} 才能对上 TAOV 团队存档。 */
	public static void stampDropOwner(Entity bomb, LevelAccessor world, double x, double y, double z) {
		if (bomb == null || !(world instanceof ServerLevel sl) || sl.isClientSide()) return;
		ServerPlayer owner = null;
		if (bomb instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer sp) {
			owner = sp;
		}
		if (owner == null) {
			owner = nearestPlayer(sl, new Vec3(x, y, z), RACK_OWNER_RANGE);
		}
		if (owner == null) return;
		if (bomb instanceof Projectile projectile) {
			projectile.setOwner(owner);
		}
		bomb.getPersistentData().putUUID(NBT_OWNER, owner.getUUID());
	}

	private static ServerPlayer actorOf(ServerLevel sl, @Nullable Entity bomb, Vec3 at) {
		if (bomb instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer sp) {
			return sp;
		}
		if (bomb != null && bomb.getPersistentData().hasUUID(NBT_OWNER)) {
			UUID id = bomb.getPersistentData().getUUID(NBT_OWNER);
			ServerPlayer byId = sl.getServer() == null ? null : sl.getServer().getPlayerList().getPlayer(id);
			if (byId != null) return byId;
		}
		return nearestPlayer(sl, at, PLAYER_RANGE);
	}

	@Nullable
	private static ServerPlayer nearestPlayer(ServerLevel sl, Vec3 at, double range) {
		ServerPlayer best = null;
		double bestD = range * range;
		for (ServerPlayer p : sl.players()) {
			double d = p.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	@Nullable
	private static String playerDataKey(@Nullable ServerPlayer player) {
		if (player == null) return null;
		try {
			String key = TaovTeamUtils.getPlayerDataKey(player);
			return key == null || key.isBlank() ? null : key;
		} catch (Throwable t) {
			return null;
		}
	}

	/**
	 * 作者约定：结算 key 必须是 {@link TaovTeamUtils#getPlayerDataKey}。
	 * 宣战战区优先用当时写进 {@code battle.team} 的那个 key，避免高空投弹找不到人。
	 */
	@Nullable
	private static String rewardTeam(TaovBattleData battle, @Nullable String actorTeam) {
		if (boolField(battle, "withTeam")) {
			Object stored = fieldValue(battle, "team");
			if (stored instanceof String s && !s.isBlank()) return s;
		}
		if (actorTeam != null && !actorTeam.isBlank()) return actorTeam;
		Object stored = fieldValue(battle, "team");
		if (stored instanceof String s && !s.isBlank()) return s;
		return topContributor(battle);
	}

	@Nullable
	private static String topContributor(TaovBattleData battle) {
		if (battle == null || battle.battleContributions == null || battle.battleContributions.isEmpty()) {
			return null;
		}
		String best = null;
		double bestV = Double.NEGATIVE_INFINITY;
		for (Map.Entry<String, Double> e : battle.battleContributions.entrySet()) {
			if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) continue;
			if (e.getValue() > bestV) {
				bestV = e.getValue();
				best = e.getKey();
			}
		}
		return best;
	}

	private static Object battleContaining(ServerLevel sl, Vec3 at) {
		try {
			Optional<TaovBattleData> hit = TaovBattleUtils.getBattleAt(sl, at);
			if (hit.isPresent()) return hit.get();
		} catch (Throwable ignored) {
		}
		try {
			TaovBattleStorage storage = TaovBattleStorage.get(sl);
			for (TaovBattleData battle : storage.getMap().values()) {
				if (battle == null || battle.pos == null) continue;
				int range = Math.max(1, battle.range);
				int dist = Math.max(
						Math.abs(battle.pos.getX() - (int) Math.floor(at.x)),
						Math.abs(battle.pos.getZ() - (int) Math.floor(at.z)));
				if (dist < range) return battle;
				AABB box = TaovBattleUtils.getBattleAABB(battle);
				if (box == null) continue;
				if (box.contains(at)) return battle;
				if (at.x >= box.minX && at.x <= box.maxX && at.z >= box.minZ && at.z <= box.maxZ) {
					return battle;
				}
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static boolean battleTargetsIsland(TaovBattleData battle, TaovIslandStatsData island) {
		if (battle == null || island == null || island.pos == null) return false;
		long islandKey = island.pos.asLong();
		if (longField(battle, "island") == islandKey) return true;
		Object raw = fieldValue(battle, "winConsequences");
		if (raw instanceof List<?> list) {
			for (Object c : list) {
				if (c != null && longField(c, "islandKey") == islandKey) return true;
			}
		}
		long factionId = longField(island, "faction");
		if (factionId == 0L || longField(battle, "faction") != factionId) return false;
		if (battle.pos == null) return true;
		double dx = battle.pos.getX() - island.pos.getX();
		double dz = battle.pos.getZ() - island.pos.getZ();
		double reach = Math.max(2600.0, Math.max(island.affectRange, battle.range) + 800.0);
		return dx * dx + dz * dz <= reach * reach;
	}

	private static TaovIslandStatsData islandOfBattle(ServerLevel sl, TaovBattleData battle) {
		TaovIslandStatsStorage islands = TaovIslandStatsStorage.get(sl);
		long islandKey = longField(battle, "island");
		if (islandKey == 0L) {
			Object raw = fieldValue(battle, "winConsequences");
			if (raw instanceof List<?> list) {
				for (Object c : list) {
					long k = longField(c, "islandKey");
					if (k != 0L) {
						islandKey = k;
						break;
					}
				}
			}
		}
		if (islandKey != 0L) {
			TaovIslandStatsData data = islands.get(islandKey);
			if (data != null) return data;
		}
		long factionId = longField(battle, "faction");
		if (factionId != 0L) {
			TaovIslandStatsData byFaction = islandOfFaction(sl, factionId, battle.pos);
			if (byFaction != null) return byFaction;
		}
		return nearestAiIsland(sl, Vec3.atCenterOf(battle.pos), null);
	}

	private static boolean finishBattlesForIsland(ServerLevel sl, TaovIslandStatsData island, @Nullable String team,
												  @Nullable ServerPlayer actor, @Nullable String[] rewardOut,
												  @Nullable boolean[] occupyOut) {
		TaovBattleStorage storage = TaovBattleStorage.get(sl);
		List<TaovBattleData> copy = new ArrayList<>(storage.getMap().values());
		boolean any = false;
		for (TaovBattleData battle : copy) {
			if (battle == null || !battleTargetsIsland(battle, island)) continue;
			String reward = rewardTeam(battle, team);
			if (reward != null && rewardOut != null && rewardOut.length > 0) {
				rewardOut[0] = reward;
			}
			if (occupyOut != null && occupyOut.length > 0 && hasPoliticalWin(battle)) {
				occupyOut[0] = true;
			}
			finishBattle(sl, battle, reward, actor);
			any = true;
		}
		return any;
	}

	private static void finishBattle(ServerLevel sl, TaovBattleData battle, @Nullable String team,
									 @Nullable ServerPlayer actor) {
		if (team != null) {
			if (battle.battleContributions == null) {
				battle.battleContributions = new HashMap<>();
			} else {
				battle.battleContributions.clear();
			}
			battle.battleContributions.put(team, Math.max(1.0, (double) battle.strength));
			Object stored = fieldValue(battle, "team");
			if (!(stored instanceof String s) || s.isBlank()) {
				setField(battle, "team", team);
			}
		} else if (battle.battleContributions == null) {
			battle.battleContributions = new HashMap<>();
		}
		battle.progress = Math.max(battle.progress, 1.05);

		int lootBefore = vaultSnapshot(sl, team);
		TaovBattleStorage storage = TaovBattleStorage.get(sl);
		try {
			TaovBattleUtils.onBattleComplete(battle, sl);
		} catch (Throwable t) {
			System.err.println("[radaraddon/nuke] onBattleComplete: " + t.getMessage());
		}
		dropBattle(battle, storage);
		markDirty(storage);
		if (team != null && vaultSnapshot(sl, team) <= lootBefore) {
			TaovIslandStatsData island = islandOfBattle(sl, battle);
			if (island != null) payoutIndemnity(sl, island, team);
		}
		AABB box = null;
		try {
			box = TaovBattleUtils.getBattleAABB(battle);
		} catch (Throwable ignored) {
		}
		sinkAiShips(sl, Vec3.atCenterOf(battle.pos), team, actor, box);
	}

	private static void dropBattle(TaovBattleData battle, TaovBattleStorage storage) {
		if (battle == null || battle.pos == null || storage == null) return;
		long id = battle.pos.asLong();
		try {
			if (!storage.contains(id)) return;
		} catch (Throwable ignored) {
		}
		try {
			storage.remove(id);
		} catch (Throwable ignored) {
		}
		try {
			Class.forName("com.verr1.taov.network.TaovNetworks")
					.getMethod("syncBattleRemove", long.class)
					.invoke(null, id);
		} catch (Throwable ignored) {
		}
	}

	private static boolean hasPoliticalWin(TaovBattleData battle) {
		Object raw = fieldValue(battle, "winConsequences");
		if (!(raw instanceof List<?> list) || list.isEmpty()) return false;
		for (Object c : list) {
			if (isPoliticalConsequence(c)) return true;
		}
		return false;
	}

	private static void afterBattleIsland(ServerLevel sl, TaovIslandStatsData island, @Nullable String team,
										  @Nullable ServerPlayer actor, boolean occupyWin) {
		if (occupyWin) {
			double reach = Math.max(SHIP_RANGE, Math.max(island.affectRange, island.range) + 80.0);
			sinkAiShips(sl, Vec3.atCenterOf(island.pos), team, actor, new AABB(island.pos).inflate(reach, 200.0, reach));
			return;
		}
		deterIsland(sl, island, team, actor);
	}

	private static boolean isPoliticalConsequence(@Nullable Object consequence) {
		if (consequence == null) return false;
		String cls = consequence.getClass().getName().toLowerCase();
		if (cls.contains("originatefaction") || cls.contains("islandindependent") || cls.contains("islandtransfer")) {
			return true;
		}
		Object id = invoke(consequence, "typeId");
		if (!(id instanceof String s) || s.isBlank()) {
			id = invoke(consequence, "getId");
		}
		if (!(id instanceof String type) || type.isBlank()) return false;
		String n = type.toLowerCase();
		return n.contains("originate_faction") || n.contains("island_independent") || n.contains("island_transfer");
	}

	private static int vaultSnapshot(ServerLevel sl, @Nullable String team) {
		if (team == null) return 0;
		try {
			TaovTeamVaultData data = TaovTeamVaultStorage.get(sl).getOrCreate(team);
			int n = data.vault;
			if (data.loots != null) {
				for (Integer v : data.loots.values()) {
					if (v != null) n += v;
				}
			}
			return n;
		} catch (Throwable t) {
			return 0;
		}
	}

	private static TaovIslandStatsData nearestAiIsland(ServerLevel sl, Vec3 at, @Nullable String team) {
		TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(sl);
		TaovIslandStatsData best = null;
		double bestD = Double.MAX_VALUE;
		for (TaovIslandStatsData island : storage.getMap().values()) {
			if (island == null || island.pos == null) continue;
			if (ownsIsland(sl, island, team)) continue;
			int affect = island.affectRange;
			int range = island.range;
			double reach = Math.max(ISLAND_RANGE_MIN, Math.max(affect, range));
			double dx = island.pos.getX() + 0.5 - at.x;
			double dz = island.pos.getZ() + 0.5 - at.z;
			double d = Math.sqrt(dx * dx + dz * dz);
			if (d <= reach && d < bestD) {
				bestD = d;
				best = island;
			}
		}
		return best;
	}

	private static boolean ownsIsland(ServerLevel sl, TaovIslandStatsData island, @Nullable String team) {
		if (team == null) return false;
		try {
			Object stats = TaovPlayerStatsStorage.get(sl).getOrCreate(team);
			if (boolField(stats, "isMetropolitan")) {
				long ally = longField(stats, "allyFactionId");
				long fac = longField(island, "faction");
				if (ally != 0L && ally == fac) return true;
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	private static void deterIsland(ServerLevel sl, TaovIslandStatsData island, @Nullable String team,
									@Nullable ServerPlayer actor) {
		captureHarborShip(sl, island, team);
		grantRelationSupport(sl, team, DETERRENCE_SUPPORT);
		damageSimBuildings(sl, island);
		cutProduction(island);
		markDirty(TaovIslandStatsStorage.get(sl));

		double reach = Math.max(SHIP_RANGE, Math.max(island.affectRange, island.range) + 80.0);
		sinkAiShips(sl, Vec3.atCenterOf(island.pos), team, actor, new AABB(island.pos).inflate(reach, 200.0, reach));
	}

	private static void grantRelationSupport(ServerLevel sl, @Nullable String team, int amount) {
		if (team == null || amount == 0) return;
		try {
			TaovPlayerStatsStorage store = TaovPlayerStatsStorage.get(sl);
			TaovPlayerStatsData stats = store.getOrCreate(team);
			Object cur = fieldValue(stats, "relationSupport");
			int now = cur instanceof Number n ? n.intValue() : 0;
			setField(stats, "relationSupport", now + amount);
			markDirty(store);
		} catch (Throwable ignored) {
		}
	}

	/** 从被炸岛港口/船坞随机抽一艘，放进团队编制 {@code reserved}（指挥电台召唤 AI 友军用）。 */
	private static void captureHarborShip(ServerLevel sl, TaovIslandStatsData island, @Nullable String team) {
		if (team == null) return;
		AIVehicleUnit vehicle = takeRandomHarborVehicle(sl, island);
		if (vehicle == null) return;
		addToTeamReserved(sl, team, vehicle);
	}

	@Nullable
	private static AIVehicleUnit takeRandomHarborVehicle(ServerLevel sl, TaovIslandStatsData island) {
		List<HarborSlot> slots = new ArrayList<>();
		collectClassicHarborSlots(island, slots);
		collectExperimentalHarborSlots(sl, island, slots);
		if (slots.isEmpty()) return null;
		HarborSlot slot = slots.get(ThreadLocalRandom.current().nextInt(slots.size()));
		return slot.take();
	}

	private static void collectClassicHarborSlots(TaovIslandStatsData island, List<HarborSlot> out) {
		if (island.buildings == null) return;
		for (BuildingData building : island.buildings.values()) {
			if (!(building instanceof HarborBuildingData harbor) || harbor.harbor == null) continue;
			List<IslandShipdockUnit> ships = harbor.harbor;
			for (int i = 0; i < ships.size(); i++) {
				IslandShipdockUnit unit = ships.get(i);
				if (unit == null || "empty".equals(unit.namespace)) continue;
				out.add(new HarborSlot(() -> {
					if (!ships.remove(unit)) return null;
					return unit.toAIVehicle();
				}));
			}
		}
	}

	private static void collectExperimentalHarborSlots(ServerLevel sl, TaovIslandStatsData island, List<HarborSlot> out) {
		Object target = findExperimentalIsland(sl, island);
		if (target == null) return;
		Object buildings = invoke(target, "buildingValues");
		if (!(buildings instanceof Collection<?> list)) return;
		for (Object building : list) {
			if (building == null) continue;
			Object rs = invoke(building, "runtimeState");
			if (rs == null) continue;
			Object ids = invoke(rs, "shipTemplateIds");
			if (ids instanceof List<?> raw) {
				for (int i = 0; i < raw.size(); i++) {
					Object id = raw.get(i);
					if (!(id instanceof String sid) || sid.isBlank()) continue;
					final int idx = i;
					out.add(new HarborSlot(() -> {
						if (idx >= raw.size()) return null;
						Object removed = raw.remove(idx);
						String template = removed instanceof String s ? s : sid;
						return resolveTemplateVehicle(island, template);
					}));
				}
			}
			Object queued = invoke(rs, "queuedShipTemplateId");
			if (queued instanceof String qid && !qid.isBlank()) {
				out.add(new HarborSlot(() -> {
					tryInvoke(rs, "clearQueue");
					return resolveTemplateVehicle(island, qid);
				}));
			}
		}
	}

	@Nullable
	private static AIVehicleUnit resolveTemplateVehicle(TaovIslandStatsData island, String templateId) {
		AIVehicleUnit named = findVehicleByTemplateId(templateId);
		if (named != null) return named;
		return pickIslandPoolShip(island);
	}

	@Nullable
	private static AIVehicleUnit findVehicleByTemplateId(String templateId) {
		if (templateId == null || templateId.isBlank()) return null;
		String name = templateId;
		int colon = templateId.indexOf(':');
		if (colon >= 0 && colon + 1 < templateId.length()) name = templateId.substring(colon + 1);
		try {
			Map<String, List<AIVehicleUnit>> view = AIVehicleUnitList.view();
			if (view == null) return null;
			for (List<AIVehicleUnit> units : view.values()) {
				if (units == null) continue;
				for (AIVehicleUnit unit : units) {
					if (unit == null) continue;
					if (name.equalsIgnoreCase(unit.name)
							|| templateId.equalsIgnoreCase(unit.name)
							|| templateId.equalsIgnoreCase(unit.namespace + ":" + unit.name)) {
						return copyVehicle(unit);
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	@Nullable
	private static AIVehicleUnit pickIslandPoolShip(TaovIslandStatsData island) {
		List<?> pool = null;
		try {
			Class<?> utils = Class.forName("com.verr1.taov.util.TaovIslandUtils");
			String structure = island.islandStructure;
			try {
				pool = (List<?>) utils.getMethod("getShipdockShipsForIsland", String.class).invoke(null, structure);
			} catch (Throwable ignored) {
			}
			if (pool == null || pool.isEmpty()) {
				try {
					pool = (List<?>) utils.getMethod("getShipdockPool", String.class).invoke(null, structure);
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable ignored) {
		}
		if (pool == null || pool.isEmpty()) {
			try {
				pool = AIVehicleUnitList.get("taov_core:common_island");
			} catch (Throwable ignored) {
			}
		}
		if (pool == null || pool.isEmpty()) {
			try {
				pool = AIVehicleUnitList.get("taov_core:common_ship");
			} catch (Throwable ignored) {
			}
		}
		if (pool == null || pool.isEmpty()) return null;
		Object picked = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
		if (picked instanceof IslandShipdockUnit unit) return unit.toAIVehicle();
		if (picked instanceof AIVehicleUnit unit) return copyVehicle(unit);
		return null;
	}

	private static AIVehicleUnit copyVehicle(AIVehicleUnit src) {
		return new AIVehicleUnit(
				src.namespace, src.name, src.vehicleType, src.strengthReference,
				src.profession, src.weight, src.generateDistance);
	}

	private static void addToTeamReserved(ServerLevel sl, String team, AIVehicleUnit vehicle) {
		try {
			Class<?> storeCls = Class.forName("com.verr1.taov.foundation.data.TaovTeamShipdockStorage");
			Object store = storeCls.getMethod("get", ServerLevel.class).invoke(null, sl);
			Object data = store.getClass().getMethod("getOrCreate", String.class).invoke(store, team);
			Object reserved = fieldValue(data, "reserved");
			if (!(reserved instanceof List<?>)) return;
			int max = Integer.MAX_VALUE;
			try {
				Object cfg = Class.forName("com.verr1.taov.Config").getField("MAX_TEAM_SHIPDOCK").get(null);
				Object val = cfg.getClass().getMethod("get").invoke(cfg);
				if (val instanceof Number n) max = n.intValue();
			} catch (Throwable ignored) {
			}
			if (((List<?>) reserved).size() > max) return;
			@SuppressWarnings("unchecked")
			List<Object> list = (List<Object>) reserved;
			list.add(vehicle);
			markDirty(store);
		} catch (Throwable ignored) {
		}
	}

	private static final class HarborSlot {
		private final Supplier<AIVehicleUnit> take;

		private HarborSlot(Supplier<AIVehicleUnit> take) {
			this.take = take;
		}

		@Nullable
		private AIVehicleUnit take() {
			try {
				return take.get();
			} catch (Throwable t) {
				return null;
			}
		}
	}

	private static void cutProduction(TaovIslandStatsData island) {
		if (island.properties != null) {
			island.properties.productivity = Math.max(0.05, island.properties.productivity * 0.45);
			island.properties.development = Math.max(0.03, island.properties.development * 0.55);
		}
		if (island.buildings != null) {
			island.buildings.values().forEach(b -> {
				if (b != null && b.level > 1) {
					b.level = Math.max(1, b.level - 1);
					b.progress = 0.0;
				}
			});
		}
	}

	private static void payoutIndemnity(ServerLevel sl, TaovIslandStatsData island, @Nullable String team) {
		if (team == null) return;
		Object vaultHolder = island.properties;
		Object vaultVal = fieldValue(vaultHolder, "vault");
		if (!(vaultVal instanceof Number)) {
			Object faction = factionOf(sl, island);
			vaultHolder = fieldValue(faction, "factionProperties");
			vaultVal = fieldValue(vaultHolder, "vault");
		}
		int vault = vaultVal instanceof Number n ? n.intValue() : 0;
		int indemnity = (int) Math.min(vault * 0.5, 5000.0);
		if (indemnity > 0) {
			setField(vaultHolder, "vault", Math.max(0, vault - indemnity));
			TaovTeamVaultStorage teams = TaovTeamVaultStorage.get(sl);
			TaovTeamVaultData data = teams.getOrCreate(team);
			data.vault += indemnity;
			markDirty(teams);
		}
		int level = island.properties == null ? 1 : Math.max(1, island.properties.islandLevel);
		int loot = Math.max(1, level * 2);
		String pool = "taov_core:chests/islands/" + island.islandStructure + "/level_" + level;
		TaovTeamVaultStorage teams = TaovTeamVaultStorage.get(sl);
		TaovTeamVaultData data = teams.getOrCreate(team);
		if (data.loots == null) data.loots = new HashMap<>();
		data.loots.merge(pool, loot, Integer::sum);
		markDirty(teams);
		markDirty(TaovIslandStatsStorage.get(sl));
		Object faction = factionOf(sl, island);
		if (faction != null) {
			try {
				Class<?> storeCls = Class.forName("com.verr1.taov.foundation.data.islands.TaovFactionStorage");
				markDirty(storeCls.getMethod("get", ServerLevel.class).invoke(null, sl));
			} catch (Throwable ignored) {
			}
		}
	}

	@Nullable
	private static Object factionOf(ServerLevel sl, TaovIslandStatsData island) {
		long id = longField(island, "faction");
		if (id == 0L) return null;
		try {
			Class<?> storeCls = Class.forName("com.verr1.taov.foundation.data.islands.TaovFactionStorage");
			Object store = storeCls.getMethod("get", ServerLevel.class).invoke(null, sl);
			return store.getClass().getMethod("get", long.class).invoke(store, id);
		} catch (Throwable t) {
			return null;
		}
	}

	@Nullable
	private static Object findExperimentalIsland(ServerLevel sl, TaovIslandStatsData island) {
		try {
			Class<?> runtimeCls = Class.forName("com.verr1.taov.experimental_island.runtime.IslandLevelRuntime");
			Object runtime = runtimeCls.getMethod("get", ServerLevel.class).invoke(null, sl);
			if (runtime == null) return null;
			Collection<?> islands = experimentalIslands(runtime);
			Object target = null;
			double best = 96.0;
			BlockPos coreWanted = island.pos;
			for (Object st : islands) {
				Object core = invoke(st, "corePos");
				if (!(core instanceof BlockPos pos)) continue;
				double d = Math.hypot(pos.getX() - coreWanted.getX(), pos.getZ() - coreWanted.getZ());
				if (d < best) {
					best = d;
					target = st;
				}
			}
			if (target == null) {
				Method findAt = runtimeCls.getMethod("findIslandAt", BlockPos.class);
				Object opt = findAt.invoke(runtime, island.pos);
				if (opt instanceof Optional<?> o) target = o.orElse(null);
			}
			return target;
		} catch (Throwable t) {
			return null;
		}
	}

	private static void damageSimBuildings(ServerLevel sl, TaovIslandStatsData island) {
		try {
			Object target = findExperimentalIsland(sl, island);
			if (target == null) return;

			Object status = enumValue("com.verr1.taov.experimental_island.domain.IslandLifecycleStatus", "RECOVERING");
			if (status != null) invoke(target, "setStatus", status);
			invoke(target, "setStatusTicksRemaining", 20);
			try {
				Method setProd = target.getClass().getMethod("setProductivity", double.class);
				Object cur = invoke(target, "productivity");
				double p = cur instanceof Number n ? n.doubleValue() : 1.0;
				setProd.invoke(target, Math.max(0.05, p * 0.45));
			} catch (Throwable ignored) {
			}
			try {
				Method setDev = target.getClass().getMethod("setDevelopment", double.class);
				Object cur = invoke(target, "development");
				double d = cur instanceof Number n ? n.doubleValue() : 1.0;
				setDev.invoke(target, Math.max(0.03, d * 0.55));
			} catch (Throwable ignored) {
			}

			Object buildings = invoke(target, "buildingValues");
			if (!(buildings instanceof Collection<?> list)) return;
			for (Object b : list) {
				if (b == null) continue;
				try {
					b.getClass().getMethod("markDamaged", double.class).invoke(b, BUILDING_DAMAGE);
				} catch (Throwable ignored) {
				}
				try {
					Object rs = invoke(b, "runtimeState");
					if (rs != null) {
						try {
							rs.getClass().getMethod("clearQueue").invoke(rs);
						} catch (Throwable ignored) {
						}
						try {
							Object q = invoke(rs, "shipTemplateIds");
							if (q instanceof Collection<?> c) c.clear();
						} catch (Throwable ignored) {
						}
					}
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable ignored) {
		}
	}

	private static Collection<?> experimentalIslands(Object runtime) {
		try {
			for (Field f : runtime.getClass().getDeclaredFields()) {
				f.setAccessible(true);
				Object v = f.get(runtime);
				if (v == null) continue;
				try {
					Method findAll = v.getClass().getMethod("findAll");
					Object all = findAll.invoke(v);
					if (all instanceof Collection<?> c) return c;
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable ignored) {
		}
		return List.of();
	}

	private static int sinkAiShips(ServerLevel sl, Vec3 at, @Nullable String team, @Nullable ServerPlayer actor,
								   @Nullable AABB limit) {
		AABB area = limit != null ? limit : new AABB(at, at).inflate(SHIP_RANGE);
		int n = 0;
		for (Object ship : VsPhysics.allShips(sl)) {
			long id = VsPhysics.shipId(ship);
			if (id <= 0L || !AiCombatMass.isTaovAi(id)) continue;
			if (ArenaTeamRegistry.sideOfShipRaw(id) != ArenaSide.NONE) continue;
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			boolean hit = box != null && box.intersects(area);
			if (!hit) {
				Vec3 pos = VsPhysics.worldPos(ship);
				if (pos == null || !area.contains(pos)) {
					if (limit != null || pos == null || pos.distanceToSqr(at) > SHIP_RANGE * SHIP_RANGE) continue;
				}
			}
			Object board = blackboardOf(ship);
			if (isFriendlyAi(board)) continue;
			stampContribution(board, team);
			AiCombatMass.sinkNow(sl, id, VsPhysics.mass(ship));
			if (!forceNormalSink(sl, ship, id, board, at)) {
				notifyDestroy(sl, board, id, at);
				scheduleDiscard(sl, id);
			}
			n++;
		}
		return n;
	}

	/** 走 AIManager 质量击沉：战区记账、generateLoots、坠毁、延迟 discard。不立刻 /cai kill。 */
	private static boolean forceNormalSink(ServerLevel sl, Object ship, long id, @Nullable Object board, Vec3 at) {
		if (!(ship instanceof ServerShip ss)) return false;
		try {
			AIBlockNetwork net = AIBlockNetwork.getOrCreate(ss);
			Class<?> mgrCls = Class.forName("com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity");
			Method forEach = net.getClass().getMethod("forEachObject", Class.class, java.util.function.Consumer.class);
			final boolean[] ran = {false};
			forEach.invoke(net, mgrCls, (java.util.function.Consumer<Object>) mgr -> {
				if (ran[0] || mgr == null) return;
				ran[0] = true;
				tryInvoke(mgr, "kickAll");
				try {
					Method clear = mgrCls.getMethod("clearPlayerOn",
							org.valkyrienskies.core.api.ships.ServerShip.class, ServerLevel.class);
					clear.invoke(null, ss, sl);
				} catch (Throwable ignored) {
				}
				tryInvoke(mgr, "sendDestructionMessage", AIDestroyType.NO_MASS);
				tryGenerateLoots(mgr, board, sl);
				if (!tryInvoke(mgr, "scheduleCrash")) {
					scheduleDiscard(sl, id);
				}
			});
			return ran[0];
		} catch (Throwable t) {
			return false;
		}
	}

	private static void tryGenerateLoots(Object mgr, @Nullable Object board, ServerLevel sl) {
		if (board != null && tryInvoke(mgr, "generateLoots", board)) return;
		Object nums = invoke(mgr, "lootNums");
		int n = nums instanceof Number num ? Math.max(1, num.intValue()) : 1;
		tryInvoke(mgr, "generateLoots", n, sl, true);
	}

	private static void scheduleDiscard(ServerLevel sl, long id) {
		if (sl.getServer() == null) {
			AiCombatMass.discardAi(sl, id);
			return;
		}
		int when = sl.getServer().getTickCount() + 120;
		sl.getServer().tell(new TickTask(when, () -> AiCombatMass.discardAi(sl, id)));
	}

	private static boolean tryInvoke(Object o, String name, Object... args) {
		if (o == null || name == null) return false;
		Class<?> c = o.getClass();
		while (c != null) {
			for (Method m : c.getDeclaredMethods()) {
				if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
				Class<?>[] pts = m.getParameterTypes();
				boolean ok = true;
				for (int i = 0; i < pts.length; i++) {
					if (args[i] == null) {
						if (pts[i].isPrimitive()) {
							ok = false;
							break;
						}
						continue;
					}
					if (!box(pts[i]).isInstance(args[i]) && !pts[i].isAssignableFrom(args[i].getClass())) {
						ok = false;
						break;
					}
				}
				if (!ok) continue;
				try {
					m.setAccessible(true);
					m.invoke(o, args);
					return true;
				} catch (Throwable ignored) {
				}
			}
			c = c.getSuperclass();
		}
		return false;
	}

	private static Class<?> box(Class<?> t) {
		if (t == int.class) return Integer.class;
		if (t == long.class) return Long.class;
		if (t == boolean.class) return Boolean.class;
		if (t == double.class) return Double.class;
		if (t == float.class) return Float.class;
		return t;
	}

	private static Object blackboardOf(Object ship) {
		try {
			if (!(ship instanceof ServerShip ss)) return null;
			return AIBlockNetwork.getOrCreate(ss).getAttachedData().get(TaovAISpawningUtils.AI_INFO);
		} catch (Throwable t) {
			return null;
		}
	}

	private static boolean isFriendlyAi(@Nullable Object board) {
		if (board == null) return false;
		if (board instanceof AIVehicleBlackboard bb) {
			return bb.isFriendly || boolField(board, "hired");
		}
		return boolField(board, "isFriendly") || boolField(board, "hired");
	}

	private static void stampContribution(@Nullable Object board, @Nullable String team) {
		if (board == null || team == null) return;
		try {
			if (board instanceof AIVehicleBlackboard bb) {
				if (bb.contribution == null) bb.contribution = new HashMap<>();
				bb.contribution.merge(team, 1.0e6, Double::sum);
				return;
			}
			Object map = fieldValue(board, "contribution");
			if (map instanceof Map<?, ?> raw) {
				@SuppressWarnings("unchecked")
				Map<Object, Object> contrib = (Map<Object, Object>) raw;
				Object cur = contrib.get(team);
				double next = (cur instanceof Number n ? n.doubleValue() : 0.0) + 1.0e6;
				contrib.put(team, next);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void notifyDestroy(ServerLevel sl, @Nullable Object board, long shipId, Vec3 at) {
		if (!(board instanceof AIVehicleBlackboard bb)) return;
		try {
			TaovBattleUtils.updateDestruction(bb, AIDestroyType.NO_MASS, sl, shipId, BlockPos.containing(at));
			return;
		} catch (Throwable ignored) {
		}
		try {
			Method three = TaovBattleUtils.class.getMethod("updateDestruction",
					AIVehicleBlackboard.class, AIDestroyType.class, ServerLevel.class);
			three.invoke(null, bb, AIDestroyType.NO_MASS, sl);
		} catch (Throwable ignored) {
		}
	}

	private static TaovIslandStatsData islandOfFaction(ServerLevel sl, long factionId, BlockPos near) {
		TaovIslandStatsData best = null;
		double bestD = Double.MAX_VALUE;
		for (TaovIslandStatsData island : TaovIslandStatsStorage.get(sl).getMap().values()) {
			if (island == null) continue;
			if (longField(island, "faction") != factionId) continue;
			double d = island.pos.distSqr(near);
			if (d < bestD) {
				bestD = d;
				best = island;
			}
		}
		return best;
	}

	private static void markDirty(Object saved) {
		if (saved == null) return;
		try {
			saved.getClass().getMethod("setDirty").invoke(saved);
			return;
		} catch (Throwable ignored) {
		}
		invoke(saved, "m_77762_");
	}

	private static long longField(Object o, String name) {
		Object v = fieldValue(o, name);
		return v instanceof Number n ? n.longValue() : 0L;
	}

	private static boolean boolField(Object o, String name) {
		Object v = fieldValue(o, name);
		return v instanceof Boolean b && b;
	}

	@Nullable
	private static Object fieldValue(Object o, String name) {
		if (o == null) return null;
		try {
			Field f = o.getClass().getField(name);
			return f.get(o);
		} catch (Throwable ignored) {
		}
		try {
			Field f = o.getClass().getDeclaredField(name);
			f.setAccessible(true);
			return f.get(o);
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static void setField(Object o, String name, Object value) {
		if (o == null) return;
		try {
			Field f = o.getClass().getField(name);
			f.set(o, value);
			return;
		} catch (Throwable ignored) {
		}
		try {
			Field f = o.getClass().getDeclaredField(name);
			f.setAccessible(true);
			f.set(o, value);
		} catch (Throwable ignored) {
		}
	}

	@Nullable
	private static Object invoke(Object o, String name, Object... args) {
		if (o == null) return null;
		try {
			for (Method m : o.getClass().getMethods()) {
				if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
				return m.invoke(o, args);
			}
		} catch (Throwable ignored) {
		}
		return null;
	}

	@Nullable
	private static Object enumValue(String cls, String name) {
		try {
			Class<?> c = Class.forName(cls);
			return Enum.valueOf(c.asSubclass(Enum.class), name);
		} catch (Throwable t) {
			return null;
		}
	}
}
