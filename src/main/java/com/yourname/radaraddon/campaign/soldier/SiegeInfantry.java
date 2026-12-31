package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignCitySiege;
import com.yourname.radaraddon.campaign.CityCorps;
import com.yourname.radaraddon.campaign.CampaignContestGround;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignNuke;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;
import com.yourname.radaraddon.campaign.CampaignUnit;
import com.yourname.radaraddon.campaign.contest.ContestGroundPlan;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeTally;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * PL-016 S8: the siege's infantry, server side, plugged into the siege through {@link SoldierSource}
 * (CampaignCitySiege.infantry, a SiegeInfantrySource; CampaignCitySiege itself is the siege session's and is not edited here).
 * Keeps its own register of live soldiers per town slot (filled as soldiers join / leave the level: no level-wide entity scans);
 * once a second takes the director's squads off CampaignCitySiege.infantryOrders and spawns them in the town under the cap
 * (SoldierRoster / SoldierSquads); tells soldiers where the campaign's tanks drive (SoldierYield). A soldier lives only while its
 * town is besieged (CampaignCitySiege.besieged) and city_siege is on; the siege's end(town) clears a town, city_siege off
 * clears every town here (the siege's tick returns early then). Server thread; static state cleared on level unload. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SiegeInfantry {
    /**
     * Spawn at least this far from every player (blocks, horizontal), first try farther; never where no player is within REACH.
     * Leave eight blocks inside the AI sleep radius. Distant orders stay queued until a player approaches.
     */
    static final double SPAWN_FAR = 48, SPAWN_MIN = 32, REACH = SoldierPathBudget.ASLEEP - 8;
    /** Towns whose first soldiers this run are already logged (siege order to first spawn, seconds). */
    private static final Set<Integer> FIRST = new java.util.HashSet<>();
    /** Players this close to the squad's target count as "in town" for the squad size. */
    static final double IN_TOWN = 250;
    static final int TRIES = 18;
    static final double SPAWN_SPREAD = 18;
    /** A town whose sectors the siege has not handed over yet keeps its order this long before it is dropped (ticks). */
    static final int WAIT_SECTORS = 20 * 20;

    private static final Map<Integer, Set<SiegeSoldier>> BY_TOWN = new HashMap<>();
    /** Each besieged town's sectors as the siege last passed them to count() (the spawner needs them). */
    private static final Map<Integer, SiegeSectors> SECTORS = new HashMap<>();
    /**
     * User 11-06 ("还是看不到啊", status: every sector 敌方 0): a squad that found no place (no player within REACH of its sector - a
     * capital is ~500 m across, the players stand in one sector while the garrison is ordered into all of them) was dropped for good,
     * so the outer sectors never had defenders. Such squads wait here, per town, and are tried again every RETRY ticks until a
     * player comes near; gone when the town's siege ends. Not saved (like the soldiers).
     */
    private static final Map<Integer, java.util.ArrayDeque<CampaignSiegeInfantryOrder>> WAITING = new HashMap<>();
    static final int WAITING_MAX = 16;
    static final int RETRY = 5 * 20;
    private static volatile List<double[]> tanks = List.of();
    // Outside both city slots and stronghold keys. Transient like the soldiers themselves.
    private static boolean testTown(int town) {
        return town==RemoteSquads.FIELD || SquadTemplate.testOffset(ContestGroundPlan.SOLDIER_BASE-town);
    }
    private static boolean enabled;
    private static final Random RNG = new Random();
    private static int squads;

    private SiegeInfantry() {}

    // ---------------- register ----------------

    static int nextRemote(){return ++squads;}
    static void reserve(int id){if(id>0 && id<Integer.MAX_VALUE-1)squads=Math.max(squads,id);}
    static void resume(SiegeSoldier s){
        reserve(s.squad);
        SoldierSquad q=SQUADS.computeIfAbsent(s.squad,k->new SoldierSquad(k,s.town,-1,s.goalX,s.goalZ));
        // RemoteSquads registers the whole group before resuming it. A second wake is not reinforcement.
        q.size=Math.max(q.size,aliveInSquad(s.town,s.squad));
        q.smokeSpent|=s.smokeSpent;
        s.smokeSpent=q.smokeSpent;
        if(!s.hasGoal){q.forcePick=true; q.lastPick=Long.MIN_VALUE/2;}
    }
    static void joined(SiegeSoldier s) {
        if (s.town() < 0) return;
        BY_TOWN.computeIfAbsent(s.town(), z -> new LinkedHashSet<>()).add(s);
    }

    static void left(SiegeSoldier s) {
        s.motion.cancel(s);
        var q=squad(s);
        if(q!=null){q.relay.remove(s.member);q.claims.release(s.member);q.leanClaims.release(s.member);}
        Set<SiegeSoldier> set = BY_TOWN.get(s.town());
        if (set != null && set.remove(s) && set.isEmpty() && testTown(s.town())) clear(s.town());
    }

    /** Live soldiers of a town (read-only view). */
    public static Collection<SiegeSoldier> of(int town) {
        Set<SiegeSoldier> set = BY_TOWN.get(town);
        return set == null ? Collections.emptySet() : Collections.unmodifiableSet(set);
    }

    /** SOLDIER-4D2a: every campaign soldier of every town (read only; the player's soldiers look for targets here). */
    public static boolean present(net.minecraft.server.level.ServerLevel level,java.util.function.Predicate<SiegeSoldier> test){
        for(var group:BY_TOWN.values())for(var s:group)
            if(s.level()==level && s.isAlive() && test.test(s))return true;
        return false;
    }

    static List<SiegeSoldier> everyone() {
        List<SiegeSoldier> out = new ArrayList<>();
        for (Set<SiegeSoldier> set : BY_TOWN.values()) out.addAll(set);
        return out;
    }

    public static int alive(int town,CityCorps corps){
        int n=0;
        for(SiegeSoldier s:of(town))if(s.isAlive() && s.corps==corps)n++;
        return n;
    }

    public static int aliveOrder(int town,int order){
        int n=0;
        for(SiegeSoldier s:of(town))if(s.isAlive() && s.rosterOrder==order)n++;
        return n;
    }

    public static int alive(int town) {
        int n = 0;
        for (SiegeSoldier s : of(town)) if (s.isAlive()) n++;
        return n;
    }

    /** city_siege is on and the soldier runtime has run (cheap guard for event hooks). */
    static boolean enabledNow() {
        return enabled && !BY_TOWN.isEmpty();
    }

    /** The soldier's town is still under siege with city_siege on; CZ-G: a stronghold's soldier, while its wave is being fought. */
    static boolean wanted(ServerLevel l, SiegeSoldier s) {
        if (testTown(s.town())) return l.dimension()==Level.OVERWORLD;
        if (ContestGroundPlan.isSoldierKey(s.town())) return CampaignContestGround.wantsSoldiers(l, ContestGroundPlan.siteOfSoldier(s.town()));
        return enabled && s.town() >= 0 && CampaignCitySiege.besieged(s.town());
    }

    // ---------------- SiegeInfantrySource (through SoldierSource) ----------------

    static boolean available(ServerLevel l, int town) {
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(l) || SoldierContent.SOLDIER==null)return false;
        var city=CampaignCitySiege.battle(town);
        if(city!=null)return city.foe.strength<com.yourname.radaraddon.campaign.siege.SiegeCommander.LIMIT;
        return alive(town)+com.yourname.radaraddon.campaign.RegionOrders.remote(l,null,town)<CampaignCitySiege.limit(l,town);
    }

    /** Each live soldier into the tally, in the sector polygon it stands in (ground from loaded chunks only). */
    static void count(ServerLevel l, int town, SiegeSectors sec, SiegeTally tally) {
        if (sec == null) return;
        SECTORS.put(town, sec);
        if(CampaignNuke.phase(l,town)==1){
            // First count after a pre-fallout save was loaded may still have outstanding orders.
            if(BY_TOWN.containsKey(town)||WAITING.containsKey(town)||SEEN.contains(town))suppress(l,town);
        }else if (SEEN.add(town) && CampaignCitySiege.battle(town)==null) resume(l, town, sec);
        for(FriendlySoldier s:FriendGroup.all(l)){
            if(!s.isAlive()||s.bleedingOut()||s.idle||s.isPassenger()||!s.onGround()||s.squad<0)continue;
            tally.player(sec,s.getX(),s.getY(),s.getZ(),ground(l,s.getX(),s.getY(),s.getZ()),false);
        }
        for (SiegeSoldier s : of(town)) {
            if (!s.isAlive() || s.bleedingOut() || s.isPassenger() || !s.onGround() || s.squad<0) continue;
            tally.enemy(sec, s.getX(), s.getY(), s.getZ(), ground(l, s));
        }
    }

    /** Soldiers of the town within range of a non-exempt player. */
    static int contact(ServerLevel l, int town, double range) {
        CampaignSavedData d = CampaignSavedData.get(l);
        int n = 0;
        for (SiegeSoldier s : of(town)) {
            if (!s.isAlive()) continue;
            for (ServerPlayer p : SoldierPlayers.of(l)) {
                if (CampaignIntel.exempt(d, p)) continue;
                var w = SoldierPlayers.at(l, p);   // SOLDIER-FIX1: cached, in-world checked
                if (w != null && w.distanceToSqr(s.position()) <= range * range) { n++; break; }
            }
        }
        return n;
    }

    private static int ground(ServerLevel l, SiegeSoldier s) {
        return ground(l, s.getX(), s.getY(), s.getZ());
    }

    /**
     * Ground height under a point; its own height when the chunk is not loaded. As CampaignCitySiege.ground, except that it asks
     * getChunkNow where that asks isLoaded(BlockPos) (which also says "not loaded" outside the build height): differs only for a
     * point above / below the world (review L2).
     */
    static int ground(ServerLevel l, double px, double py, double pz) {
        int x = Mth.floor(px), z = Mth.floor(pz);
        if (l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return Mth.floor(py);
        return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    // ---------------- once a second ----------------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        ServerLevel l = server == null ? null : server.getLevel(Level.OVERWORLD);
        if (l == null || l.getGameTime() % 20 != 3 || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if(com.yourname.radaraddon.eventplatform.EventPlatform.continent(l))return;
        enabled = CampaignCitySiege.enabled(d);
        if (!enabled) {
            // the siege's tick returns early with city_siege off and never calls end(): clear here
            if (!BY_TOWN.isEmpty() || !SECTORS.isEmpty() || !REINFORCEMENTS.isEmpty()) clearAll();
            return;
        }
        tanks = lanes(l, d);
        WAITING.entrySet().removeIf(entry -> entry.getValue().isEmpty() || alive(entry.getKey()) >= CampaignCitySiege.limit(l,entry.getKey()));
        CampaignCitySiege.infantryOrders.removeIf(o -> CampaignCitySiege.battle(o.town)!=null || CampaignCitySiege.limit(l,o.town) == 0);
        // SOLDIER-4A: spark baseline helper - the peak rays per tick over the last second (debug switch only)
        if (SiegeSoldier.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] rays peak/tick {} (budget {}), soldiers {}", SoldierPathBudget.peakRays(), SoldierPathBudget.RAYS_PER_TICK, countAlive());
        List<CampaignSiegeInfantryOrder> dropped = new ArrayList<>();
        int spawned = 0;
        for (CampaignSiegeInfantryOrder o : SoldierRoster.take(CampaignCitySiege.infantryOrders, d.clock, SoldierRoster.ORDER_TTL, dropped)) {
            if (!CampaignCitySiege.besieged(o.town)) { dropped.add(o); continue; }
            if (spawned >= SoldierRoster.PER_SECOND) { CampaignCitySiege.infantryOrders.addLast(o); continue; }   // a burst (opening garrison): next second
            SiegeSectors sec = SECTORS.get(o.town);
            if (sec == null) {
                // the siege counts before it orders, so this is rare: wait a little for the sectors, then drop
                if (d.clock - o.at < WAIT_SECTORS) CampaignCitySiege.infantryOrders.addLast(o); else dropped.add(o);
                continue;
            }
            if (!spawnSquad(l, o, sec, false)) park(o);
            spawned += SquadTemplate.forOrder(o.kind)!=null ? SoldierRoster.PER_SECOND : 1;
        }
        if (l.getGameTime() % RETRY == 3) retryWaiting(l, spawned);
        objectives(l, l.getGameTime());
        for (CampaignSiegeInfantryOrder o : dropped)
            RadarAddonMod.LOGGER.info("[Siege] town {} infantry order x{} -> sector {} not spawned (stale / town not besieged)", o.town, o.count, o.sector);
    }

    /** Keeps a squad that found no place for a later try (at most WAITING_MAX a town; the oldest goes first when full). */
    private static void park(CampaignSiegeInfantryOrder o) {
        java.util.ArrayDeque<CampaignSiegeInfantryOrder> q = WAITING.computeIfAbsent(o.town, t -> new java.util.ArrayDeque<>());
        if (q.size() >= WAITING_MAX) q.pollFirst();
        q.addLast(o);
        RadarAddonMod.LOGGER.info("[Siege] town {} infantry x{} -> sector {} waits for a player within {} m ({} waiting)", o.town, o.count, o.sector, (int) REACH, q.size());
    }

    /** The waiting squads, under the same per-second cap as new orders; a town no longer besieged forgets its own. */
    private static void retryWaiting(ServerLevel l, int spawned) {
        for (Integer town : new ArrayList<>(WAITING.keySet())) {
            java.util.ArrayDeque<CampaignSiegeInfantryOrder> q = WAITING.get(town);
            SiegeSectors sec = SECTORS.get(town);
            if (q == null || q.isEmpty() || !CampaignCitySiege.besieged(town) || alive(town) >= CampaignCitySiege.limit(l,town)) { WAITING.remove(town); continue; }
            if (sec == null) continue;
            for (int n = q.size(); n > 0 && spawned < SoldierRoster.PER_SECOND; n--) {
                CampaignSiegeInfantryOrder o = q.pollFirst();
                if (!spawnSquad(l, o, sec, true)) q.addLast(o);
                spawned += SquadTemplate.forOrder(o.kind)!=null ? SoldierRoster.PER_SECOND : 1;
            }
        }
    }

    /** True when the squad is done (spawned, or the town is full); false when it found no place (the caller keeps it). */
    private static boolean spawnSquad(ServerLevel l, CampaignSiegeInfantryOrder o, SiegeSectors sec, boolean retry) {
        int room = CampaignCitySiege.limit(l,o.town) - alive(o.town) - com.yourname.radaraddon.campaign.RegionOrders.remote(l,null,o.town);
        if (room <= 0 || o.sector < 0 || o.sector >= sec.zones.size()) return true;
        room=Math.min(room,RemoteSquads.CITY_LIMIT-RemoteSquads.cityAlive(l,o.town));
        if(room<=0)return false;
        List<ServerPlayer> near = new ArrayList<>();
        boolean flying = false;
        CampaignSavedData d = CampaignSavedData.get(l);
        // SOLDIER-FIX1 (TK-004): world positions (a seated player's raw position is in the shipyard); a player whose position
        // cannot be put in the world is skipped
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (CampaignIntel.exempt(d, p)) continue;
            var w = SoldierPlayers.at(l, p);
            if (w == null || Math.hypot(w.x - o.x, w.z - o.z) > IN_TOWN + REACH) continue;
            near.add(p);
            if (CampaignIntel.airborne(l, p)) flying = true;
        }
        int players = SoldierWhere.count(SoldierPlayers.points(l, near), o.x, o.z, IN_TOWN);
        boolean vehicles = false;
        for (ServerPlayer p : near) if (CampaignIntel.playerShip(p) != 0 && !CampaignIntel.airborne(l, p)) vehicles = true;
        SquadTemplate template = SquadTemplate.forOrder(o.kind);
        var defense=CampaignCitySiege.defense(l,o.town);
        if(defense!=null){
            var corps=defense.owner(o.kind);
            if(corps==null || template==null || Math.min(room,CampaignCitySiege.room(l,o.town,corps,template))<template.size())return true;
        }
        if(defense==null && template==null && o.kind==0 && !flying && !vehicles && room>=5){
            template=SquadTemplate.common(squads);
            o=new CampaignSiegeInfantryOrder(o.town,template.order,template.roster(0).length,o.sector,o.x,o.z,o.at);
        }
        // Preserve complete special squads. Small remaining vacancies use the ordinary five-member roster.
        if (template != null && template.roster(0).length > room) {
            o = new CampaignSiegeInfantryOrder(o.town,0,o.count,o.sector,o.x,o.z,o.at);
            template = null;
        }
        if(near.isEmpty() && template!=null && defense!=null){
            var point=sec.zones.get(o.sector);
            return com.yourname.radaraddon.campaign.RegionOrders.defend(l,o.town,new Vec3(point.x+.5,point.level,point.z+.5),template);
        }
        int[] kinds = template != null ? template.roster(0) : java.util.Arrays.copyOf(
                SoldierSquads.compose(SiegeStrength.SQUAD,flying,vehicles), Math.min(room,SiegeStrength.SQUAD));
        int squad = ++squads;
        int[] why = new int[WHY.length];
        BlockPos at = kinds.length == 0 ? null : spawnPoint(l, o.town, sec, o.sector, near, why);
        if (kinds.length == 0) {
            RadarAddonMod.LOGGER.info("[Siege] town {} infantry squad {}: none spawned -> sector {} (town full: {} alive)", o.town, squad, o.sector, alive(o.town));
            return true;
        } else if (at == null) {
            if (retry) return false;   // still no place: quiet, it keeps waiting
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < WHY.length; i++) if (why[i] > 0) s.append(s.length() == 0 ? "" : ", ").append(WHY[i]).append(' ').append(why[i]);
            RadarAddonMod.LOGGER.warn("[Siege] town {} infantry squad {}: no spawn place for {} -> sector {} ({} players near; tries turned down: {})",
                    o.town, squad, java.util.Arrays.toString(kinds), o.sector, near.size(), s);
        } else {
            int[][] cells = spawnCells(l, new SoldierWorld(l), at, kinds.length, sec, SoldierPlayers.points(l, near));
            if (cells == null || !placeSquad(l, o, kinds, squad, cells, at.getY())) return false;
            int made = kinds.length;
            long waited = Math.max(0, CampaignSavedData.get(l).clock - o.at) / 20;
            RadarAddonMod.LOGGER.info("[Siege] town {} infantry squad {}: {} of {} spawned {} from sector {} -> sector {} at {} ({} alive in town) {} s after its order{} (players {} in town, flying {}, vehicles {})", o.town, squad, made,
                    kinds.length, java.util.Arrays.toString(kinds), sec.at(at.getX(),at.getZ()), o.sector, at.toShortString(), alive(o.town), waited, retry ? " (had waited for a player)" : "", players, flying, vehicles);
            SiegeStrength wave = REINFORCEMENTS.get(o.town);
            if (wave != null) for (int i=0; i<made; i++) wave.joined();
            if (FIRST.add(o.town))
                RadarAddonMod.LOGGER.info("[Siege] town {} first soldiers on the ground {} s after they were ordered (the garrison is ordered when the siege begins)", o.town, waited);
            return true;
        }
        return false;
    }

    /** SOLDIER-2b: each besieged town's memory of where a player was last known, and the search spreading from it. */
    private static final Map<Integer, SoldierSearch> SEARCH = new HashMap<>();
    /** Squads search the town's memory when it is this close to them (blocks). */
    static final double SEARCH_REACH = 128;

    /** The town's memory if it has one (no new entry), for readers. */
    static SoldierSearch searchOf(int town) {
        return SEARCH.get(town);
    }

    static SoldierSearch search(int town) {
        return SEARCH.computeIfAbsent(town, t -> new SoldierSearch());
    }

    /** A soldier saw a player at (x, z): the town's memory starts afresh there (squads near it converge or search it later). */
    static void sighted(SiegeSoldier s, double x, double z, long now) {
        if (s.town >= 0) search(s.town).sighting(x, z, now);
    }

    /** GV-21 shared vision: a defender tank of the town sees a player at (x, z) - the town's memory takes it as a sighting. */
    public static void reported(int town, double x, double z, long now) {
        if (town >= 0) search(town).sighting(x, z, now);
    }

    /** A soldier stands here: the search cells round it are searched. */
    static void visited(SiegeSoldier s) {
        SoldierSearch m = SEARCH.get(s.town);
        if (m != null) m.visit(s.getX(), s.getZ());
    }

    /** The next spot for a soldier of a searching squad, or null. */
    static net.minecraft.world.phys.Vec3 searchSpot(SiegeSoldier s, long now) {
        SoldierSquad q = squad(s);
        SoldierSearch m = SEARCH.get(s.town);
        if (q == null || !q.searching || m == null) return null;
        double[] c = m.assign(s.getId(), s.getX(), s.getZ(), now);
        return c == null ? null : new net.minecraft.world.phys.Vec3(c[0], s.getY(), c[1]);
    }

    /** A loud sound at (x, z) heard by any soldier of a besieged town within `radius`: that town's memory takes it. */
    static void heard(ServerLevel l, double x, double z, double radius, long now) {
        for (Map.Entry<Integer, Set<SiegeSoldier>> e : BY_TOWN.entrySet()) {
            if (!CampaignCitySiege.besieged(e.getKey())) continue;
            boolean near = false;
            for (SiegeSoldier s : e.getValue()) if (s.isAlive() && Math.hypot(s.getX() - x, s.getZ() - z) <= radius) { near = true; break; }
            if (near && search(e.getKey()).heard(x, z, now))
                RadarAddonMod.LOGGER.debug("[Siege] town {} soldiers heard something at {} {}", e.getKey(), (int) x, (int) z);
        }
    }

    /** SOLDIER-3: a soldier fell; its squad remembers the killer's spot (or the soldier's own, killer unknown) for a trade. */
    static void down(SiegeSoldier s, net.minecraft.world.entity.Entity killer, long now) {
        SoldierSquad q = squad(s);
        if (q == null) return;
        s.motion.cancel(s);
        s.motion.incident(s,now,35);
        // SOLDIER-FIX1 (TK-004): a real player killer's world position; any other killer's (a TAOV AI seat, a hull's gun) only if it
        // is in the world. Unknown -> the soldier's own spot, nothing for the town's memory.
        boolean player = killer instanceof ServerPlayer sp && !FarCoordEntityGuard.isForgeFakePlayer(sp);
        net.minecraft.world.phys.Vec3 at = null;
        if (player) at = SoldierPlayers.at((ServerLevel) s.level(), (ServerPlayer) killer);
        else if (killer != null) {
            var k = killer.position();
            if (SoldierWhere.inWorld(k.x, k.z)) at = k;
        }
        boolean known = at != null;
        if (!known) at = s.position();
        q.tradeX = at.x;
        q.tradeY = at.y;
        q.tradeZ = at.z;
        q.tradeAt = now;
        q.tradeKnown = known;   // SOLDIER-4B1: a fall-back runs away from a real killer's spot only
        q.tradeSoldier = known && killer instanceof SoldierMob;   // SOLDIER-4B3: trade offsets only against a soldier
        q.relay.remove(s.member);
        q.claims.release(s.member);
        q.leanClaims.release(s.member);
        if (player && known) sighted(s, at.x, at.z, now);
        // SOLDIER-4A #5 / #11: the nearest squad mate within 24 blocks calls "man down" (no slower fire: user 11-17)
        List<SiegeSoldier> mates = new ArrayList<>();
        for (SiegeSoldier o : of(s.town)) if (o != s && o.isAlive() && o.squad == s.squad) mates.add(o);
        double[] dist = new double[mates.size()];
        for (int i = 0; i < dist.length; i++) dist[i] = mates.get(i).distanceTo(s);
        for(var mate:mates)mate.noticeLoss(s);
        int i = SoldierShout.nearestWithin(dist, SoldierShout.MAN_DOWN_RANGE);
        if (i >= 0 && q.shout(SoldierShout.MAN_DOWN, now)) mates.get(i).shout(SoldierShout.MAN_DOWN, now);
    }

    static int countAlive() {
        int n = 0;
        for (Set<SiegeSoldier> set : BY_TOWN.values()) for (SiegeSoldier s : set) if (s.isAlive()) n++;
        return n;
    }

    /** SOLDIER-4A: any soldier alive (threat events return at once otherwise). */
    static boolean anyAlive() {
        for (Set<SiegeSoldier> set : BY_TOWN.values()) for (SiegeSoldier s : set) if (s.isAlive()) return true;
        return false;
    }

    /** SOLDIER-4A #15: a blast at a world point: every squad with a living member within 24 blocks (3-D) ducks; its leader calls ARTY. */
    static void blast(ServerLevel l, net.minecraft.world.phys.Vec3 w, long now, String via) {
        Map<Integer, List<SiegeSoldier>> hit = new HashMap<>();
        for (Set<SiegeSoldier> set : BY_TOWN.values())
            for (SiegeSoldier s : set)
                if (s.isAlive() && SoldierThreats.blastHits(s.getX() - w.x, s.getY() + 0.9 - w.y, s.getZ() - w.z)) hit.computeIfAbsent(s.squad, k -> new ArrayList<>()).add(s);
        for (Map.Entry<Integer, List<SiegeSoldier>> e : hit.entrySet()) {
            SoldierSquad q = SQUADS.get(e.getKey());
            if (q == null) continue;
            for(var member:e.getValue()){member.motion.blast(member,now);member.motion.incident(member,now,12);}
            boolean fresh = q.duck.blast(now, w.x, w.y, w.z);
            if (SiegeSoldier.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] blast at {} {} {} via {} -> squad {} duck until {} (fresh {})", (int) w.x, (int) w.y, (int) w.z, via, q.id, q.duck.until, fresh);
            if (fresh) call(q, e.getValue(), null, SoldierShout.ARTY, now);
        }
    }

    /** SOLDIER-4A: the squad calls a line (rate-checked) through one member - who, else its leader. */
    static void call(SoldierSquad q, java.util.Collection<? extends SoldierBody> members, SoldierBody who, int line, long now) {
        if (who == null) for (SoldierBody s : members) if (s.mob().isAlive() && (who == null || s.member() < who.member())) who = s;
        if (who != null && q.shout(line, now)) who.shout(line, now);
    }

    /** SOLDIER-2: squad state (bounding turns, objective) by squad number. */
    private static final Map<Integer, SoldierSquad> SQUADS = new HashMap<>();

    /** The soldier's squad state, or null (a test squad, a squad already pruned). */
    static SoldierSquad squad(SiegeSoldier s) {
        return SQUADS.get(s.squad);
    }

    /**
     * SOLDIER-2 (user 11-09 "目标驱动"): every SoldierObjective.REPICK ticks each squad picks its sector - one the players are
     * taking (players in it, not theirs yet), nearest first, else the sector it was ordered to - and its members' points follow
     * (seed + formation offset). Squads with nobody left are dropped.
     */
    public static void applyRegion(ServerLevel level,int town) {
        for(SiegeSoldier s:of(town)) {
            SoldierSquad q=squad(s);
            if(q==null || s.level()!=level || !s.isAlive() || q.skipPick(level.getGameTime())) continue;
            Vec3 point=RegionSquads.goal(level,"S"+q.id,s.getY());
            if(point==null)continue;
            double[] off=SoldierSquads.offset(s.member,SoldierSquads.MAX);
            q.goalX=point.x; q.goalZ=point.z; q.route=null;
            q.forcePick=true; q.lastPick=Long.MIN_VALUE/2;
            s.goalX=point.x+off[0]; s.goalZ=point.z+off[1]; s.hasGoal=true;
        }
    }

    private static void objectives(ServerLevel l, long now) {
        SQUADS.values().removeIf(q -> !testTown(q.town) && !CampaignCitySiege.besieged(q.town));
        Map<Integer, List<SiegeSoldier>> members = new HashMap<>();
        for (Set<SiegeSoldier> set : BY_TOWN.values()) for (SiegeSoldier s : set) if (s.isAlive()) members.computeIfAbsent(s.squad, k -> new ArrayList<>()).add(s);
        SQUADS.keySet().removeIf(id -> !members.containsKey(id) && now - SQUADS.get(id).lastPick > 1200);
        List<ServerPlayer> players = SoldierPlayers.of(l);
        for (SoldierSquad q : SQUADS.values()) {
            if (testTown(q.town)) continue;
            List<SiegeSoldier> m = members.get(q.id);
            SiegeSectors sec = SECTORS.get(q.town);
            // SOLDIER-4B1: falling back / holding the fall-back point - before the patrol and the REPICK gate; no pick meanwhile
            boolean back = m != null && !m.isEmpty() && sec != null && fallBack(l, q, m, sec, now);
            var city=CampaignCitySiege.battle(q.town);
            if(city!=null && sec!=null && m!=null && !m.isEmpty()){
                SoldierThreatEvents.air(l,q,m,now);
                if(back)continue;
                var aim=CampaignCitySiege.squadGoal(q.town,false,q.id);
                if(aim==null)continue;
                int next=city.foe.target(q.id);
                if(!q.samePick(next,m.get(0).hasGoal)){
                    if(q.objective!=next)q.route=null;
                    q.objective=next;
                    q.goalX=aim.x;q.goalZ=aim.z;
                    q.lastPick=now;q.forcePick=false;
                    for(var s:m){
                        double[] off=SoldierSquads.offset(s.member,Math.max(m.size(),SoldierSquads.MIN));
                        s.goalX=aim.x+off[0];s.goalZ=aim.z+off[1];s.hasGoal=true;
                    }
                }
                if(next>=0)patrolAndSearch(q,m,sec,now);
                continue;
            }
            boolean grouped=RegionSquads.goal(l,"S"+q.id,0)!=null;
            if (!back && !grouped && m != null && !m.isEmpty() && sec != null) patrolAndSearch(q, m, sec, now);
            if (m != null && !m.isEmpty()) SoldierThreatEvents.air(l, q, m, now);   // SOLDIER-4A #14
            if (back || grouped) continue;
            if (m == null || m.isEmpty() || sec == null || now - q.lastPick < SoldierObjective.REPICK) continue;
            q.lastPick = now;
            int n = sec.zones.size();
            int[] holder = new int[n], inside = new int[n];
            double[] dist = new double[n];
            double cx = 0, cz = 0;
            for (SiegeSoldier s : m) { cx += s.getX(); cz += s.getZ(); }
            cx /= m.size();
            cz /= m.size();
            for (int i = 0; i < n; i++) {
                holder[i] = CampaignCitySiege.holder(q.town, i);
                if (!CampaignCitySiege.quietSector(q.town,i)) inside[i]=1;
                dist[i] = Math.hypot(sec.zones.get(i).x - cx, sec.zones.get(i).z - cz);
            }
            for (ServerPlayer p : players) {
                if (CampaignIntel.exempt(CampaignSavedData.get(l), p)) continue;
                // SOLDIER-FIX1: world position, and the siege's own capture rule (SiegeTally.sectorOf: near the ground, not aboard an aircraft)
                var w = SoldierPlayers.at(l, p);
                if (w == null) continue;
                int at = com.yourname.radaraddon.campaign.siege.SiegeTally.sectorOf(sec, w.x, w.y, w.z, ground(l, w.x, w.y, w.z), CampaignIntel.airborne(l, p));
                if (at >= 0) inside[at]++;
            }
            int pick = SoldierObjective.counter(holder, inside, dist, q.ordered, q.id, sec.touch);
            // Remote defenders can wake without an order while every sector is quiet.
            if (pick < 0 && q.forcePick && !m.get(0).hasGoal) {
                pick = sec.at(Mth.floor(cx), Mth.floor(cz));
                if (pick < 0) for (int i = 0; i < n; i++) if (pick < 0 || dist[i] < dist[pick]) pick = i;
            }
            if (pick < 0 || pick >= n || q.samePick(pick, m.get(0).hasGoal)) continue;
            q.forcePick = false;   // SOLDIER-4B1: back from the fall-back point - the goals are written again
            q.objective = pick;
            q.route = null;   // a new sector: a new patrol loop
            q.goalX = sec.zones.get(pick).x + .5;
            q.goalZ = sec.zones.get(pick).z + .5;
            for (SiegeSoldier s : m) {
                double[] off = SoldierSquads.offset(s.member, Math.max(m.size(), SoldierSquads.MIN));
                s.goalX = q.goalX + off[0];
                s.goalZ = q.goalZ + off[1];
                s.hasGoal = true;
            }
            RadarAddonMod.LOGGER.debug("[Siege] town {} squad {} objective -> sector {}", q.town, q.id, pick);
        }
    }

    /**
     * SOLDIER-4B1 (PL-022 #10): a squad that has lost more than half its men in a fight falls back about 24 blocks away from the
     * threat (the real killer's spot, else the latest own sighting of a member) to a standable point in town, the member nearest
     * the threat throwing a smoke toward it and the leader calling "fall back!"; there (or after SoldierRetreat.MAX_RUN) it holds
     * SoldierRetreat.HOLD ticks, then picks its objective again (forcePick). True while it falls back or holds (no pick, no patrol).
     */
    private static boolean fallBack(ServerLevel l, SoldierSquad q, List<SiegeSoldier> m, SiegeSectors sec, long now) {
        double cx = 0, cy = 0, cz = 0;
        for (SiegeSoldier s : m) { cx += s.getX(); cy += s.getY(); cz += s.getZ(); }
        cx /= m.size();
        cy /= m.size();
        cz /= m.size();
        long was = q.holdUntil;
        int st = q.fallStep(now, Math.hypot(cx - q.retreatX, cz - q.retreatZ));
        if (SiegeSoldier.DEBUG && was == Long.MIN_VALUE / 2 && q.holdUntil != was) RadarAddonMod.LOGGER.info("[Soldier] squad {} holds its fall-back point until {}", q.id, q.holdUntil);
        if (st == SoldierSquad.FALL_ON) return true;
        if (st == SoldierSquad.FALL_OVER) {
            if (SiegeSoldier.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] squad {} leaves its fall-back point", q.id);
            return false;
        }
        if (now < q.retreatRetry) return false;
        if (q.retreatDone && now - q.lastContact > SoldierRetreat.CONTACT_WINDOW) q.retreatDone = false;
        if (!SoldierRetreat.trigger(m.size(), q.size, now - q.lastContact, q.retreatDone)) return false;
        q.retreatRetry = now + 100;
        double[][] seen = new double[m.size()][];
        long[] seenAt = new long[m.size()];
        for (int i = 0; i < seen.length; i++) {
            net.minecraft.world.phys.Vec3 t = m.get(i).threat();
            seen[i] = t == null ? null : new double[]{t.x, t.z};
            seenAt[i] = m.get(i).threatAt();
        }
        double[] th = SoldierRetreat.threat(SoldierRetreat.tradeFresh(q.tradeKnown, now - q.tradeAt), q.tradeX, q.tradeZ, seen, seenAt);
        if (th == null) {
            if (SiegeSoldier.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] squad {} would fall back but knows no threat", q.id);
            return false;
        }
        double tx = th[0], tz = th[1];
        double[][] cands = SoldierRetreat.candidates(cx, cz, tx, tz);
        SoldierWorld w = new SoldierWorld(l);
        final double fy = cy;
        int pick = SoldierRetreat.choose(cands, i -> {
            int x = Mth.floor(cands[i][0]), z = Mth.floor(cands[i][1]);
            if (l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null || sec.at(x, z) < 0) return false;
            int y = ground(l, cands[i][0], fy, cands[i][1]);
            return Math.abs(y - fy) <= 4 && w.standable(x, y, z);   // not a roof
        });
        if (pick < 0) {
            if (SiegeSoldier.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] squad {} would fall back but finds no point", q.id);
            return false;
        }
        q.startRetreat(now, cands[pick][0], cands[pick][1]);
        SiegeSoldier nearest = null;
        for (SiegeSoldier s : m) {
            double[] off = SoldierSquads.offset(s.member, Math.max(m.size(), SoldierSquads.MIN));
            s.goalX = q.retreatX + off[0];
            s.goalZ = q.retreatZ + off[1];
            s.hasGoal = true;
            if (nearest == null || Math.hypot(s.getX() - tx, s.getZ() - tz) < Math.hypot(nearest.getX() - tx, nearest.getZ() - tz)) nearest = s;
        }
        // the member nearest the threat smokes the way back: 6 blocks from the squad's centre toward the threat
        double d = Math.max(1e-3, Math.hypot(tx - cx, tz - cz)), sx = cx + (tx - cx) / d * 6, sz = cz + (tz - cz) / d * 6;
        if (nearest != null && !q.pending(now) && Math.hypot(nearest.getX() - sx, nearest.getZ() - sz) <= SoldierSmoke.THROW_MAX)
            q.startThrow(nearest.member, now, sx, ground(l, sx, cy, sz), sz);
        int[] mem = new int[m.size()];
        boolean[] mg = new boolean[mem.length], alive = new boolean[mem.length];
        for (int i = 0; i < mem.length; i++) { mem[i] = m.get(i).member; mg[i] = m.get(i).kind() == SoldierKind.LMG; alive[i] = true; }
        int lead = SoldierSquad.leader(mem, mg, alive);
        SiegeSoldier who = null;
        for (SiegeSoldier s : m) if (s.member == lead) who = s;
        call(q, m, who, SoldierShout.FALL_BACK, now);
        if (SiegeSoldier.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] squad {} falls back to {} {} (alive {}/{}, threat {} {}, smoke by {})",
                q.id, (int) q.retreatX, (int) q.retreatZ, m.size(), q.size, (int) tx, (int) tz, q.throwPending ? q.throwBy : -1);
        return true;
    }

    /**
     * SOLDIER-2b: a squad not in contact searches the town's memory when it is fresh and near (TLOU-style spreading search), else
     * walks its patrol loop through its sector (SoldierPatrol: built on first use or after a new objective, a pause at each point).
     */
    private static void patrolAndSearch(SoldierSquad q, List<SiegeSoldier> m, SiegeSectors sec, long now) {
        double cx = 0, cz = 0;
        for (SiegeSoldier s : m) { cx += s.getX(); cz += s.getZ(); }
        cx /= m.size();
        cz /= m.size();
        SoldierSearch mem = SEARCH.get(q.town);
        boolean was = q.searching;
        q.searching = !q.inContact(now) && mem != null && mem.active(now) && Math.hypot(mem.x - cx, mem.z - cz) <= SEARCH_REACH;
        if (was && !q.searching && mem != null) for (SiegeSoldier s : m) mem.release(s.getId());
        if (q.inContact(now) || q.searching) return;
        int obj = q.objective >= 0 && q.objective < sec.zones.size() ? q.objective : sec.at(Mth.floor(cx), Mth.floor(cz));
        if (obj < 0) return;
        if (q.route == null) {
            if(CampaignCitySiege.battle(q.town)!=null){
                if(sec.at(Mth.floor(cx),Mth.floor(cz))!=obj)return;
                q.route=CampaignCitySiege.watchRoute(q.town,false,q.id,obj);
            }else{
                SiegeZone z = sec.zones.get(obj);
                List<double[]> nb = new ArrayList<>();
                for (int i = 0; i < sec.zones.size(); i++)
                    if (i != obj && sec.touch[obj][i] && CampaignCitySiege.holder(q.town, i) == SoldierObjective.FOE) nb.add(new double[]{sec.zones.get(i).x, sec.zones.get(i).z});
                double[] nx = new double[nb.size()], nz = new double[nb.size()];
                for (int i = 0; i < nb.size(); i++) { nx[i] = nb.get(i)[0]; nz[i] = nb.get(i)[1]; }
                q.route = SoldierPatrol.route(z.x + .5, z.z + .5, nx, nz, RNG);
            }
            q.leg = 0;
            q.legSince = now;
            q.leaveAt = Long.MAX_VALUE;
        }
        double[] xs = new double[m.size()], zs = new double[m.size()];
        for (int i = 0; i < m.size(); i++) { xs[i] = m.get(i).getX(); zs[i] = m.get(i).getZ(); }
        q.patrolStep(xs, zs, now, SoldierPatrol.PAUSE[0] + RNG.nextInt(SoldierPatrol.PAUSE[1] - SoldierPatrol.PAUSE[0] + 1));
    }

    /**
     * SOLDIER-2 (user 11-09 "被困在屋里的兵会自己找出口，或者重新放置"): places a shut-in soldier again in its sector (the squad's
     * objective, else where it stands) on a spawn cell with a way out. False when none is found now.
     */
    static boolean relocate(ServerLevel l, SiegeSoldier s) {
        SiegeSectors sec = SECTORS.get(s.town);
        if (sec == null) return false;
        int target = sec.at(Mth.floor(s.getX()), Mth.floor(s.getZ()));
        if (target < 0) return false;
        int[] why = new int[WHY.length];
        BlockPos at = spawnPoint(l, s.town, sec, target, SoldierPlayers.of(l), why, true);
        if (at == null) return false;
        s.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        RadarAddonMod.LOGGER.info("[Siege] town {} soldier {} was shut in: placed again at {}", s.town, s.getId(), at.toShortString());
        return true;
    }

    /** Towns the siege has counted since this server run began (or since their siege last ended). */
    private static final Map<Integer, SiegeStrength> REINFORCEMENTS = new HashMap<>();

    /** A larger front earns a new wave. Do not queue duplicates when an earlier squad has nowhere to spawn. */
    static void reinforce(int town, SiegeSectors sec, int target, long clock, long interval) {
        int limit = CampaignCitySiege.infantryLimit(town);
        SiegeStrength wave = REINFORCEMENTS.computeIfAbsent(town,k -> new SiegeStrength());
        int due = wave.due(clock,alive(town),limit,interval);
        if (due == 0 || sec.zones.isEmpty() || WAITING.containsKey(town)) return;
        for (CampaignSiegeInfantryOrder order : CampaignCitySiege.infantryOrders) if (order.town == town) return;
        if (target < 0 || target >= sec.zones.size()) target = 0;
        SiegeZone z = sec.zones.get(target);
        CampaignCitySiege.infantryOrders.addLast(new CampaignSiegeInfantryOrder(town,0,due,target,z.x+.5,z.z+.5,clock));
    }

    private static final Set<Integer> SEEN = new java.util.HashSet<>();

    /**
     * User 11-06 ("还是看不到", a capital 58 min into its siege, every sector 0 enemies): soldiers are not saved and the siege
     * queues its garrison only when it begins, so a siege resumed after a restart (or begun on a build without the garrison) had
     * no soldiers at all - and past the soft time the director orders no more ground units. The first time the siege counts a
     * town this run, with no soldier alive and nothing queued for it, its garrison is queued again: a squad of four in each
     * sector the enemy still holds, the square first, within the active town limit (SoldierRoster.resumeGarrison), through the normal intake.
     */
    private static void resume(ServerLevel l, int town, SiegeSectors sec) {
        if (alive(town) > 0 || com.yourname.radaraddon.campaign.RegionOrders.remote(l,null,town)>0 || CampaignCitySiege.limit(l,town) == 0) return;
        for (CampaignSiegeInfantryOrder o : CampaignCitySiege.infantryOrders) if (o.town == town) return;
        java.util.ArrayDeque<CampaignSiegeInfantryOrder> waiting = WAITING.get(town);
        if (waiting != null && !waiting.isEmpty()) return;
        int n = sec.zones.size();
        int[] kinds = new int[n], holder = new int[n];
        for (int i = 0; i < n; i++) { kinds[i] = sec.zones.get(i).kind; holder[i] = CampaignCitySiege.holder(town, i); }
        long clock = CampaignSavedData.get(l).clock;
        int soldiers = 0;
        var groups=SoldierRoster.resumeGarrison(kinds, holder, SiegeZone.SQUARE, CampaignCitySiege.limit(l,town));
        if(CampaignCitySiege.jointGarrison(l,town,sec,groups,clock))return;
        for (int[] sq : groups) {
            SiegeZone z = sec.zones.get(sq[0]);
            CampaignCitySiege.infantryOrders.addLast(new CampaignSiegeInfantryOrder(town,0,sq[1],sq[0],z.x+.5,z.z+.5,clock));
            soldiers += sq[1];
        }
        RadarAddonMod.LOGGER.info("[Siege] town {} resumed with no soldiers (not saved / siege older than its garrison): garrison of {} queued again", town, soldiers);
    }

    public static boolean pendingGarrison(int town,int order){
        var waiting=WAITING.get(town);
        return waiting!=null && waiting.stream().anyMatch(o->o.kind==order);
    }

    /** Return the shared squad id. Keep survivors at the position and health they actually landed with. */
    public static int landCityMember(ServerLevel l,CampaignSiegeInfantryOrder order,int squad,int seat,
                                    com.yourname.radaraddon.para.ParatrooperEntity jumper){
        int[] roster=SquadTemplate.INFANTRY.roster(0);
        if(seat<0 || seat>=roster.length || !CampaignCitySiege.airborne(l,order.town)
                || !available(l,order.town) || !jumper.isAlive() || jumper.isPassenger() || !jumper.onGround())return squad;
        if(squad<0)squad=++squads;
        if(spawn(l,order,roster[seat],squad,seat,roster.length,jumper.blockPosition(),jumper))jumper.discard();
        return squad;
    }

    /** One distinct, usable cell per member. Forced test squads may stand next to the player. */
    private static int[][] spawnCells(ServerLevel l, SoldierWorld w, BlockPos at, int count, SiegeSectors sec, double[][] players) {
        int[][] cells = MotorSquad.cells(w, at.getX(), at.getY(), at.getZ(), count);
        if (cells == null) return null;
        int source = sec == null ? -1 : sec.at(at.getX(), at.getZ());
        for (int[] cell : cells) {
            int x = cell[0], z = cell[1];
            if (sec != null && (sec.at(x,z) != source || CampaignCitySiege.houseAt(x,z) != null)) return null;
            if (players != null) {
                double nearest = SoldierWhere.nearest(players, x + .5, z + .5);
                if (nearest < SPAWN_MIN || nearest > REACH) return null;
            }
        }
        return testSpace(l,cells,at.getY()) ? cells : null;
    }

    /** Requeueing a failed order is safe only after withdrawing every member of this attempt. */
    private static boolean placeSquad(ServerLevel l, CampaignSiegeInfantryOrder o, int[] kinds, int squad, int[][] cells, int y) {
        for (int i = 0; i < kinds.length; i++) {
            BlockPos pos = new BlockPos(cells[i][0], y, cells[i][1]);
            if (spawn(l, o, kinds[i], squad, i, kinds.length, pos)) continue;
            for (SiegeSoldier member : new ArrayList<>(of(o.town)))
                if (member.squad == squad) member.discard();
            SQUADS.remove(squad);
            return false;
        }
        return true;
    }

    private static boolean spawn(ServerLevel l, CampaignSiegeInfantryOrder o, int kind, int squad, int i, int n, BlockPos at) {
        return spawn(l,o,kind,squad,i,n,at,null);
    }
    private static boolean spawn(ServerLevel l, CampaignSiegeInfantryOrder o, int kind, int squad, int i, int n, BlockPos at,
                                 com.yourname.radaraddon.para.ParatrooperEntity jumper) {
        if(CampaignCitySiege.besieged(o.town) && RemoteSquads.cityAlive(l,o.town)>=RemoteSquads.CITY_LIMIT)return false;
        if (jumper == null && (!l.isPositionEntityTicking(at) || SoldierPlayers.distanceXZ(l, Vec3.atCenterOf(at)) > REACH
                || !new SoldierWorld(l).standable(at.getX(), at.getY(), at.getZ()))) return false;
        int phase=CampaignNuke.phase(l,o.town);
        if(phase==1)return false;
        if(phase==2)kind=SoldierKind.friendly(kind);
        SiegeSoldier s = SoldierContent.SOLDIER == null ? null : SoldierContent.SOLDIER.create(l);
        if (s == null) return false;
        double[] off = SoldierSquads.offset(i, n);
        SquadTemplate template = SquadTemplate.forOrder(o.kind);
        boolean motor = phase==0 && template == SquadTemplate.MOTORIZED;
        double x = at.getX() + .5, z = at.getZ() + .5;
        float yaw = (float) (Mth.atan2(o.z - z, o.x - x) * Mth.RAD_TO_DEG) - 90f;
        if(jumper==null)s.moveTo(x, at.getY(), z, yaw, 0f);
        else {
            s.moveTo(jumper.getX(),jumper.getY(),jumper.getZ(),yaw,0);
            if(!l.noCollision(jumper,s.getBoundingBox().deflate(.001)))return false;
            s.setHealth(Math.min(s.getMaxHealth(),jumper.getHealth()));
        }
        s.yBodyRot = yaw;
        s.yHeadRot = yaw;
        s.setKind(kind);
        // Keep corps identity and template spacing for quotas, never the special weapon or operator kit.
        if(phase==0 || template==SquadTemplate.ASH_FOG_WALKER)s.equip(template,i);
        var pair=CampaignCitySiege.defense(l,o.town);
        s.corps=pair==null?null:pair.owner(o.kind);
        s.rosterOrder=o.kind;
        boolean air=s.corps==CityCorps.AIR_ASSAULT;
        s.dress(i, air, template == SquadTemplate.MECHANIZED);
        if (phase==2 && template!=SquadTemplate.ASH_FOG_WALKER) {
            s.setCustomName(net.minecraft.network.chat.Component.literal("防化步兵 · "+SoldierKind.WORDS[kind]));
        } else if (template != null) {
            String title = air ? CityCorps.AIR_ASSAULT.title : template.title;
            s.setCustomName(net.minecraft.network.chat.Component.literal(title+" · "+template.label(i,s.roleId())));
        }
        if (phase==0 && template == SquadTemplate.MECHANIZED) {
            if (MechanizedSquad.hasProp(i)) {
                var offhand=net.minecraft.world.entity.EquipmentSlot.OFFHAND;
                s.setItemSlot(offhand,new net.minecraft.world.item.ItemStack(SoldierContent.KIT_PROP));
                s.setDropChance(offhand,0f);
            }
        }
        s.town = o.town;
        s.squad = squad;
        s.member = i;
        SoldierSquad spawnedSquad = SQUADS.computeIfAbsent(squad, id -> new SoldierSquad(id, o.town, o.sector, o.x, o.z));
        spawnedSquad.motorized = motor;
        s.smokeSpent = spawnedSquad.smokeSpent;
        s.goalX = o.x + off[0];
        s.goalZ = o.z + off[1];
        s.hasGoal = true;
        if (!l.addFreshEntity(s)) return false;
        SoldierSquad q = SQUADS.get(squad);
        if (q != null) q.size++;   // SOLDIER-4B1: the squad's strength (its fall-back counts losses against it)
        return true;
    }

    /**
     * A spawn cell in town: sectors in SoldierRoster.spawnOrder (enemy-held next to the target first, from
     * CampaignCitySiege.holder), on standable ground near the sector's ground level (not a roof), in a loaded chunk, away from
     * every player but within reach, not on a ship.
     */
    /** Why spawn tries were turned down (log line when a squad finds no place). */
    public static final String[] WHY = {"outside sector", "chunk not loaded or not ticking entities", "player within " + (int) SPAWN_MIN, "no player within " + (int) REACH,
            "no floor", "on a ship", "no way out", "flood budget"};
    /** SOLDIER-2: reach floods (SoldierReach) one spawn search may run. */
    static final int FLOODS = 12;

    /**
     * A spawn cell in town (SOLDIER-2, user 11-09 "刷在无路可走的房子里面"): other quiet, loaded enemy-held sectors only; first a cell under open sky, then an
     * indoor cell with a way out; every candidate must reach the open by walking (SoldierReach, at most FLOODS floods a search,
     * cells from the shared per-tick budget). Floors near the sector's level (not a roof), loaded chunks only, away from every
     * player but within reach, not on a ship.
     */
    static BlockPos spawnPoint(ServerLevel l, int town, SiegeSectors sec, int target, List<ServerPlayer> near, int[] why) {
        return spawnPoint(l,town,sec,target,near,why,false);
    }

    private static BlockPos spawnPoint(ServerLevel l, int town, SiegeSectors sec, int target, List<ServerPlayer> near,
                                       int[] why, boolean relocation) {
        int n = sec.zones.size();
        if (target < 0 || target >= n) return null;
        int[] holder = new int[n];
        boolean[] loaded = new boolean[n];
        double[] sx = new double[n], sz = new double[n];
        for (int i = 0; i < n; i++) {
            SiegeZone z = sec.zones.get(i);
            holder[i] = CampaignCitySiege.holder(town, i);
            loaded[i] = CampaignCitySiege.quietSector(town,i)
                    && l.getChunkSource().getChunkNow(z.x >> 4, z.z >> 4) != null
                    && l.isPositionEntityTicking(new BlockPos(z.x, z.level, z.z));
            sx[i] = z.x;
            sz[i] = z.z;
        }
        // The siege tally updates once a second. Exclude newly occupied polygons before placing anyone.
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (!p.isAlive() || p.isSpectator()) continue;
            var pos = SoldierPlayers.at(l,p);
            if (pos == null) continue;
            int i = sec.at(Mth.floor(pos.x),Mth.floor(pos.z));
            if (i >= 0) loaded[i] = false;
        }
        for (FriendlySoldier s : FriendGroup.all(l)) {
            if (!s.isAlive() || s.idle) continue;
            int i = sec.at(Mth.floor(s.getX()),Mth.floor(s.getZ()));
            if (i >= 0) loaded[i] = false;
        }
        // Unsticking an existing entity never transfers it to another sector.
        List<Integer> order = relocation
                ? (holder[target] == SoldierRoster.FOE && loaded[target] ? List.of(target) : List.of())
                : SoldierRoster.spawnOrder(target, sec.touch, holder, loaded, sx, sz);
        double[][] pts = SoldierPlayers.points(l, near);   // SOLDIER-FIX1: world positions, once (not per try)
        SoldierWorld w = new SoldierWorld(l);
        long now = l.getGameTime();
        int[] floods = {0};
        for (boolean openOnly : new boolean[]{true, false})
            for (double far : new double[]{SPAWN_FAR, SPAWN_MIN}) {
                for (int id : order) {
                    SiegeZone z = sec.zones.get(id);
                    for (int t = 0; t < TRIES; t++) {
                        double a = RNG.nextDouble() * Math.PI * 2, r = RNG.nextDouble() * SPAWN_SPREAD;
                        int x = Mth.floor(z.x + .5 + Math.cos(a) * r), zz = Mth.floor(z.z + .5 + Math.sin(a) * r);
                        if (sec.at(x, zz) != id) { why[0]++; continue; }
                        if (l.getChunkSource().getChunkNow(x >> 4, zz >> 4) == null) { why[1]++; continue; }
                        double nearest = SoldierWhere.nearest(pts, x + .5, zz + .5);
                        if (nearest < far) { why[2]++; continue; }
                        if (nearest > REACH) { why[3]++; continue; }
                        int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, zz);
                        int floorY = streetFloor(l, w, town, x, zz, z.level, top);
                        if (floorY == Integer.MIN_VALUE) { why[4]++; continue; }
                        if (openOnly && !w.open(x, floorY, zz)) continue;
                        BlockPos at = new BlockPos(x, floorY, zz);
                        if (!l.isPositionEntityTicking(at)) { why[1]++; continue; }
                        if (VS2ReflectionHelper.getShipManagingPos(l, at) != null) { why[5]++; continue; }
                        int res = reach(w, now, at, floods, why);
                        if (res < 0) return null;   // out of floods / budget this search: try again later
                        if (res == 1) return at;
                    }
                }
            }
        return null;
    }

    /** Feet close to street grade. A roof above the street band must never become the fallback floor. */
    static int streetFloor(ServerLevel l, SoldierWorld w, int town, int x, int z, int seedLevel, int top) {
        if (CampaignCitySiege.houseAt(x,z) != null) return Integer.MIN_VALUE;
        int street = CampaignCitySiege.infantryStreet(l, town, x, z, seedLevel);
        if (top < street - 8) return Integer.MIN_VALUE;
        int[] band = SoldierRoster.band(street, Math.min(top, street + 2));
        for (int y = band[0]; y >= band[1]; y--)
            if (w.standable(x, y, z)) return y;
        return Integer.MIN_VALUE;
    }

    /** 1: a soldier at `at` can walk out into the open; 0: it cannot; -1: this search is out of floods or the tick's flood budget. */
    static int reach(SoldierWorld w, long now, BlockPos at, int[] floods, int[] why) {
        if (floods[0] >= FLOODS) { why[7]++; return -1; }
        int budget = SoldierPathBudget.flood(now, SoldierReach.MAX_NODES);
        if (budget < SoldierReach.MIN_REGION) { why[7]++; return -1; }
        floods[0]++;
        int[] used = new int[1];
        int r = SoldierReach.check(w, at.getX(), at.getY(), at.getZ(), budget, used);
        SoldierPathBudget.usedFlood(now, used[0]);
        if (SoldierReach.ok(r)) return 1;
        why[6]++;
        return 0;
    }

    /** Campaign tanks' lanes for SoldierYield: {x, z, vx, vz} from the live hull (blocks, blocks a tick), else the unit. */
    private static List<double[]> lanes(ServerLevel l, CampaignSavedData d) {
        List<double[]> out = new ArrayList<>();
        if (BY_TOWN.isEmpty()) return out;
        for (CampaignUnit u : d.units.values()) {
            if (!u.alive() || u.kind != CampaignKind.ARMOR) continue;
            var ship = u.shipId > 0 ? VsShipCache.get(l, u.shipId) : java.util.Optional.<VsShipCache.CachedShip>empty();
            if (ship.isPresent() && ship.get().pos() != null) {
                var p = ship.get().pos();
                var v = ship.get().vel() == null ? net.minecraft.world.phys.Vec3.ZERO : ship.get().vel().scale(1.0 / 20.0);
                out.add(new double[]{p.x, p.z, v.x, v.z});
            } else if (u.pos != null) out.add(new double[]{u.pos.x, u.pos.z, 0, 0});
        }
        return out;
    }

    /** Where a soldier should step to clear a campaign tank's way, or null. */
    static double[] aside(SiegeSoldier s) {
        for (double[] t : tanks)
            if (SoldierYield.inWay(s.getX(), s.getZ(), t[0], t[1], t[2], t[3])) return SoldierYield.aside(s.getX(), s.getZ(), t[0], t[1], t[2], t[3]);
        return null;
    }

    // ---------------- test command ----------------
    private static final List<SquadTemplate> BIONIC=List.of(SquadTemplate.SPIDER_HERDER,SquadTemplate.ASH_FOG_WALKER);

    // Last two squads created by the combined drill. Independent tests can reuse the same test
    // town numbers later, so cleanup must also match the actual squad number.
    private static final int[] drillSquads=new int[2];
    public static int clearBionicDrill() {
        int removed=0;
        for(int i=0;i<drillSquads.length;i++){
            int id=drillSquads[i];
            drillSquads[i]=0;
            if(id==0)continue;
            int town=ContestGroundPlan.SOLDIER_BASE-BIONIC.get(i).testOffset;
            if(of(town).stream().anyMatch(s->!s.isRemoved() && s.squad()!=id))continue;
            removed+=alive(town);
            clear(town);
        }
        return removed;
    }

    public static String checkBionic(ServerLevel level,Vec3 center,double heading){
        return bionic(level,center,heading,false);
    }
    public static String spawnBionic(ServerLevel level,Vec3 center,double heading){
        return bionic(level,center,heading,true);
    }
    private static String bionic(ServerLevel level,Vec3 center,double heading,boolean deploy){
        if(level.dimension()!=Level.OVERWORLD || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || SoldierContent.SOLDIER==null || center==null || !Double.isFinite(center.lengthSqr())
                || !Double.isFinite(heading) || !SoldierWhere.inWorld(center.x,center.z))return "主世界或士兵实体不可用";
        var world=new SoldierWorld(level);
        var forward=Vec3.directionFromRotation(0,(float)(Math.rint(heading/90.0)*90));
        int fx=(int)Math.round(forward.x),fz=(int)Math.round(forward.z);
        List<BlockPos> posts=new ArrayList<>(11);
        for(var type:BIONIC){
            if(alive(ContestGroundPlan.SOLDIER_BASE-type.testOffset)>0)
                return "已有"+type.title+"，可执行 /campaign siege "+type.command+" clear";
            int sign=type==SquadTemplate.SPIDER_HERDER?1:-1;
            boolean found=false;
            for(int offset:new int[]{0,-4,4,-8,8}){
                int x=Mth.floor(center.x+sign*7*forward.z+offset*forward.x);
                int z=Mth.floor(center.z-sign*7*forward.x+offset*forward.z);
                if(!world.loaded(x,z))continue;
                int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
                if(Math.abs(y-center.y)>8)continue;
                var cells=BionicFormation.spread(world,x,y,z,sign,fx,fz);
                if(cells==null || !testSpace(level,cells,y)){
                    cells=MotorSquad.cells(world,x,y,z,type.size());
                    if(cells==null || !testSpace(level,cells,y))continue;
                }
                for(int[] cell:cells)posts.add(new BlockPos(cell[0],y,cell[1]));
                found=true;
                break;
            }
            if(!found)return type.title+"没有足够的已加载空地";
        }
        if(!deploy)return null;
        // Both footprints have been checked on this thread. Roll back only these two test groups.
        int next=0, index=0;
        for(var type:BIONIC){
            int town=ContestGroundPlan.SOLDIER_BASE-type.testOffset;
            clear(town);
            int[] roster=type.roster(0);
            var goal=Vec3.atCenterOf(posts.get(next)).subtract(forward.scale(12));
            var order=new CampaignSiegeInfantryOrder(town,type.order,roster.length,0,goal.x,goal.z,0);
            int squad=++squads;
            drillSquads[index++]=squad;
            for(int i=0;i<roster.length;i++)if(!spawn(level,order,roster[i],squad,i,roster.length,posts.get(next++))){
                for(var t:BIONIC)clear(ContestGroundPlan.SOLDIER_BASE-t.testOffset);
                java.util.Arrays.fill(drillSquads,0);
                return type.title+"部署失败，已撤回本次测试步兵";
            }
        }
        return null;
    }

    public static boolean exercise(ServerPlayer player,int index){
        ServerLevel l=player.serverLevel();
        var template=SquadTemplate.MOTORIZED;
        int town=ContestGroundPlan.SOLDIER_BASE-template.testOffset;
        int[] roster=template.roster(0);
        var world=new SoldierWorld(l);
        Vec3 look=Vec3.directionFromRotation(0,player.getYRot());
        for(int d:new int[]{18,22,14}){
            Vec3 at=player.position().add(look.scale(d+index*11));
            int x=Mth.floor(at.x),z=Mth.floor(at.z);
            if(!world.loaded(x,z))continue;
            int y=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            int[][] cells=MotorSquad.cells(world,x,y,z,roster.length);
            if(cells==null || !testSpace(l,cells,y))continue;
            var order=new CampaignSiegeInfantryOrder(town,template.order,roster.length,0,x+.5,z+.5,0);
            int squad=++squads;
            if(!placeSquad(l,order,roster,squad,cells,y))return false;
            for(var s:of(town))if(s.squad==squad)s.getPersistentData().putBoolean("ExerciseUnit",true);
            return true;
        }
        return false;
    }


    /** A single independent, non-persistent squad. Never enable or mutate a campaign to run this test. */
    static String squadTest(ServerPlayer player, String action, SquadTemplate template) {
        int testId=ContestGroundPlan.SOLDIER_BASE-template.testOffset;
        int[] roster=template.roster(0);
        int size=roster.length;
        String title=template==SquadTemplate.MECHANIZED?CityCorps.MECHANIZED.title:template.title;
        String command=template.command;
        String group=title.endsWith("班")?title:title+"测试班";
        ServerLevel l = player.serverLevel();
        if (l.dimension()!=Level.OVERWORLD || !VS2ReflectionHelper.isLiveMinecraftLevel(l))
            return "§c请在主世界执行"+title+"测试";
        int alive = alive(testId);
        if ("clear".equals(action)) {
            clear(testId);
            return "§a已清理"+group+"，移除 "+alive+" 名存活士兵";
        }
        if ("status".equals(action)) {
            if (alive==0) return "当前没有存活的"+group+"成员" + (template==SquadTemplate.MOTORIZED?"；"+MotorArtillery.status(l):"");
            Map<String,Integer> roles=new java.util.LinkedHashMap<>();
            for (SiegeSoldier s:of(testId)) if (s.isAlive()) roles.merge(template.label(s.member,s.roleId()),1,Integer::sum);
            var names=new java.util.StringJoiner("  ");
            roles.forEach((name,n)->names.add(name+" ×"+n));
            return group+" "+alive+"/"+size+"  "+names+(template==SquadTemplate.MOTORIZED?"；"+MotorArtillery.status(l):"");
        }
        if (alive>0) return "§c已有测试班，剩余 "+alive+" 人。先执行 /campaign siege "+command+" clear";
        if (!player.isAlive() || player.isPassenger() || !SoldierWhere.inWorld(player.getX(),player.getZ()))
            return "§c请下车后在开阔地面测试";
        if (SoldierContent.SOLDIER==null) return "§c士兵实体未注册";
        SoldierWorld world = new SoldierWorld(l);
        var look = net.minecraft.world.phys.Vec3.directionFromRotation(0,player.getYRot());
        for (int d:new int[]{12,16,8}) {
            int x=Mth.floor(player.getX()+look.x*d), z=Mth.floor(player.getZ()+look.z*d);
            if (!world.loaded(x,z)) continue;
            int y=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            if (Math.abs(y-player.getY())>6) continue;
            int[][] cells=MotorSquad.cells(world,x,y,z,size);
            if (cells==null || !testSpace(l,cells,y)) continue;
            clear(testId);
            var order=new CampaignSiegeInfantryOrder(testId,template.order,roster.length,0,x+.5,z+.5,0);
            int squad=++squads;
            if (!placeSquad(l,order,roster,squad,cells,y)) return "§c生成未完成，已撤回本次测试班";
            return "§a"+group+"已生成 "+size+"/"+size+"  坐标 "+x+" "+y+" "+z+"，查看 /campaign siege "+command+" status";
        }
        return "§c前方没有足够的平地，请在已加载的开阔地面朝空地重试";
    }

    private static boolean testSpace(ServerLevel l,int[][] cells,int y) {
        for (int[] cell:cells) {
            BlockPos pos=new BlockPos(cell[0],y,cell[1]);
            if (!l.isPositionEntityTicking(pos) || !l.getWorldBorder().isWithinBounds(pos) || VS2ReflectionHelper.getShipManagingPos(l,pos)!=null) return false;
            var box=new net.minecraft.world.phys.AABB(cell[0]+.1,y,cell[1]+.1,cell[0]+.9,y+1.95,cell[1]+.9);
            if (!l.noCollision(box) || !l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,box).isEmpty()) return false;
        }
        return true;
    }

    /**
     * /campaign siege soldiers [n]: a squad of n right by the player, for the besieged town the player stands in (else any
     * besieged town the siege has counted). Kinds as a squad (MG first, a shoulder SAM when the player flies). Returns the
     * words for the chat.
     */
    static String testSquad(ServerPlayer p, int n) {
        ServerLevel l = p.serverLevel();
        if (!enabled) return "§c[攻城] city_siege 未开（/campaign config city_siege 1）";
        if (SoldierContent.SOLDIER == null) return "§c[攻城] 士兵实体未注册";
        // SOLDIER-FIX1 (TK-004): the player's world position (seated on a hull: converted, never the shipyard)
        net.minecraft.world.phys.Vec3 me = SoldierPlayers.at(l, p);
        if (me == null) return "§c[攻城] 无法确定你的世界坐标（坐在载具上且换算失败），下车后再试";
        // the hull the player is on (seated or standing on its deck); the look is turned only when the raw position is in the shipyard
        Object hull = com.yourname.radaraddon.campaign.CampaignPlayerShip.ship(p);
        Object ship = SoldierWhere.inWorld(p.getX(), p.getZ()) ? null : hull;
        int town = -1;
        SiegeSectors sec = null;
        for (Map.Entry<Integer, SiegeSectors> e : SECTORS.entrySet()) {
            if (!CampaignCitySiege.besieged(e.getKey())) continue;
            if (town < 0 || e.getValue().at(Mth.floor(me.x), Mth.floor(me.z)) >= 0) { town = e.getKey(); sec = e.getValue(); }
        }
        if (town < 0) return "§c[攻城] 没有进行中的攻城（先 /campaign siege test，等 1–2 秒区块切好）";
        int limit = CampaignCitySiege.limit(l,town);
        int room = limit-alive(town)-com.yourname.radaraddon.campaign.RegionOrders.remote(l,null,town);
        if (room <= 0) return "§e[攻城] 第 " + town + " 城已有 " + alive(town) + " 名士兵（上限 " + limit + "）";
        n = Math.min(n, room);
        boolean air = CampaignIntel.airborne(l, p);
        int[] full = SoldierSquads.compose(Math.max(SoldierSquads.MIN, n), air, CampaignIntel.playerShip(p) != 0 && !air);
        int[] kinds = java.util.Arrays.copyOf(full, n);
        if (n < full.length && full[full.length - 1] == SoldierKind.VERBA && n > 1) kinds[n - 1] = SoldierKind.VERBA;
        for (int k : full) if (k == SoldierKind.RPG && n > 1 && kinds[n - 1] != SoldierKind.VERBA) kinds[n - 1] = SoldierKind.RPG;
        // Search ahead of the player for enough active ground for the entire squad.
        // SOLDIER-FIX1: on a hull the look turns with it (ship -> world; runtime to verify) and the search starts 2 blocks past where
        // the look leaves the hull's box (review M1 / L1: any hull the player is on).
        net.minecraft.world.phys.Vec3 look = p.getLookAngle();
        if (ship != null) {
            net.minecraft.world.phys.Vec3 wl = com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship, look, false);
            if (wl != null && Double.isFinite(wl.x) && Double.isFinite(wl.z)) look = wl;
        }
        look = look.multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-6) look = new net.minecraft.world.phys.Vec3(0, 0, 1);
        look = look.normalize();
        int out = 0;
        if (hull != null) {
            net.minecraft.world.phys.AABB box = com.yourname.radaraddon.vs2.VsPhysics.worldBounds(hull);
            if (box != null && SoldierWhere.inWorld(box.minX, box.minZ))
                out = (int) Math.ceil(SoldierWhere.exit(me.x, me.z, look.x, look.z, box.minX, box.minZ, box.maxX, box.maxZ)) + 2;
        }
        SoldierWorld w = new SoldierWorld(l);
        BlockPos at = null;
        int[][] cells = null;
        for (int d = out + 8; d >= out; d -= 2) {
            int x = Mth.floor(me.x + look.x * d), z = Mth.floor(me.z + look.z * d);
            if (!w.loaded(x,z)) continue;
            int sector = sec.at(x,z);
            int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            int y = sector < 0 ? top : streetFloor(l, w, town, x, z, sec.zones.get(sector).level, top);
            if (y == Integer.MIN_VALUE || !w.standable(x,y,z)) continue;
            BlockPos point = new BlockPos(x,y,z);
            if (!l.isPositionEntityTicking(point)) continue;
            cells = spawnCells(l, w, point, n, sec, null);
            if (cells != null) { at = point; break; }
        }
        if (at == null) return "§c[攻城] 前方没有足够的可活动空地，无法刷兵";
        int sector = sec.at(at.getX(), at.getZ());
        CampaignSiegeInfantryOrder o = new CampaignSiegeInfantryOrder(town, 0, n, Math.max(0, sector), me.x, me.z, CampaignSavedData.get(l).clock);
        int squad = ++squads, made = kinds.length;
        if (!placeSquad(l, o, kinds, squad, cells, at.getY())) return "§c[攻城] 生成未完成，已撤回本次测试班";
        RadarAddonMod.LOGGER.info("[Siege] town {} test squad {} by {}: {} of {} spawned {} at {} ({} alive in town)", town, squad, p.getGameProfile().getName(),
                made, n, java.util.Arrays.toString(kinds), at.toShortString(), alive(town));
        return "§a[攻城] 第 " + town + " 城：在 " + at.toShortString() + " 生成 " + made + "/" + n + " 名士兵 " + java.util.Arrays.toString(kinds)
                + "（0 步枪 1 机枪 2 精确射手 3 肩扛防空 4 火箭筒；城内现有 " + alive(town) + "）";
    }

    // ---------------- CZ-G: a stronghold's counterattack infantry ----------------

    /**
     * CZ-G (user 11-15: "把坦克和步兵接到据点争夺里面 大概是从据点连接的公路上刷出来"): one squad of a stronghold's counterattack under the
     * soldier key {@code key} (ContestGroundPlan.soldierKey) at the first of the road points (xs, ys = the road's first free block, zs;
     * n of them, best first) that is in a loaded chunk, standable (a block up or two down), off ships, at least SPAWN_FAR (then
     * SPAWN_MIN) from every player but within REACH of one, and leads out into the open; its members go for (goalX, goalZ). Kinds as a
     * siege squad of {@code count} (SoldierRoster.squad: an MG, a shoulder SAM when someone flies, an RPG when players drive).
     * Returns the squad number, -1 when none spawned; why (WHY.length) counts the points turned down.
     */
    public static int cabin(ServerLevel l,int key,net.minecraft.world.phys.Vec3 at,long ship,BlockPos origin,int count){
        if(SoldierContent.SOLDIER==null || !VS2ReflectionHelper.isLiveMinecraftLevel(l))return -1;
        int[] roster=SoldierRoster.squad(count,1,alive(key),false,false);
        int squad=++squads,made=0;
        for(int i=0;i<Math.min(6,roster.length);i++){
            SiegeSoldier s=SoldierContent.SOLDIER.create(l);
            if(s==null)continue;
            s.town=key;s.squad=squad;s.member=i;s.setKind(roster[i]);s.dress(i,true,false);
            double[] off=SoldierSquads.offset(i,roster.length);
            s.goalX=at.x+off[0];s.goalZ=at.z+off[1];s.hasGoal=true;
            if(!com.yourname.radaraddon.campaign.DeckSeat.arrive(l,ship,origin,s,i))continue;
            SQUADS.computeIfAbsent(squad,id->new SoldierSquad(id,key,-1,at.x,at.z)).size++;
            made++;
        }
        return made==0?-1:squad;
    }

    public static int spawnContest(ServerLevel l, int key, int[] xs, int[] ys, int[] zs, int n, double goalX, double goalZ, int count, int[] why) {
        if (SoldierContent.SOLDIER == null || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return -1;
        CampaignSavedData d = CampaignSavedData.get(l);
        List<ServerPlayer> near = new ArrayList<>();
        boolean flying = false, vehicles = false;
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (CampaignIntel.exempt(d, p)) continue;
            var wp = SoldierPlayers.at(l, p);   // SOLDIER-FIX1 (TK-004; GV-21 11-18: all three places together)
            if (wp == null || Math.hypot(wp.x - goalX, wp.z - goalZ) > IN_TOWN + REACH) continue;
            near.add(p);
            if (CampaignIntel.airborne(l, p)) flying = true;
            else if (CampaignIntel.playerShip(p) != 0) vehicles = true;
        }
        double[][] pts = SoldierPlayers.points(l, near);
        int players = SoldierWhere.count(pts, goalX, goalZ, IN_TOWN);
        int[] kinds = SoldierRoster.squad(count, players, alive(key), flying, vehicles);
        if (kinds.length == 0 || near.isEmpty()) return -1;
        SoldierWorld w = new SoldierWorld(l);
        long now = l.getGameTime();
        int[] floods = {0};
        BlockPos at = null;
        int[][] cells = null;
        search:
        for (double far : new double[]{SPAWN_FAR, SPAWN_MIN}) {
            for (int i = 0; i < n; i++) {
                int x = xs[i], z = zs[i];
                if (l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) { why[1]++; continue; }
                double nearest = SoldierWhere.nearest(pts, x + .5, z + .5);
                if (nearest < far) { why[2]++; continue; }
                if (nearest > REACH) { why[3]++; continue; }
                int floorY = Integer.MIN_VALUE;
                for (int y = ys[i] + 1; y >= ys[i] - 2; y--) if (w.standable(x, y, z)) { floorY = y; break; }
                if (floorY == Integer.MIN_VALUE) { why[4]++; continue; }
                BlockPos p = new BlockPos(x, floorY, z);
                if (!l.isPositionEntityTicking(p)) { why[1]++; continue; }
                if (VS2ReflectionHelper.getShipManagingPos(l, p) != null) { why[5]++; continue; }
                int res = reach(w, now, p, floods, why);
                if (res < 0) break search;   // out of floods / budget this second: the caller tries again
                if (res == 1) {
                    cells = spawnCells(l, w, p, kinds.length, null, pts);
                    if (cells == null) { why[4]++; continue; }
                    at = p;
                    break search;
                }
            }
        }
        if (at == null) return -1;
        CampaignSiegeInfantryOrder o = new CampaignSiegeInfantryOrder(key, 0, kinds.length, -1, goalX, goalZ, d.clock);
        int squad = ++squads;
        if (!placeSquad(l, o, kinds, squad, cells, at.getY())) return -1;
        RadarAddonMod.LOGGER.info("[Contest] site {} infantry squad {}: {} of {} spawned {} on the road at {} -> {} {} ({} alive)", ContestGroundPlan.siteOfSoldier(key),
                squad, kinds.length, kinds.length, java.util.Arrays.toString(kinds), at.toShortString(), (int) goalX, (int) goalZ, alive(key));
        return squad;
    }

    /** CZ-G: soldiers of squad {@code squad} alive under key {@code key}. */
    public static int aliveInSquad(int key, int squad) {
        int n = 0;
        for (SiegeSoldier s : of(key)) if (s.isAlive() && s.squad == squad) n++;
        return n;
    }

    // ---------------- clearing ----------------

    /** A nuclear strike removes only the hostile garrison. clear(town) would erase allied posts too. */
    public static void suppress(ServerLevel l,int town){
        CampaignCitySiege.infantryOrders.removeIf(o->o.town==town);
        REINFORCEMENTS.remove(town);
        MotorArtillery.cancelTown(town);
        SEEN.remove(town);
        SEARCH.remove(town);
        SQUADS.values().removeIf(q->q.town==town);
        WAITING.remove(town);
        Set<SiegeSoldier> set=BY_TOWN.remove(town);
        if(set!=null)for(SiegeSoldier s:set)if(!s.isRemoved())s.discard();
        var remote=com.yourname.radaraddon.campaign.RegionOrders.remoteGroups(l);
        if(remote.suppress(town))com.yourname.radaraddon.campaign.RegionOrders.remoteDirty(l);
    }

    /** Discards every soldier of the town (taken, siege over, town gone) and forgets it. */
    public static void clear(int town) {
        REINFORCEMENTS.remove(town);
        SiegePosts.clearTown(town);
        MotorArtillery.cancelTown(town);
        SEEN.remove(town);
        SEARCH.remove(town);
        SQUADS.values().removeIf(q -> q.town == town);
        FIRST.remove(town);
        Set<SiegeSoldier> set = BY_TOWN.remove(town);
        SECTORS.remove(town);
        WAITING.remove(town);
        if (set == null || set.isEmpty()) return;
        int n = 0;
        for (SiegeSoldier s : new ArrayList<>(set)) if (!s.isRemoved()) { s.discard(); n++; }
        RadarAddonMod.LOGGER.info("[Siege] town {} infantry cleared ({} soldiers)", town, n);
    }

    /** Every town (city_siege switched off). CZ-G: a stronghold's soldiers stay (they do not depend on city_siege). */
    public static void clearAll() {
        REINFORCEMENTS.clear();
        SiegePosts.clearAll();
        for (Integer town : new ArrayList<>(BY_TOWN.keySet())) if (!testTown(town) && !ContestGroundPlan.isSoldierKey(town)) clear(town);
        SECTORS.clear();
        WAITING.clear();
    }

    /** Overworld unload: forget everything (the soldiers are not saved). */
    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        REINFORCEMENTS.clear();
        SiegePosts.reset();
        BY_TOWN.clear();
        java.util.Arrays.fill(drillSquads,0);
        SECTORS.clear();
        WAITING.clear();
        SEEN.clear();
        FIRST.clear();
        SQUADS.clear();
        SEARCH.clear();
        tanks = List.of();
        enabled = false;
        SoldierPathBudget.clear();
        SoldierPlayers.WHERE.clear();   // SOLDIER-FIX1
        SoldierHearing.clear();         // SOLDIER-FIX1 review H1
    }
}
