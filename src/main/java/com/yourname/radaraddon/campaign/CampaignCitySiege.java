package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeCity;
import com.yourname.radaraddon.campaign.siege.SiegeDirector;
import com.yourname.radaraddon.campaign.siege.SiegeDirectorInput;
import com.yourname.radaraddon.campaign.siege.SiegeGate;
import com.yourname.radaraddon.campaign.siege.SiegeOrder;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeSeeds;
import com.yourname.radaraddon.campaign.siege.SiegeTally;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * PL-016 S3 (user 11-06): town sieges in the campaign. With {@code city_siege} on, a built town whose prerequisites hold
 * (SiegeGate: the node nearest it taken; the capital only after every other town) comes under siege when a player comes into it;
 * its sectors (saved seeds, cut over the town's disc) are captured by head count, holding and taking pay cheques, the director
 * sends helicopters and attack aircraft (tank orders are queued for S5), and a town taken is the players' for good.
 * Runs once a second from CampaignRuntime after CampaignFront.tick. Rules live in campaign.siege (pure, offline-checked); this
 * class counts, pays, spawns, announces and saves. Server only; top-level; static state cleared on level unload.
 */
public final class CampaignCitySiege {
    static final int ZONES = CampaignCityData.ZONES;
    /** Aircraft of a town's siege: their own group range, far from the strongholds' -(1000 + site id); still siege units
     *  (CampaignFront.siegeUnit: group <= -1000), so exempt from fighter/bomber caps like stronghold aircraft, never from live_limit. */
    static final int GROUP_BASE = 900000;
    /** Siege aircraft types (CampaignSiege indices): gun helicopter, anti-aircraft helicopter, attack jet, bomber. */
    static final int GUN_HELI = 2, AA_HELI = 11, JET = 8, BOMBER = 4;
    /** A start needs a player this far into the town's edge; "in town" and "near" for the rules. */
    static final int START_IN = 50, IN_TOWN = 200, NEAR = 300;
    /** A prerequisite hint at most this often per player (ticks). */
    static final long HINT_GAP = 5 * 60 * 20;
    /** Seconds a player's recent presence in a sector is remembered for a take's reward. */
    static final int RECENT = 60;
    /** Enemies this close to a player are "in contact" for the director. */
    static final double CONTACT = 60;
    /** S5 consumes these; an order older than this (ticks) is dropped. */
    static final long ORDER_TTL = 30 * 20;

    public static final ArrayDeque<CampaignSiegeTankOrder> tankOrders = new ArrayDeque<>();

    private static final SiegeSectors[] SECTORS = new SiegeSectors[ZONES];
    @SuppressWarnings("unchecked")
    private static final CompletableFuture<SiegeSectors>[] PREP = new CompletableFuture[ZONES];
    private static final SiegeCity[] CITY = new SiegeCity[ZONES];
    /** Per zone: player -> seconds in town this siege; per zone and sector: player -> recent seconds (0..RECENT). */
    @SuppressWarnings("unchecked")
    private static final Map<UUID, Integer>[] TOWN = new Map[ZONES];
    private static final List<List<Map<UUID, Integer>>> RECENT_IN = new ArrayList<>();
    private static final Map<UUID, Long> HINTED = new HashMap<>();
    private static final Map<UUID, Float> HEALTH = new HashMap<>();
    private static final Set<UUID> DEAD = new HashSet<>();
    private static int deaths;
    private static double damage;
    /** Players who already got a town's sector outlines (the snapshot sends them once). */
    @SuppressWarnings("unchecked")
    private static final Set<UUID>[] SHAPES_SENT = new Set[ZONES];

    private CampaignCitySiege() {}

    static int group(int zone) {
        return -(GROUP_BASE + zone);
    }

    public static boolean enabled(CampaignSavedData d) {
        return d.config.get("city_siege") >= 0.5;
    }

    /** Level unload: forget everything transient (the saved state is in CampaignCityData). */
    public static void clear() {
        java.util.Arrays.fill(SECTORS, null);
        java.util.Arrays.fill(PREP, null);
        java.util.Arrays.fill(CITY, null);
        java.util.Arrays.fill(TOWN, null);
        java.util.Arrays.fill(SHAPES_SENT, null);
        RECENT_IN.clear();
        HINTED.clear();
        HEALTH.clear();
        DEAD.clear();
        tankOrders.clear();
        deaths = 0;
        damage = 0;
    }

    /** Once a second (CampaignRuntime, after CampaignFront.tick). */
    public static void tick(ServerLevel l, CampaignSavedData d) {
        if (!enabled(d)) return;
        CampaignCityData cd = CampaignCityData.get(l);
        while (!tankOrders.isEmpty() && d.clock - tankOrders.peekFirst().at > ORDER_TTL) {
            CampaignSiegeTankOrder o = tankOrders.pollFirst();
            RadarAddonMod.LOGGER.info("[Siege] zone {} tank order x{} -> sector {} dropped (not taken in 30 s)", o.zone, o.count, o.sector);
        }
        watchHealth(l, d);
        for (int zone = 0; zone < ZONES; zone++) {
            if (cd.state[zone] != CampaignCityData.BUILT || cd.taken[zone]) continue;
            SiegeCity city = city(cd, zone);
            if (city == null) { maybeStart(l, d, cd, zone); continue; }
            run(l, d, cd, zone, city);
        }
    }

    // ---------------- start ----------------

    private static void maybeStart(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone) {
        Vec3 c = centre(cd, zone);
        List<ServerPlayer> in = players(l, d, c, cd.radius[zone] + START_IN);
        if (in.isEmpty()) return;
        boolean capital = zone == CampaignCities.CAPITAL_ZONE;
        boolean busy = CampaignFront.current(d) != null || anotherSiege(cd, zone);
        int why = SiegeGate.check(true, capital, cd.taken, zone, nearestNodeTaken(d, zone, c), busy);
        if (why != SiegeGate.OK) {
            String words = SiegeGate.words(why);
            if (!words.isEmpty()) for (ServerPlayer p : in) {
                Long last = HINTED.get(p.getUUID());
                if (last != null && d.clock - last < HINT_GAP) continue;
                HINTED.put(p.getUUID(), d.clock);
                p.sendSystemMessage(Component.literal("§e[攻城] " + words));
            }
            return;
        }
        SiegeSectors sec = sectors(l, cd, zone);
        if (sec == null) return;   // still cutting (planner pool); next second
        SiegeCity city = SiegeCity.of(zone, capital, sec, cd.x[zone], cd.z[zone], cd.seed[zone]);
        CITY[zone] = city;
        cd.siege[zone] = city.pack();
        cd.setDirty();
        all(l, "§c[攻城] " + townName(zone) + "攻城开始！共 " + sec.zones.size() + " 个区块，全部拿下即攻占（城的区块边界在 Xaero 世界地图上）");
        RadarAddonMod.LOGGER.info("[Siege] zone {} siege begins: {} sectors {}", zone, sec.zones.size(), sec.zones);
    }

    /** The siege state of a zone: in memory, or loaded from the save (null when there is no siege or its sectors are not ready). */
    private static SiegeCity city(CampaignCityData cd, int zone) {
        if (CITY[zone] != null) return CITY[zone];
        int[] saved = cd.siege[zone];
        if (saved == null) return null;
        SiegeSectors sec = SECTORS[zone];
        if (sec == null) {
            sec = cutFromSeeds(cd, zone);
            if (sec == null) return null;
        }
        SiegeCity city = SiegeCity.of(zone, zone == CampaignCities.CAPITAL_ZONE, sec, cd.x[zone], cd.z[zone], cd.seed[zone]);
        if (!city.unpack(saved)) {
            RadarAddonMod.LOGGER.warn("[Siege] zone {} saved siege does not fit its sectors; starting the sectors fresh", zone);
        }
        CITY[zone] = city;
        return city;
    }

    /** The zone's sectors once cut; null while the cut (or the plan it needs) is running on the planner pool. */
    private static SiegeSectors sectors(ServerLevel l, CampaignCityData cd, int zone) {
        if (SECTORS[zone] != null) return SECTORS[zone];
        SiegeSectors fromSeeds = cutFromSeeds(cd, zone);
        if (fromSeeds != null || PREP[zone] != null) return fromSeeds;
        int cx = cd.x[zone], cz = cd.z[zone], r = cd.radius[zone];
        CityPlan plan = CampaignCityBuild.plannedOrNull(zone);
        CompletableFuture<CityPlan> source = plan != null ? CompletableFuture.completedFuture(plan) : CampaignCityBuild.replan(cd, zone);
        if (source == null) {
            RadarAddonMod.LOGGER.warn("[Siege] zone {} has no plan and no ground snapshot: no siege", zone);
            return null;
        }
        PREP[zone] = source.thenApplyAsync(p -> SiegeSectors.cut(SiegeSeeds.of(p), SiegeSeeds.disc(cx, cz, r)), CampaignCityBuild.pool());
        return null;
    }

    /** Sectors from the saved seeds (cut once on the planner pool, then cached); null while cutting or without saved seeds. */
    private static SiegeSectors cutFromSeeds(CampaignCityData cd, int zone) {
        if (SECTORS[zone] != null) return SECTORS[zone];
        CompletableFuture<SiegeSectors> f = PREP[zone];
        if (f != null) {
            if (!f.isDone()) return null;
            PREP[zone] = null;
            try {
                SiegeSectors sec = f.join();
                if (sec.zones.isEmpty()) { RadarAddonMod.LOGGER.warn("[Siege] zone {} cut gave no sectors", zone); return null; }
                SECTORS[zone] = sec;
                if (cd.siegeSeeds[zone].length == 0) { cd.siegeSeeds[zone] = SiegeSeeds.pack(sec.zones); cd.setDirty(); }
                return sec;
            } catch (RuntimeException e) {
                RadarAddonMod.LOGGER.error("[Siege] zone {} sector cut failed", zone, e);
                return null;
            }
        }
        List<SiegeZone> seeds = SiegeSeeds.unpack(cd.siegeSeeds[zone]);
        if (seeds.isEmpty()) return null;
        int cx = cd.x[zone], cz = cd.z[zone], r = cd.radius[zone];
        PREP[zone] = CompletableFuture.supplyAsync(() -> SiegeSectors.cut(seeds, SiegeSeeds.disc(cx, cz, r)), CampaignCityBuild.pool());
        return null;
    }

    private static boolean anotherSiege(CampaignCityData cd, int zone) {
        for (int z = 0; z < ZONES; z++) if (z != zone && cd.siege[z] != null && !cd.taken[z]) return true;
        return false;
    }

    /** The node nearest the town is taken: its stronghold captured (or the nearest point is a captured stronghold); a zone with no node at all counts as taken. */
    static boolean nearestNodeTaken(CampaignSavedData d, int zone, Vec3 c) {
        double best = Double.MAX_VALUE;
        boolean taken = true;
        for (CampaignNode n : d.nodes.values()) {
            if (n.zone != zone || n.nuked || !Double.isFinite(n.pos.lengthSqr())) continue;
            double dist = CampaignFront.flat(n.pos, c);
            if (dist < best) {
                best = dist;
                CampaignSite s = CampaignFront.siteOfNode(d, n.id);
                taken = s != null && s.state == CampaignSite.CAPTURED;
            }
        }
        for (CampaignSite s : d.sites) {
            if (s.zone != zone || s.state != CampaignSite.CAPTURED || s.pos == null) continue;
            double dist = CampaignFront.flat(s.pos, c);
            if (dist < best) { best = dist; taken = true; }
        }
        return taken;
    }

    // ---------------- the running siege ----------------

    private static void run(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone, SiegeCity city) {
        SiegeSectors sec = SECTORS[zone];
        if (sec == null) return;
        Vec3 c = centre(cd, zone);
        int r = cd.radius[zone];
        if (TOWN[zone] == null) TOWN[zone] = new HashMap<>();
        while (RECENT_IN.size() <= zone) RECENT_IN.add(null);
        if (RECENT_IN.get(zone) == null) { List<Map<UUID, Integer>> m = new ArrayList<>(); for (int i = 0; i < city.sectors; i++) m.add(new HashMap<>()); RECENT_IN.set(zone, m); }
        List<Map<UUID, Integer>> recent = RECENT_IN.get(zone);

        SiegeTally tally = new SiegeTally(city.sectors);
        List<ServerPlayer> near = players(l, d, c, r + NEAR), inTown = new ArrayList<>();
        Map<UUID, Integer> where = new HashMap<>();
        for (ServerPlayer p : near) {
            Vec3 at = CampaignIntel.playerPos(p);
            if (CampaignFront.flat(at, c) <= r + IN_TOWN) { inTown.add(p); TOWN[zone].merge(p.getUUID(), 1, Integer::sum); }
            int s = SiegeTally.sectorOf(sec, at.x, at.y, at.z, ground(l, at), CampaignIntel.airborne(l, p));
            if (s >= 0) { tally.players[s]++; where.put(p.getUUID(), s); }
        }
        for (int i = 0; i < city.sectors; i++) {
            final int sector = i;
            Map<UUID, Integer> m = recent.get(sector);
            for (Map.Entry<UUID, Integer> e : where.entrySet()) if (e.getValue() == sector) m.merge(e.getKey(), 1, (a, b) -> Math.min(RECENT, a + b));
            m.replaceAll((u, v) -> where.getOrDefault(u, -1) == sector ? v : v - 1);
            m.values().removeIf(v -> v <= 0);
        }
        int liveTanks = 0, contact = 0;
        for (CampaignUnit u : d.units.values()) {
            if (!u.alive()) continue;
            if (u.kind == CampaignKind.T72 && CampaignFront.flat(u.pos, c) <= r + NEAR) {
                liveTanks++;
                tally.enemy(sec, u.pos.x, u.pos.y, u.pos.z, ground(l, u.pos));
            }
            if ((u.kind == CampaignKind.T72 || u.group == group(zone)) && touches(u.pos, near)) contact++;
        }

        city.step(tally.players, tally.enemies, !inTown.isEmpty(), !near.isEmpty(), 1);
        for (int[] ev : city.events) {
            switch (ev[0]) {
                case SiegeCity.EV_TAKE: {
                    int s = ev[1];
                    pay(d, recent.get(s), ev[2], "take:" + zone + ":" + s + ":" + Math.round(city.clock));
                    all(l, "§9[攻城] " + townName(zone) + "：拿下" + sec.zones.get(s).name() + (ev[2] > 0 ? "（+" + ev[2] + " 券）" : ""));
                    RadarAddonMod.LOGGER.info("[Siege] zone {} sector {} taken ({} cheques)", zone, s, ev[2]);
                    break;
                }
                case SiegeCity.EV_LOST:
                    all(l, "§c[攻城] " + townName(zone) + "：" + sec.zones.get(ev[1]).name() + " 失守");
                    RadarAddonMod.LOGGER.info("[Siege] zone {} sector {} lost", zone, ev[1]);
                    break;
                case SiegeCity.EV_HOLD: {
                    Map<UUID, Integer> here = new HashMap<>();
                    for (ServerPlayer p : inTown) here.put(p.getUUID(), 1);
                    pay(d, here, ev[2], "hold:" + zone + ":" + Math.round(city.clock));
                    break;
                }
                case SiegeCity.EV_WIN:
                    pay(d, TOWN[zone], ev[2], "win:" + zone);
                    cd.taken[zone] = true;
                    all(l, "§9[攻城] " + townName(zone) + "已攻占！城市永久归所有玩家，城防停火（+" + ev[2] + " 券）");
                    RadarAddonMod.LOGGER.info("[Siege] zone {} taken for good ({} cheques)", zone, ev[2]);
                    break;
                default:
            }
        }
        if (cd.taken[zone]) {
            cd.siege[zone] = null;
            CITY[zone] = null;
            TOWN[zone] = null;
            RECENT_IN.set(zone, null);
            for (CampaignUnit u : d.units.values()) if (u.group == group(zone) && u.alive()) { u.task = "RETURN"; u.hostile = null; }
            cd.setDirty();
            return;
        }
        if (d.clock % 100 == 0) director(l, d, cd, zone, city, sec, inTown, liveTanks, contact);
        cd.siege[zone] = city.pack();
        cd.setDirty();
    }

    private static boolean touches(Vec3 at, List<ServerPlayer> players) {
        for (ServerPlayer p : players) if (CampaignIntel.playerPos(p).distanceTo(at) <= CONTACT) return true;
        return false;
    }

    // ---------------- the director's orders ----------------

    private static void director(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone, SiegeCity city, SiegeSectors sec,
                                 List<ServerPlayer> inTown, int liveTanks, int contact) {
        SiegeDirectorInput in = new SiegeDirectorInput();
        city.fill(in);
        in.players = inTown.size();
        in.newDeaths = deaths;
        in.newDamage = damage;
        deaths = 0;
        damage = 0;
        in.enemiesNear = contact;
        in.liveTanks = liveTanks;
        in.infantry = false;
        for (ServerPlayer p : inTown) if (CampaignIntel.airborne(l, p)) in.playersFlying = true;
        SiegeOrder o = city.director.step(in, 5);
        if (o == null || inTown.isEmpty()) return;
        RadarAddonMod.LOGGER.info("[Siege] zone {} director {}", zone, o);
        ServerPlayer target = inTown.get((int) Math.floorMod(d.clock / 100, (long) inTown.size()));
        switch (o.kind) {
            case SiegeDirector.TANKS: {
                if (o.target < 0 || o.target >= sec.zones.size()) return;
                SiegeZone t = sec.zones.get(o.target);
                tankOrders.addLast(new CampaignSiegeTankOrder(zone, o.count, o.target, t.x + .5, t.z + .5, d.clock));
                break;
            }
            case SiegeDirector.GUN_HELI: for (int i = 0; i < o.count; i++) fly(l, d, cd, zone, GUN_HELI, target); break;
            case SiegeDirector.AA_HELI: for (int i = 0; i < o.count; i++) fly(l, d, cd, zone, AA_HELI, target); break;
            case SiegeDirector.JET: fly(l, d, cd, zone, JET, target); break;
            case SiegeDirector.BOMBERS: fly(l, d, cd, zone, BOMBER, target); fly(l, d, cd, zone, BOMBER, target); break;
            default:   // infantry: S8
        }
    }

    /** One siege aircraft, owned by the nearest intact node, entering ENTRY_R out on a random bearing, sent at the town (as CampaignFront.aim does for a stronghold). */
    private static void fly(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone, int type, ServerPlayer target) {
        Vec3 c = centre(cd, zone);
        CampaignNode from = null;
        double best = Double.MAX_VALUE;
        for (CampaignNode n : d.nodes.values()) {
            if (n.disabled || n.nuked || !Double.isFinite(n.pos.lengthSqr())) continue;
            double dist = CampaignFront.flat(n.pos, c);
            if (dist < best) { best = dist; from = n; }
        }
        if (from == null) return;
        CampaignKind k = CampaignSiege.KIND[type];
        double base = cd.ey[zone], a = l.random.nextDouble() * Math.PI * 2;
        Vec3 at = new Vec3(c.x + Math.cos(a) * CampaignFront.ENTRY_R, base + (k == CampaignKind.HELI ? CampaignRuntime.HELI_ALT : k == CampaignKind.BOMBER ? 200 : 220), c.z + Math.sin(a) * CampaignFront.ENTRY_R);
        CampaignUnit u = CampaignRuntime.newUnit(d, from, k, at);
        u.blueprint = CampaignSiege.blueprint(type, u.contact);
        u.group = group(zone);
        u.battleNode = u.node;
        u.reinforcement = true;
        u.task = "REINFORCE";
        u.hostile = target.getUUID();
        u.lastKnown = new Vec3(c.x, base + (k == CampaignKind.HELI ? 70 : 180), c.z);
        u.lastSeen = d.clock;
        Vec3 dir = new Vec3(c.x - at.x, 0, c.z - at.z);
        u.vel = (dir.lengthSqr() < 1 ? new Vec3(0, 0, 1) : dir.normalize()).scale(u.kind.speed);
        d.setDirty();
    }

    // ---------------- players, pay, words ----------------

    /** Players (not exempt) within r of c, horizontally. */
    private static List<ServerPlayer> players(ServerLevel l, CampaignSavedData d, Vec3 c, double r) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : l.players()) {
            if (CampaignIntel.exempt(d, p)) continue;
            if (CampaignFront.flat(CampaignIntel.playerPos(p), c) <= r) out.add(p);
        }
        return out;
    }

    /** Deaths and health lost since the last look, for the director (players only; vehicle damage is not counted yet). */
    private static void watchHealth(ServerLevel l, CampaignSavedData d) {
        for (ServerPlayer p : l.players()) {
            if (CampaignIntel.exempt(d, p)) continue;
            UUID id = p.getUUID();
            boolean dead = p.isDeadOrDying();
            if (dead && DEAD.add(id)) deaths++;
            if (!dead) DEAD.remove(id);
            float hp = p.getHealth(), max = Math.max(1f, p.getMaxHealth());
            Float before = HEALTH.put(id, hp);
            if (before != null && hp < before) damage += (before - hp) / max;
        }
    }

    /** Ground under a body: the heightmap where its chunk is loaded, else the body's own height (no chunk is loaded for this). */
    private static int ground(ServerLevel l, Vec3 at) {
        BlockPos b = BlockPos.containing(at.x, at.y, at.z);
        if (!l.isLoaded(b)) return b.getY();
        return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ());
    }

    /** Splits money among the players by weight (seconds); reward ids stay unique per tag and player. */
    private static void pay(CampaignSavedData d, Map<UUID, Integer> weights, int money, String tag) {
        if (money <= 0 || weights == null || weights.isEmpty()) return;
        long total = 0;
        for (int w : weights.values()) total += Math.max(0, w);
        if (total <= 0) return;
        for (Map.Entry<UUID, Integer> e : weights.entrySet()) {
            int m = (int) Math.floor(money * (double) Math.max(0, e.getValue()) / total);
            if (m <= 0) continue;
            UUID id = UUID.nameUUIDFromBytes(("siege:" + tag + ":" + e.getKey()).getBytes(StandardCharsets.UTF_8));
            CompoundTag w = new CompoundTag();
            w.putUUID("player", e.getKey());
            w.putInt("money", m);
            w.putInt("rp", 0);
            w.putBoolean("paid", false);
            d.rewards.putIfAbsent(id, w);
        }
        d.setDirty();
    }

    private static Vec3 centre(CampaignCityData cd, int zone) {
        return new Vec3(cd.x[zone] + .5, cd.ey[zone], cd.z[zone] + .5);
    }

    private static String townName(int zone) {
        return zone == CampaignCities.CAPITAL_ZONE ? "首都" : "第 " + (zone + 1) + " 区城市";
    }

    private static void all(ServerLevel l, String text) {
        l.getServer().getPlayerList().broadcastSystemMessage(Component.literal(text), false);
    }

    // ---------------- snapshot (S2 HUD and Xaero overlay read it) ----------------

    /**
     * The running siege for the snapshot key {@code siege} (null when none): zone, capital, name, the player's sector, held / all,
     * holding paid / cap, the director's phase, and per sector {kind, letter, holder, v x 1000, status}; the sector outlines
     * ({@code shapes}: per sector a list of loops of x,z ints) only the first time this player is sent this town.
     */
    public static CompoundTag view(ServerLevel l, CampaignSavedData d, ServerPlayer p) {
        if (!enabled(d)) return null;
        for (int zone = 0; zone < ZONES; zone++) {
            SiegeCity city = CITY[zone];
            SiegeSectors sec = SECTORS[zone];
            if (city == null || sec == null || city.won()) continue;
            CompoundTag t = new CompoundTag();
            t.putInt("zone", zone);
            t.putBoolean("capital", city.capital);
            t.putString("name", townName(zone));
            Vec3 at = CampaignIntel.playerPos(p);
            t.putInt("here", SiegeTally.sectorOf(sec, at.x, at.y, at.z, ground(l, at), CampaignIntel.airborne(l, p)));
            t.putInt("held", city.held());
            t.putInt("paid", city.income.holdPaid);
            t.putInt("cap", city.income.holdCap());
            t.putInt("phase", city.director.phase);
            t.putBoolean("paused", city.paused());
            ListTag rows = new ListTag();
            for (int i = 0; i < city.sectors; i++) {
                SiegeZone z = sec.zones.get(i);
                CompoundTag a = new CompoundTag();
                a.putByte("kind", (byte) z.kind);
                a.putString("letter", z.letter);
                a.putInt("x", z.x);
                a.putInt("z", z.z);
                a.putByte("holder", (byte) city.cap[i].holder);
                a.putShort("v", (short) Math.round(city.cap[i].v * 1000));
                a.putByte("status", (byte) city.cap[i].status);
                rows.add(a);
            }
            t.put("sectors", rows);
            if (SHAPES_SENT[zone] == null) SHAPES_SENT[zone] = new HashSet<>();
            if (SHAPES_SENT[zone].add(p.getUUID())) {
                ListTag shapes = new ListTag();
                for (int i = 0; i < city.sectors; i++) {
                    ListTag loops = new ListTag();
                    for (List<int[]> loop : sec.outlines.get(i)) {
                        int[] flat = new int[loop.size() * 2];
                        for (int k = 0; k < loop.size(); k++) { flat[2 * k] = loop.get(k)[0]; flat[2 * k + 1] = loop.get(k)[1]; }
                        loops.add(new net.minecraft.nbt.IntArrayTag(flat));
                    }
                    shapes.add(loops);
                }
                t.put("shapes", shapes);
            }
            return t;
        }
        return null;
    }

    /** The HUD's state words for a sector status (SiegeCapture). */
    static String statusWords(int status) {
        switch (status) {
            case SiegeCapture.CAPTURING: return "正在占领";
            case SiegeCapture.CONTESTED: return "争夺中";
            case SiegeCapture.BLOCKED: return "敌军过多";
            case SiegeCapture.LOSING: return "正在失守";
            default: return "";
        }
    }
}
