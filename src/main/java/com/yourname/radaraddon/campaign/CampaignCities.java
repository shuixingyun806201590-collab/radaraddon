package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CitySiting;
import com.yourname.radaraddon.campaign.city.CityTerrain;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * CITY-2 (PL-009 option B): the campaign's towns, sited from generator heights (no chunk is loaded or generated), then saved for
 * good. A sited city is a road vertex ({@link CampaignRoads#vertices}) whose disc the other roads go round.
 * <p>CITY-31 (user 11-05 "这波做完 然后就是开始做自动刷出了"; on by default since 11-06 "加入到控制区里面自然刷新 默认开启",
 * {@code /campaign config cities 0} turns it off): with {@code cities 1} the towns come by themselves where
 * the players go. First the capital: the search the test command runs (CitySiting.capitalSite, the ground made when nothing fits),
 * round the first player, told to everyone. Then whenever a player is farther than CitySiting.TOWN_REACH from every town, one is
 * sited for him TOWN_NEAR..TOWN_FAR away in a zone (CitySiting.townFor, on its own thread), up to {@code towns_per_zone} a zone
 * (a town only sited far from every player gives its place up); the players near it are told where. A town is begun when a
 * player comes near it, with no road to wait for (CampaignCityBuild).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignCities {
    static final int ZONES = CampaignRoadData.ZONES;
    /** Every this many ticks the towns are looked at (a search runs on its own thread meanwhile). */
    static final int SCORE_EVERY = 10;
    static final CityParams PARAMS = new CityParams();
    static { PARAMS.radius = CityParams.TOWN_RADIUS; }
    /** CITY-21: the test command's way in for a capital lies this far past its rim (inside the snapshot; CampaignCityBuild knows it by that). */
    static final int CAPITAL_WAY_IN = CitySiting.CAPITAL_WAY_IN;
    /** CITY-31: players this near a town hear about it (sited, begun, planned, built). */
    static final int TELL_NEAR = 2000;
    /** CITY-31: after a search for a player's town found nothing, the next one waits this many ticks. */
    static final int TOWN_RETRY = 600;

    private CampaignCities() {}

    static boolean enabled(CampaignSavedData d) {
        return d.initialized && d.config.get("cities") > 0;
    }

    /** CITY-31: how many towns a zone holds (config towns_per_zone, 1..PER_ZONE). */
    static int perZone(CampaignSavedData d) {
        return (int) Math.max(1, Math.min(d.zoneCount()==1?CampaignCityData.PER_ZONE:6, d.config.get("towns_per_zone")));
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!CampaignProtection.active(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!enabled(d) || d.regions.size() != d.zoneCount()) return;   // ZONE-1: one zone in a single-zone campaign
        CampaignCityData cd = CampaignCityData.get(l);
        if (JOB != null) { searchStep(l, cd); return; }       // CITY-21: the capital's search; no town sited meanwhile
        if (TOWN_JOB != null) { townStep(l, d, cd); return; }  // CITY-31: a player's town being looked for
        if (l.getGameTime() % SCORE_EVERY != 0) return;
        List<net.minecraft.server.level.ServerPlayer> players = new ArrayList<>();
        for (net.minecraft.server.level.ServerPlayer pl : l.players()) if (cityPlayer(pl)) players.add(pl);
        if (players.isEmpty()) return;
        if (!CAPITAL_HELD && !capitalStands(l, cd)) {
            if (l.getGameTime() >= retryAt) {
                autoCapital(l, d, cd, players.get(misses % players.size()));
                return;
            }
        }
        if (l.getGameTime() < TOWN_NEXT) return;
        if(d.zoneCount()==1 && (d.paused || !d.enabled || cd.freeSlot(0,perZone(d))<0 ||
                !MainlandBudget.canSearch(l.getServer().getAverageTickTime())))return;
        autoTown(l, d, cd, players);
    }

    // ------------------------------------------------------------------ CITY-31: towns where the players go

    /**
     * CITY-31: the world has its capital, or one is on its way: sited by a search (its own way in), begun or standing - or sited the old
     * way (anywhere in zone 0) but near a player, begun or with a road fixed to it. A capital sited the old way far from every player
     * and the roads is looked for again round the players (searchStep gives the old site up).
     */
    private static boolean capitalStands(ServerLevel l, CampaignCityData cd) {
        for (int k = 0; k < CampaignCityData.SLOTS; k++) {
            if (!CityParams.capitalRadius(cd.radius[k])) continue;
            int st = cd.state[k];
            if (st == CampaignCityData.BUILDING || st == CampaignCityData.BUILT) return true;
            if (st != CampaignCityData.SITED) continue;
            if (cd.own[k] || CampaignCityBuild.begun(k) || CampaignCityBuild.roadEnd(l, k, cd) != null) return true;
            if (nearestPlayer(l, cd.x[k], cd.z[k]) <= CitySiting.TOWN_DROP) return true;
        }
        return false;
    }

    static boolean cityPlayer(net.minecraft.server.level.ServerPlayer pl) {
        return !pl.isSpectator() && pl.isAlive() && !(pl instanceof net.minecraftforge.common.util.FakePlayer)
                && !pl.getClass().getName().equals("com.verr1.taov.unstable.blocks.AiBoundFakePlayer")
                && pl.getServer() != null && pl.getServer().getPlayerList().getPlayer(pl.getUUID()) == pl;
    }

    private static long retryAt;
    private static int misses;
    private static void backoff(ServerLevel level) {
        retryAt = level.getGameTime() + (1200L << Math.min(3, misses));
        misses = Math.min(4, misses + 1);
    }

    private static double nearestPlayer(ServerLevel l, double x, double z) {
        double best = Double.MAX_VALUE;
        for (net.minecraft.server.level.ServerPlayer pl : l.players()) { if (!cityPlayer(pl)) continue; var q = CampaignIntel.playerPos(pl); best = Math.min(best, Math.hypot(q.x - x, q.z - z)); }
        return best;
    }

    /** CITY-31: the capital looked for by itself round a player (the test command's search; everyone told). */
    private static void autoCapital(ServerLevel l, CampaignSavedData d, CampaignCityData cd, net.minecraft.server.level.ServerPlayer pl) {
        var q = CampaignIntel.playerPos(pl);
        CAPITAL_BY = null;
        AUTO = true;
        CAPITAL_TRIED = 0;
        CAPITAL_ONLY = -1;
        startSearch(l, d, cd, (int) Math.floor(q.x), (int) Math.floor(q.z), pl.getYRot());
        RadarAddonMod.LOGGER.info("Campaign cities: the capital looked for by itself round {} at {},{}", pl.getGameProfile().getName(), (int) q.x, (int) q.z);
        tell(l, -1, "战役城镇已开启：先给这个世界找首都的位置（后台算，一般一分钟内），找到后告诉大家；之后陆续安排普通城镇");
    }

    /** CITY-31: the player whose town is being looked for, the places of the towns given to the search (by index), the next try. */
    private static java.util.concurrent.CompletableFuture<int[]> TOWN_JOB;
    private static java.util.UUID TOWN_FOR;
    private static int[] TOWN_PLACES = new int[0];
    private static long TOWN_NEXT;
    private static int TOWN_TURN;
    private static java.util.concurrent.ExecutorService townPool;

    /** CITY-31: the town search's own thread (a search reads tens of thousands of generator heights; the plans are not held up). */
    private static synchronized java.util.concurrent.ExecutorService townPool() {
        if (townPool == null) townPool = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "radaraddon-town-search"); t.setDaemon(true); return t; });
        return townPool;
    }

    /**
     * CITY-31: the players in turn, one a look: a player farther than TOWN_REACH from every town (any state) gets a search for his town
     * on its own thread: CitySiting.townFor over the zones (their polygons and no-go discs), the towns there are and the players.
     */
    private static void autoTown(ServerLevel l, CampaignSavedData d, CampaignCityData cd, List<net.minecraft.server.level.ServerPlayer> players) {
        net.minecraft.server.level.ServerPlayer pl = players.get(Math.floorMod(TOWN_TURN++, players.size()));
        var q = CampaignIntel.playerPos(pl);
        int px = (int) Math.floor(q.x), pz = (int) Math.floor(q.z);
        List<int[]> towns = new ArrayList<>();
        List<Integer> places = new ArrayList<>();
        for (int k = 0; k < CampaignCityData.SLOTS; k++) {
            if (!cd.vertex(k)) continue;
            boolean onlySited = cd.state[k] == CampaignCityData.SITED && !CampaignCityBuild.begun(k);
            towns.add(new int[]{cd.x[k], cd.z[k], cd.radius[k], onlySited ? 1 : 2, 0, CampaignCityData.zoneOf(k)});
            places.add(k);
        }
        boolean mainland=d.zoneCount()==1;
        if (!mainland && !CitySiting.wantsTown(px, pz, towns)) return;
        if(!mainland) for (int i = 0; i < towns.size(); i++) if (towns.get(i)[3] == 1 && CampaignCityBuild.roadEnd(l, places.get(i), cd) != null) towns.get(i)[4] = 1;   // a road fixed to it: kept
        int zones = d.regions.size();   // ZONE-1: the zones there are (4, or 1); slot k still lies in zone k % ZONES
        double[][] zx = new double[zones][], zz = new double[zones][];
        List<List<double[]>> avoid = new ArrayList<>();
        for (int k = 0; k < zones; k++) { CampaignRegion r = d.regions.get(k); zx[k] = r.x.clone(); zz[k] = r.z.clone(); avoid.add(avoid(l, d, k)); }
        List<int[]> at = new ArrayList<>();
        for (net.minecraft.server.level.ServerPlayer o : players) { var oq = CampaignIntel.playerPos(o); at.add(new int[]{(int) oq.x, (int) oq.z}); }
        int per = perZone(d);
        CityTerrain t = genTerrain(l);
        long world = l.getSeed();
        var snapshot=mainland?com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot.capture(l.getServer(),world):null;
        var guide=snapshot==null?null:snapshot.guide();
        long attempt=l.getGameTime()/10;
        TOWN_FOR = mainland?null:pl.getUUID();
        TOWN_PLACES = places.stream().mapToInt(Integer::intValue).toArray();
        TOWN_JOB = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try (CampaignPlanningBudget ignored = CampaignPlanningBudget.open()) {
            int[] s = mainland ? com.yourname.radaraddon.campaign.city.MainlandTowns.pick(t,zx[0],zz[0],avoid.get(0),towns,
                    PARAMS.radius,world^attempt, guide==null?null:guide::coast) :
                    CitySiting.townFor(t, PARAMS, px, pz, zx, zz, avoid, towns, at, per, PARAMS.radius);
            if (s == null) return null;
            double approach=Math.atan2(pz-s[1],px-s[0]);
            if(guide!=null && guide.v9()){
                var road=guide.trunks().roadNear(s[0],s[1],s[3]+300);
                if(road!=null){
                    double u=road.projection(s[0],s[1]);
                    approach=Math.atan2(road.z0()+u*(road.z1()-road.z0())-s[1],road.x0()+u*(road.x1()-road.x0())-s[0]);
                }
            }
            int[] w = CampaignCityBuild.ownWayIn(t, s[0], s[1], s[3], approach);
            long seed = world ^ (0xC17L * (s[2] + 1)) ^ (s[0] * 341873128712L + s[1] * 132897987541L);
            return new int[]{s[0], s[1], s[2], s[3], s[4], w[0], w[1], w[2], (int) (seed >>> 32), (int) seed, px, pz};
            }
        }, townPool());
    }

    /** CITY-31: the player's town found: a place given up if it must be, the town sited there with its own way in, the players near told. */
    private static void townStep(ServerLevel l, CampaignSavedData d, CampaignCityData cd) {
        if (!TOWN_JOB.isDone()) return;
        int[] s;
        try { s = TOWN_JOB.get(); } catch (Exception ex) { RadarAddonMod.LOGGER.warn("Campaign cities: the town search failed", ex); s = null; }
        TOWN_JOB = null;
        if(TOWN_FOR==null){
            TOWN_NEXT=l.getGameTime()+(s==null?100:40);
            if(s==null || d.zoneCount()!=1 || !d.enabled || d.paused)return;
            // A road may have started while the detached search was running.
            for(double[] a:avoid(l,d,0))if(Math.hypot(s[0]-a[0],s[1]-a[1])<s[3]+a[2])return;
            for(int i=0;i<CampaignCityData.SLOTS;i+=ZONES)if(cd.vertex(i)&&
                Math.hypot(s[0]-cd.x[i],s[1]-cd.z[i])<s[3]+cd.radius[i]+CitySiting.TOWN_GAP)return;
        }
        if (s == null) { TOWN_NEXT = l.getGameTime() + TOWN_RETRY; RadarAddonMod.LOGGER.info("Campaign cities: no place for a town round the player (next try in {} s)", TOWN_RETRY / 20); return; }
        int x = s[0], z = s[1], zone = s[2], r = s[3];
        int replace = -1;
        if (s[4] >= 0 && s[4] < TOWN_PLACES.length) {               // the zone was full: a town only sited far from everyone gives its place up
            int k = TOWN_PLACES[s[4]];
            if (cd.state[k] == CampaignCityData.SITED && !CampaignCityBuild.begun(k) && CampaignCityBuild.roadEnd(l, k, cd) == null && !CityParams.capitalRadius(cd.radius[k])) {
                replace = k;
            }
        }
        int slot = cd.freeSlot(zone, perZone(d));
        if (slot < 0) slot = replace;
        if (slot < 0) { TOWN_NEXT = l.getGameTime() + TOWN_RETRY; return; }
        if (!CampaignCityBuild.drop(l, slot)) { TOWN_NEXT = l.getGameTime() + TOWN_RETRY; return; }
        if (slot == replace) {
            RadarAddonMod.LOGGER.info("Campaign cities: town {} at {},{} (only sited, far from every player) gives its place up for one at {},{}", slot, cd.x[slot], cd.z[slot], x, z);
            cd.unsite(slot);
        }
        cd.resite(slot, x, z, r, ((long) s[8] << 32) | (s[9] & 0xFFFFFFFFL), s[5], s[7], s[6]);
        cd.own[slot] = true;
        cd.setDirty();
        RadarAddonMod.LOGGER.info("Campaign cities: town {} (zone {}) sited at {},{} radius {}, its own way in at {},{}, for a player at {},{}", slot, zone, x, z, r, s[5], s[6], s[10], s[11]);
        for (net.minecraft.server.level.ServerPlayer pl : l.players()) {
            var q = CampaignIntel.playerPos(pl);
            double dist = Math.hypot(x - q.x, z - q.z);
            if (dist > TELL_NEAR && !pl.getUUID().equals(TOWN_FOR)) continue;
            pl.sendSystemMessage(net.minecraft.network.chat.Component.literal("[城镇] " + compass(Math.atan2(z - q.z, x - q.x)) + " " + (int) dist + " 格（" + x + ", " + z
                    + "）要建一座城镇，半径 " + r + "。已加入后台施工队列，无需靠近"));
        }
    }

    /** CITY-31: the compass word for an angle atan2(dz, dx) (Minecraft: +x east, +z south). */
    static String compass(double a) {
        String[] w = {"东", "东南", "南", "西南", "西", "西北", "北", "东北"};
        return w[Math.floorMod((int) Math.round(a / (Math.PI / 4)), 8)];
    }

    private static int rateTicks, rateWrites, recentWrites, recentPeak, peak;
    private static long rateNanos, recentNanos, recentP95, recentMax, rateStart;
    private static int rateStartTick;
    private static double measuredTps;
    private static final long[] CITY_SAMPLES = new long[100];
    static String rate() {
        return (measuredTps > 0 ? "实测 " + measuredTps + " TPS，" : "") + "最近100刻施工写入 " + recentWrites + "，单刻最高 " + recentPeak + "，平均施工耗时 "
                + (recentNanos / 100_000L / 1000.0) + " ms/刻，P95 " + (recentP95 / 1000L / 1000.0)
                + " ms，最高 " + (recentMax / 1000L / 1000.0) + " ms";
    }

    /** CITY-3: preparation and construction every tick (blocks per tick from config city_blocks_tick, shared by the places). */
    @SubscribeEvent
    public static void build(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!CampaignProtection.active(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!d.initialized || d.regions.size() != d.zoneCount()) return;
        CampaignCityData cd = CampaignCityData.get(l);
        int budget = (int) Math.max(1, d.config.get("city_blocks_tick"));
        long started = System.nanoTime();
        int written = 0;
        int undoBudget = budget;
        boolean unfinished = false;
        if (d.zoneCount() == 1 && enabled(d) && !d.paused) {
            for (int i=0; i<CampaignCityData.SLOTS; i++) {
                if (cd.state[i] == CampaignCityData.BUILDING && !CampaignCityBuild.undoing(i)
                        && cd.replanAllowed(i)) { unfinished = true; break; }
            }
        }
        boolean fast = CampaignConstruction.beginCities(l, d.zoneCount() == 1, unfinished);
        try {
            budget = MainlandBudget.blocks(budget, fast);
            int priority = enabled(d) && !d.paused ? CampaignCityBuild.nextSite(l, cd) : -1;
            boolean placing=d.zoneCount()==1 && enabled(d) && !d.paused && CampaignConstruction.enabled(l)
                    && CampaignCityBuild.placing(cd);
            int first = CampaignCityData.turn(l.getGameTime(), 0);
            for (int k = 0; k < CampaignCityData.SLOTS && budget > 0; k++) {   // CITY-31: every place, not the four zones' first ones
                int slot = CityDispatch.swap(CampaignCityData.turn(l.getGameTime(), k), first, priority);
                if(CampaignCityBuild.background(cd,slot))continue;
                if(placing && cd.state[slot]==CampaignCityData.SITED && !CampaignCityBuild.undoing(slot))continue;
                if(cd.state[slot]==CampaignCityData.NONE && !CampaignCityBuild.undoing(slot))continue;
                if ((!enabled(d) || d.paused) && !CampaignCityBuild.undoing(slot)) continue;   // cities off: nothing is prepared or built (undo still runs)
                boolean undo = CampaignCityBuild.undoing(slot);
                if (undo && undoBudget <= 0) continue;
                int used = CampaignCityBuild.tick(l, d, cd, slot, undo ? Math.min(undoBudget, budget) : budget);
                if (undo) undoBudget -= used; else written += used;
                budget -= used;
            }
            // Final shape work never consumes the front of a city's tick. Preserve the common deadline.
            if(enabled(d) && !d.paused && budget>0 && CampaignConstruction.cityWork(l)){
                CampaignConstruction.limitFinishing();
                if(placing && CampaignConstruction.moreCityWork() && CampaignConstruction.spareConstruction(l))
                    CampaignCityBuild.surveyNext(l,d,cd);
                for(int k=0;k<CampaignCityData.SLOTS && CampaignConstruction.cityWork(l);k++){
                    int slot=CampaignCityData.turn(l.getGameTime(),k);
                    if(CampaignCityBuild.background(cd,slot))CampaignCityBuild.tick(l,d,cd,slot,budget);
                }
            }
        } finally {
            CampaignConstruction.endCities();
            rateWrites += written;
            peak = Math.max(peak, written);
            CITY_SAMPLES[rateTicks] = System.nanoTime() - started;
            rateNanos += CITY_SAMPLES[rateTicks];
            if (++rateTicks == 100) {
                int tick = l.getServer().getTickCount();
                long interval = started - rateStart;
                measuredTps = rateStart != 0 && interval > 0 && tick - rateStartTick == 100
                        ? Math.min(20.0, Math.round(1.0e12 / interval) / 10.0) : 0;
                rateStart = started;
                rateStartTick = tick;
                java.util.Arrays.sort(CITY_SAMPLES);
                recentP95 = CITY_SAMPLES[94]; recentMax = CITY_SAMPLES[99];
                recentWrites = rateWrites; recentPeak = peak; recentNanos = rateNanos;
                rateTicks = rateWrites = peak = 0; rateNanos = 0;
            }
        }
        if (enabled(d) && l.getGameTime() % 20 == 0) CampaignCityAnnounce.tick(l, cd);   // CITY-11: the town's name on entering it
        if (enabled(d) && l.getGameTime() % 2 == 1) CampaignCityRoofFix.tick(l, cd, l.getGameTime());   // user 11-08: roofs laid back to front
        if (enabled(d) && l.getGameTime() % 4 == 2) CampaignCityWireFix.tick(l, cd, l.getGameTime());   // Retire legacy overhead tram chains
        if (enabled(d)) CampaignCityRepair.tick(l, cd, l.getGameTime());   // CITY-33: towns mend themselves once everyone has left
    }

    @SubscribeEvent
    public static void save(net.minecraftforge.event.level.LevelEvent.Save e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) { CampaignCityBuild.save(l); CampaignCityRepair.save(l); }
    }

    /** /campaign cities status | undo <city> (CITY-31: its place, as status lists it) | mend <city> streets|all (CITY-33 test: its damage due now) | capital [zone] (OP). */
    static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> node() {
        return net.minecraft.commands.Commands.literal("cities").requires(s -> s.hasPermission(2))
            .then(net.minecraft.commands.Commands.literal("status").executes(c -> { for (String line : CampaignCityBuild.status(c.getSource().getServer().overworld(), c.getSource().getPosition()).split("\n")) c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false); return 1; }))
            .then(net.minecraft.commands.Commands.literal("pond").then(net.minecraft.commands.Commands.argument("city", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, CampaignCityData.SLOTS - 1))
                .executes(c -> CampaignCityPonds.repair(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "city")))))
            .then(net.minecraft.commands.Commands.literal("undo").then(net.minecraft.commands.Commands.argument("city", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, CampaignCityData.SLOTS - 1))
                .executes(c -> { String r = CampaignCityBuild.undo(c.getSource().getServer().overworld(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "city")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })))
            .then(net.minecraft.commands.Commands.literal("mend").then(net.minecraft.commands.Commands.argument("city", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, CampaignCityData.SLOTS - 1))   // CITY-33 test: damage due now
                .then(net.minecraft.commands.Commands.literal("streets").executes(c -> { String r = CampaignCityRepair.mend(c.getSource().getServer().overworld(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "city"), false); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; }))
                .then(net.minecraft.commands.Commands.literal("all").executes(c -> { String r = CampaignCityRepair.mend(c.getSource().getServer().overworld(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "city"), true); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; }))))
            .then(net.minecraft.commands.Commands.literal("capital")
                .executes(c -> { String r = capital(c.getSource(), -1); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })
                .then(net.minecraft.commands.Commands.argument("zone", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                    .executes(c -> { String r = capital(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "zone")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })));
    }

    /**
     * CITY-21 (user 11-04 "然后需要加一个测试指令是能必定刷出来一个首都", then "你这我就只能看到个有人就开始 等半天还是这个 你让我看什么" and
     * "条件太苛刻了 你要么一个指令 然后就在四个控制区里面找哪里可以生成首都 或者 主动修改地形成复合要求的样子并适应地形"): /campaign cities
     * capital [zone] (OP, test). A capital - radius {@link CityParams#CAPITAL_RADIUS}, with the airport - goes where
     * {@link CitySiting#capitalSite} finds room for it and its airport (the ground levelled as hard as the plan may), worked out on the
     * planner's thread from the generator's heights (no chunk loaded, the server's ticks untouched): round the player first, then
     * anywhere in the four zones (or only the zone given). The zone it lands in has the capital; another zone's capital that is only
     * sited goes back to choosing a town's site. Its way in past the rim where the player faces (or the gentlest dry way), so it needs
     * no built road. A plan that still comes out empty or without its airport is given up and the search run again clear of it, up
     * to CAPITAL_TRIES times; no automatic site is chosen meanwhile. The player is told in chat where it went (with a teleport to
     * click), when its preparation starts, when it is planned and why a place failed. Refused while a capital stands or is built.
     */
    static String capital(net.minecraft.commands.CommandSourceStack src, int only) {
        ServerLevel l = src.getServer().overworld();
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!enabled(d) || d.regions.size() != d.zoneCount()) return "战役城镇未开启（先 /campaign config cities 1）";
        CampaignCityData cd = CampaignCityData.get(l);
        for (int z = 0; z < CampaignCityData.SLOTS; z++)
            if ((cd.state[z] == CampaignCityData.BUILDING || cd.state[z] == CampaignCityData.BUILT) && CityParams.capitalRadius(cd.radius[z]))
                return "城 " + z + " 已是首都（" + CampaignCityData.STATES[cd.state[z]] + "），先 /campaign cities undo " + z + "，拆完再试";
        int per = perZone(d);
        if (only >= 0) {
            if (only >= d.regions.size()) return "没有区 " + only + "（本战役共 " + d.regions.size() + " 个区）";
            if (place(l, cd, only, per, false) < 0) return "区 " + only + " 的城位都有城镇在建或已建成，先 undo 一座再试";
        } else if (usable(l, cd, per, d.regions.size()).length == 0) return "四个区的城位都有城镇在建或已建成，先 undo 一座再试";
        int x = (int) Math.floor(src.getPosition().x), z = (int) Math.floor(src.getPosition().z);
        CAPITAL_BY = src.getEntity() != null ? src.getEntity().getUUID() : null;
        AUTO = false;
        CAPITAL_TRIED = 0;
        CAPITAL_ONLY = only;
        CAPITAL_HELD = false;
        startSearch(l, d, cd, x, z, src.getRotation().y);
        RadarAddonMod.LOGGER.info("Campaign cities: capital looked for by command round {},{} (zone {})", x, z, only < 0 ? "any" : only);
        return "正在找放得下首都和机场的地方：先找你周围 " + CitySiting.CAPITAL_SEARCH + " 格，没有就找" + (only < 0 ? "四个区" : "区 " + only + " 全区")
                + "（后台算，一般一分钟内），找到后在聊天栏告诉你，可点击传送过去";
    }

    static final int CAPITAL_TRIES = 6;
    /** CITY-21 §11: a test capital with fewer houses is tried elsewhere (but the last try keeps what it gets). */
    static final int CAPITAL_MIN_HOUSES = 50;

    /** CITY-21 §11: the test command may still try another place after this one. */
    static boolean capitalTriesLeft() {
        return CAPITAL_FROM != null && CAPITAL_TRIED + 1 < CAPITAL_TRIES;
    }

    /** CITY-21: the test command's search for a capital's site, on the planner's thread (runtime only; one at a time). */
    private static final class CapitalJob {
        final int px, pz;
        final float yaw;
        final CitySiting.CapitalSearch progress = new CitySiting.CapitalSearch();
        java.util.concurrent.CompletableFuture<int[]> future;
        final long started = System.nanoTime();
        long told = started;

        CapitalJob(int px, int pz, float yaw) {
            this.px = px; this.pz = pz; this.yaw = yaw;
        }
    }

    private static CapitalJob JOB;
    private static java.util.UUID CAPITAL_BY;
    private static int CAPITAL_TRIED, CAPITAL_ONLY = -1;
    private static int[] CAPITAL_FROM;
    private static float CAPITAL_YAW;
    /** CITY-31: the capital's search runs by itself (no player asked: everyone is told). */
    private static boolean AUTO;
    /** CITY-31: the capital failed for good (CAPITAL_TRIES places): no automatic search again until the server stops (the command still runs). */
    private static boolean CAPITAL_HELD;

    static boolean capitalHeld() {
        return CAPITAL_HELD;
    }

    /** Zones where a capital may go: a place free there, or one a town only sited may give up (CITY-31). */
    private static int[] usable(ServerLevel l, CampaignCityData cd, int per, int zones) {
        return java.util.stream.IntStream.range(0, Math.min(zones, ZONES)).filter(z -> place(l, cd, z, per, false) >= 0).toArray();
    }

    /**
     * CITY-31: the place a capital takes in a zone: a free one, else that of a town only sited there (no work begun, no road fixed to
     * it; not the capital) - given up at once when {@code take}. -1 when the zone has neither.
     */
    private static int place(ServerLevel l, CampaignCityData cd, int zone, int per, boolean take) {
        int free = cd.freeSlot(zone, per);
        if (free >= 0) return free;
        for (int k = zone; k < CampaignCityData.SLOTS; k += ZONES)
            if (cd.state[k] == CampaignCityData.SITED && !CampaignCityBuild.begun(k) && !CampaignCityBuild.undoing(k) && !CityParams.capitalRadius(cd.radius[k])
                    && CampaignCityBuild.roadEnd(l, k, cd) == null) {
                if (take) {
                    RadarAddonMod.LOGGER.info("Campaign cities: town {} at {},{} (only sited) gives its place up to the capital", k, cd.x[k], cd.z[k]);
                    if (!CampaignCityBuild.drop(l, k)) return -1;
                    cd.unsite(k);
                }
                return k;
            }
        return -1;
    }

    private static void startSearch(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int x, int z, float yaw) {
        CAPITAL_FROM = new int[]{x, z};
        CAPITAL_YAW = yaw;
        if (JOB != null) JOB.progress.cancel = true;
        CapitalJob j = new CapitalJob(x, z, yaw);
        CityParams p = PARAMS.copy();                       // as CampaignCityBuild plans it
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        CityTerrain t = genTerrain(l);
        int zones = d.regions.size();   // ZONE-1: as above
        double[][] zx = new double[zones][], zz = new double[zones][];
        boolean[] ok = new boolean[zones];
        List<List<double[]>> avoid = new ArrayList<>();
        List<double[]> keep = new ArrayList<>();             // as the automatic siting: not by the spawn or a bed (CampaignTerrain.protectedArea)
        keep.add(new double[]{l.getSharedSpawnPos().getX(), l.getSharedSpawnPos().getZ(), 3000});
        for (var pl : l.getServer().getPlayerList().getPlayers()) {
            var bed = pl.getRespawnPosition();
            if (bed != null && pl.getRespawnDimension() == l.dimension()) keep.add(new double[]{bed.getX(), bed.getZ(), 2000});
        }
        int[] failed = new int[0];
        for (int k = 0; k < zones; k++) {
            CampaignRegion r = d.regions.get(k);
            zx[k] = r.x.clone(); zz[k] = r.z.clone();
            List<double[]> a = avoid(l, d, k);
            a.addAll(keep);
            avoid.add(a);
            int[] rej = cd.rejected[k], f = java.util.Arrays.copyOf(failed, failed.length + rej.length);
            System.arraycopy(rej, 0, f, failed.length, rej.length);
            failed = f;
        }
        for (int k : usable(l, cd, perZone(d), zones)) ok[k] = true;
        int[] fails = failed, only = {CAPITAL_ONLY};
        double prefer = Math.toRadians(yaw) + Math.PI / 2;    // the facing as atan2(dz, dx): (-sin yaw, cos yaw)
        j.future = java.util.concurrent.CompletableFuture.supplyAsync(() -> CitySiting.capitalSite(t, p, x, z, prefer, zx, zz, ok, avoid, only[0], fails, j.progress), CampaignCityBuild.pool());
        JOB = j;
    }

    /** What the test command's search is doing while it runs, else null. */
    static String searching() {
        if(TOWN_JOB!=null && TOWN_FOR==null)return "正在后台搜索大陆空白区域";
        CapitalJob j = JOB;
        if (j == null) return null;
        CitySiting.CapitalSearch s = j.progress;
        String[] what = {"", "看你周围的地面", "在你周围试机场位置", "看各区的地面", "在各区试机场位置",
                "没有现成的地方，准备在你周围改地形", "准备在各区改地形", "在你周围算改地形的土方", "在各区算改地形的土方"};
        if (s.stage == 9) return "正在筛选各区候选地块，已扫描 " + s.done.get() + " 列";
        if (s.total == 0) return "正在准备首都候选地块";
        return "正在找首都选址：" + what[Math.max(1, Math.min(8, s.stage))] + " " + s.done.get() + "/" + s.total;
    }

    /** CITY-21: the test command's search done: the capital sited where it found room, or the player told there is none. */
    private static void searchStep(ServerLevel l, CampaignCityData cd) {
        CapitalJob j = JOB;
        if (!j.future.isDone()) {                                // CITY-21 §11: where it is, every half minute (a hard search takes minutes)
            long now = System.nanoTime();
            if (now - j.told > 30_000_000_000L) { j.told = now; tell(l, -1, searching() + "（已 " + (now - j.started) / 1_000_000_000L + " 秒）"); }
            return;
        }
        JOB = null;
        int[] pick;
        try {
            pick = j.future.get();
        } catch (Exception ex) {
            if (AUTO) backoff(l);
            RadarAddonMod.LOGGER.warn("Campaign cities: the capital search failed", ex);
            tell(l, -1, "找首都选址时出错（" + ex.getCause() + "），见服务器日志");
            return;
        }
        if (pick == null) {
            if (AUTO) backoff(l);
            tell(l, -1, "首都暂未找到合适的干地与进城道路。" + (AUTO ?
                    "约 " + (retryAt - l.getGameTime()) / 20 + " 秒后自动重试，普通城镇可继续选址。" : "请换个位置再试。"));
            return;
        }
        retryAt = 0;
        misses = 0;
        int x = pick[0], z = pick[1], zone = pick[3], ex = x + pick[4], ez = z + pick[5];
        int slot = place(l, cd, zone, perZone(CampaignSavedData.get(l)), false); // select only; retire intents before changing any site
        if (slot < 0) {
            tell(l, -1, "选好的区 " + zone + " 这期间城位都有城镇在建了" + (AUTO ? "，稍后再找" : "，重新执行 /campaign cities capital"));
            return;
        }
        java.util.List<Integer> abandoned = new java.util.ArrayList<>();
        for (int k = 0; k < CampaignCityData.SLOTS; k++)
            if (k != slot && cd.state[k] == CampaignCityData.SITED && CityParams.capitalRadius(cd.radius[k])) abandoned.add(k);
        if (!CampaignCityBuild.forced(l, slot, abandoned)) {
            tell(l, -1, "城市填土记录尚未安全保存，保留原选址与计划；稍后重试 /campaign cities capital");
            return;
        }
        if (cd.state[slot] == CampaignCityData.SITED)
            RadarAddonMod.LOGGER.info("Campaign cities: town {} at {},{} (only sited) gives its place up to the capital", slot, cd.x[slot], cd.z[slot]);
        for (int k : abandoned) {
            RadarAddonMod.LOGGER.info("Campaign cities: capital site {} at {},{} given up for the new one in zone {}", k, cd.x[k], cd.z[k], zone);
            cd.unsite(k);
        }
        CityTerrain t = terrain(l);
        cd.resite(slot, x, z, CityParams.CAPITAL_RADIUS, l.getSeed() ^ (0xC17L * (slot + 1)), ex, t.ground(ex, ez), ez);
        cd.own[slot] = true;                                  // CITY-31: its way in is its own (the roads come to it)
        int dist = (int) Math.hypot(x - j.px, z - j.pz), y = t.ground(x, z) + 1;
        RadarAddonMod.LOGGER.info("Campaign cities: capital {} (zone {}) sited {} at {},{} radius {} (fit {}), way in at {},{}, {} from the player", slot, zone, AUTO ? "by itself" : "by command", x, z, CityParams.CAPITAL_RADIUS, pick[2] / 10.0, ex, ez, dist);
        if (AUTO) {                                          // CITY-31: everyone told, each where it lies from him (no teleport: not an operator's test)
            for (net.minecraft.server.level.ServerPlayer pl : l.players()) {
                var q = CampaignIntel.playerPos(pl);
                pl.sendSystemMessage(net.minecraft.network.chat.Component.literal("[首都] 首都选在 " + compass(Math.atan2(z - q.z, x - q.x)) + " " + (int) Math.hypot(x - q.x, z - q.z) + " 格（" + x + ", " + z + "）"
                        + (pick[7] == 1 ? "，那里会改地形给机场平出一块场地" : "") + "，半径 " + CityParams.CAPITAL_RADIUS + "。人走到中心 " + (CityParams.CAPITAL_RADIUS + CampaignCityBuild.NEAR) + " 格内就开始建"));
            }
            return;
        }
        String msg = "首都选在区 " + zone + " 的 " + x + "," + z + "（离你 " + dist + " 格" + (pick[6] == 1 ? "" : "，你周围放不下")
                + (pick[7] == 1 ? "；附近没有现成的平地，会改地形给机场平出一块场地，土方约 " + (pick[8] >= 10000 ? pick[8] / 10000 + " 万" : pick[8] + " ") + "方块，四周修成能走的坡" : "，机场放得下") + "），半径 " + CityParams.CAPITAL_RADIUS
                + "。人到中心 " + (CityParams.CAPITAL_RADIUS + CampaignCityBuild.NEAR) + " 格内就开始准备，/campaign cities status 看进度 ";
        RadarAddonMod.LOGGER.info("Campaign cities: zone {}: {}", zone, msg);
        net.minecraft.server.level.ServerPlayer p = CAPITAL_BY == null ? null : l.getServer().getPlayerList().getPlayer(CAPITAL_BY);
        if (p != null) {
            String tp = "/tp @s " + x + " " + y + " " + z;
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[首都] " + msg).append(net.minecraft.network.chat.Component.literal("[点这里传送到中心]")
                    .withStyle(st -> st.withColor(net.minecraft.ChatFormatting.AQUA).withUnderlined(true)
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, tp))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, net.minecraft.network.chat.Component.literal(tp))))));
        }
    }

    /** CITY-21: a test capital's plan failed at x, z (the site is already rejected): the search again clear of it, or give up. */
    static void capitalFailed(ServerLevel l, int zone, int x, int z, String why) {
        int tried = ++CAPITAL_TRIED;
        int[] from = CAPITAL_FROM;
        if (from != null && tried < CAPITAL_TRIES) {
            tell(l, zone, "首都在 " + x + "," + z + " 没建成：" + why + "。换个地方再试（第 " + (tried + 1) + "/" + CAPITAL_TRIES + " 次）");
            startSearch(l, CampaignSavedData.get(l), CampaignCityData.get(l), from[0], from[1], CAPITAL_YAW);
        } else {
            CAPITAL_HELD = true;
            tell(l, zone, "首都在 " + x + "," + z + " 没建成：" + why + "。已经试了 " + tried + " 处都不行，本次开服不再自动找首都；把规划日志发给开发者");
        }
    }

    /**
     * CITY-21: tells the player who ran the test command (if online), and the log. CITY-31: also the players within TELL_NEAR of the
     * town ({@code slot} a city's place), or everyone for the capital's search running by itself ({@code slot} -1).
     */
    static void tell(ServerLevel l, int slot, String msg) {
        RadarAddonMod.LOGGER.info("Campaign cities: city {}: {}", slot, msg);
        CampaignCityData cd = CampaignCityData.get(l);
        boolean capital = slot < 0 || CityParams.capitalRadius(cd.radius[slot]);
        net.minecraft.network.chat.Component line = net.minecraft.network.chat.Component.literal((capital ? "[首都] " : "[城镇] ") + msg);
        java.util.UUID by = CAPITAL_BY;
        net.minecraft.server.level.ServerPlayer p = by == null ? null : l.getServer().getPlayerList().getPlayer(by);
        if (p != null) p.sendSystemMessage(line);
        for (net.minecraft.server.level.ServerPlayer pl : l.players()) {
            if (pl == p) continue;
            var q = CampaignIntel.playerPos(pl);
            if (slot < 0 ? AUTO : cd.sited(slot) && Math.hypot(q.x - cd.x[slot], q.z - cd.z[slot]) <= TELL_NEAR) pl.sendSystemMessage(line);
        }
    }

    /** No-go discs for a city: campaign nodes with their spacing, the zone's exclusions and ruins. */
    static List<double[]> avoid(ServerLevel l, CampaignSavedData d, int zone) {
        List<double[]> out = new ArrayList<>();
        for (CampaignNode n : d.nodes.values()) if (!n.disabled && Double.isFinite(n.pos.lengthSqr())) out.add(new double[]{n.pos.x, n.pos.z, 600});
        CampaignRegion r = d.regions.get(zone);
        for (var h : r.exclusions) out.add(new double[]{h.x, h.z, h.y});
        for (var ruin : d.ruins) out.add(new double[]{ruin.x, ruin.z, ruin.y});
        int[] rej = CampaignCityData.get(l).rejected[zone];   // RD-5: sites whose plan came out empty
        for (int i = 0; i + 1 < rej.length; i += 2) out.add(new double[]{rej[i], rej[i + 1], PARAMS.radius * 2.0});
        roads(CampaignRoadData.get(l).graphs[zone], out);
        return out;
    }

    /** RD-12: how far a town keeps from a road being built (its pavement, shoulders, banks and a margin). */
    static final double ROAD_CLEAR = 16;

    /**
     * RD-12 (user 11-09 "跨海桥下降时生成两个路面 一个成功一个失败"): a road already begun stays where it is (a re-plan keeps it as
     * built), so no town is sited over it - its houses would stop the rest of it (a bridge left half built over the town) while the
     * road re-planned to the town's way in is built beside it. Its line, a disc every ROAD_CLEAR blocks; roads not begun are planned
     * again round a new town.
     */
    static void roads(com.yourname.radaraddon.campaign.road.RoadGraph g, List<double[]> out) {
        if (g == null) return;
        for (com.yourname.radaraddon.campaign.road.RoadEdge e : g.edges) {
            if (!e.usable() || !com.yourname.radaraddon.campaign.road.RoadVerifier.started(e)) continue;
            double since = Double.MAX_VALUE;
            for (int i = 0; i < e.px.length; i++) {
                if (i > 0) since += Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]);
                if (since < ROAD_CLEAR && i < e.px.length - 1) continue;
                out.add(new double[]{e.px[i], e.pz[i], ROAD_CLEAR});
                since = 0;
            }
        }
    }

    /** Generator heights: ground = ocean floor, water where the surface stands above it. */
    static CityTerrain terrain(ServerLevel l) {
        return new CityTerrain() {
            @Override public int ground(int x, int z) { return CampaignTerrain.genHeight(l, x, z, Heightmap.Types.OCEAN_FLOOR_WG) - 1; }
            @Override public int water(int x, int z) {
                int floor = CampaignTerrain.genHeight(l, x, z, Heightmap.Types.OCEAN_FLOOR_WG), top = CampaignTerrain.genHeight(l, x, z, Heightmap.Types.WORLD_SURFACE_WG);
                return top > floor ? top - 1 : Integer.MIN_VALUE;
            }
            @Override public int seaLevel() { return l.getSeaLevel(); }
        };
    }

    /**
     * CITY-21: the generator's heights for a search off the server thread (the capital test command's, on its own few threads,
     * CitySiting.THREADS): its own memo on an 8-block grid (SEARCH_GRID; the shared one is the server thread's), read at each cell's
     * corner. The generator's base heights are what world generation itself asks for off the server thread, from several threads.
     */
    static CityTerrain genTerrain(ServerLevel l) {
        java.util.concurrent.ConcurrentHashMap<Long, Integer> memo = new java.util.concurrent.ConcurrentHashMap<>();   // the search reads it from several threads
        var trunks=CampaignTrunkRoads.net();
        CampaignCityNoise noise = CampaignCityNoise.capture(l);
        java.util.function.IntBinaryOperator floor = (x, z) -> gen(l, noise, memo, x, z, Heightmap.Types.OCEAN_FLOOR_WG, 0);
        java.util.function.IntBinaryOperator top = (x, z) -> gen(l, noise, memo, x, z, Heightmap.Types.WORLD_SURFACE_WG, 1L << 62);
        return new CityTerrain() {
            @Override public double accessBonus(int x,int z,int radius) {
                return roadAccess(trunks,x,z,radius);
            }
            @Override public int ground(int x, int z) {
                int top=floor.applyAsInt(x,z)-1;
                int deck=trunks.surfaceY(x,z);
                return deck==Integer.MIN_VALUE || trunks.bridge(x,z) ? top : deck;
            }
            @Override public int water(int x, int z) {
                int f = floor.applyAsInt(x, z), t = top.applyAsInt(x, z);
                return t > f ? t - 1 : Integer.MIN_VALUE;
            }
            @Override public int seaLevel() { return l.getSeaLevel(); }
        };
    }

    static double roadAccess(ContinentTrunkNet trunks,int x,int z,int radius) {
        if(trunks.lines().isEmpty()) return 0;
        // Test every transport type before scoring the nearest usable road. Rail-only
        // corridors and a second route on the opposite side must veto the site too.
        if(trunks.intersectsDisc(x,z,radius+16)) return -1;
        var road=trunks.roadNear(x,z,radius+300);
        if(road==null) return 0;
        double dist=Math.sqrt(road.distance2(x,z));
        // Keep the original minimum approach length for a buildable connection.
        if(dist<radius+100) return -1;
        double t=road.projection(x,z);
        for(int i=0;i<dist;i+=6) {
            int px=x+(int)Math.round((road.x0()+t*(road.x1()-road.x0())-x)*i/dist);
            int pz=z+(int)Math.round((road.z0()+t*(road.z1()-road.z0())-z)*i/dist);
            if(trunks.nearest(px,pz,14,true)!=null || trunks.bridge(px,pz)) return 0;
        }
        return 80000-10*Math.abs(dist-radius-160);
    }

    /**
     * CITY-21 §11: the search's memo grid, 1 << SEARCH_GRID blocks (8: a generator height costs about a millisecond, a search reads
     * tens of thousands; the plan reads every column of its snapshot anyway, and a place that misses is tried again).
     */
    static final int SEARCH_GRID = 3;

    /** One generator height of the search's memo (looked up, else read and kept: no lock held over the generator). */
    private static int gen(ServerLevel l, CampaignCityNoise noise, java.util.concurrent.ConcurrentHashMap<Long, Integer> memo, int x, int z, Heightmap.Types type, long tag) {
        CampaignPlanningBudget.checkpoint();
        long k = ((long) (x >> SEARCH_GRID) << 32) ^ ((z >> SEARCH_GRID) & 0xFFFFFFFFL) ^ tag;
        Integer v = memo.get(k);
        if (v == null) {
            int m = ~((1 << SEARCH_GRID) - 1);
            v = noise == null ? CampaignTerrain.genRaw(l, x & m, z & m, type) : noise.height(x & m, z & m, type);
            memo.putIfAbsent(k, v);
        }
        return v;
    }

    /** Road vertex id of a zone's city. */
    static final int CITY_ID = 9000;

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        if (JOB != null) JOB.progress.cancel = true;
        JOB = null; CAPITAL_BY = null; CAPITAL_FROM = null; CAPITAL_ONLY = -1; AUTO = false; CAPITAL_HELD = false;
        if (TOWN_JOB != null) TOWN_JOB.cancel(true);
        TOWN_JOB = null; TOWN_FOR = null; TOWN_PLACES = new int[0]; TOWN_NEXT = 0; TOWN_TURN = 0; retryAt = 0; misses = 0;
        rateTicks = rateWrites = recentWrites = recentPeak = peak = 0;
        rateNanos = recentNanos = recentP95 = recentMax = rateStart = 0;
        measuredTps = 0;
        ProvinceSurvey.stop();
        CampaignCityBuild.clear();
    }
}

