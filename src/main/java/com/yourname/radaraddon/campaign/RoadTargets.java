package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadSection;
import com.yourname.radaraddon.destruction.DestructionExplosion;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Roadside objectives have no CampaignNode, radar, launcher, patrol, or strategic capture logic. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class RoadTargets {
    private RoadTargets() {}

    /** Retain the footprint during cooldown too, so terrain work cannot heal it early. */
    public static boolean excludes(ServerLevel level, int x, int z, int margin) {
        if (level == null || !CampaignProtection.cityLive(level) || !level.getServer().isSameThread()) return false;
        var data = RoadTargetData.get(level);
        if (margin <= 0) return data.at(x, z) != null;
        for (var site : data.sites.values()) if (site.excludes(x, z, margin)) return true;
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || !CampaignProtection.active(level)) return;
        CampaignSavedData campaign = CampaignSavedData.get(level);
        if (campaign.paused || !campaign.initialized || campaign.regions.size() != campaign.zoneCount()) return;
        RoadTargetData data = RoadTargetData.get(level);
        if (data.readOnly()) return;
        long tick = level.getGameTime(), now = System.currentTimeMillis();
        audit(level, data, tick, now);
        if (campaign.config.get("roads") <= 0 || !CampaignConstruction.enabled(level)
                || !CampaignConstruction.roadsideTurn(level)) {
            // CampaignConstruction also expires leases while the campaign is paused.
            if (data.work != null && tick - data.work.started > 240) release(level, data, tick);
            return;
        }
        long until = System.nanoTime() + 500_000L;
        var roads = CampaignRoadData.get(level);
        // Never trigger the synchronous whole-graph mask builder for optional scenery.
        for (int i = 0; i < roads.graphs.length; i++) {
            var graph = roads.graphs[i];
            if (graph != null && !graph.warmBlockMask(CampaignRoads.PARAMS, CampaignRoads.builder(i)::cachedLine, 64))
                return;
        }
        if (data.work == null && tick >= data.nextSearch) {
            RoadTargetSite due = null;
            for (var site : data.sites.values())
                if (!site.complete && tick >= site.retryTick && now >= site.deadline
                        && (due == null || site.retryTick < due.retryTick)) due = site;
            if (due != null) data.work = new RoadTargetWork(due, false, tick);
            if (data.work == null) {
                var site = select(level, campaign, data, roads, until);
                if (site != null) data.work = new RoadTargetWork(site, true, tick);
                else data.nextSearch = tick + 5;
            }
        }
        var work = data.work;
        if (work == null) return;
        var site = work.site;
        if (tick - work.started > 240 || !permitted(level, campaign, roads, site)
                || !RoadTargetPlan.canBuild(site.deadline, now, nearby(level, site))
                || work.step(level, campaign, data, until))
            release(level, data, tick);
    }

    private static void release(ServerLevel level, RoadTargetData data, long tick) {
        CampaignConstruction.release(level, data.owner);
        data.work.site.retryTick = tick + 1200;
        data.nextSearch = tick + (data.work.started == tick ? 2 : 20);
        data.work = null;
    }

    private static boolean nearby(ServerLevel l, RoadTargetSite site) {
        for (var player : l.players()) if (site.near(CampaignIntel.playerPos(player))) return true;
        return false;
    }

    /** Sample only retained, actually built centers. Each pass varies the offset and side. */
    private static RoadTargetSite select(ServerLevel level, CampaignSavedData campaign, RoadTargetData data,
                                         CampaignRoadData roads, long until) {
        var cities = CampaignCityData.get(level);
        for (int tries = 0; tries < 12 && System.nanoTime() < until; tries++) {
            int zone = data.zone;
            var graph = roads.graphs[zone];
            if (graph == null || !roads.build[zone] || CampaignRoads.undoing(zone) || data.edge >= graph.edges.size()) {
                data.sample = data.edge = 0;
                if (++data.zone >= campaign.zoneCount()) { data.zone = 0; data.cycle++; }
                continue;
            }
            var e = graph.edges.get(data.edge);
            var line = CampaignRoads.builder(zone).cachedLine(e);
            int i = 24 + Math.floorMod((data.cycle >>> 1) * 37, 96) + data.sample;
            if (line == null || !e.usable() || e.state == RoadEdge.FERRY || !CampaignRoads.retained(zone, e.id)
                    || i + 24 >= line.n) {
                data.edge++; data.sample = 0;
                continue;
            }
            data.sample += 96;
            if (line.kind[i] != RoadKind.GROUND || !CampaignRoadBuilder.isDone(e, i / RoadSection.SECTION)) continue;
            int rx = line.x[i], rz = line.z[i];
            int side = ((e.id ^ i / 96 ^ data.cycle) & 1) == 0 ? 1 : -1;
            int q = Math.abs(line.dx[i]) >= Math.abs(line.dz[i]) ? (side > 0 ? 0 : 2) : (side > 0 ? 3 : 1);
            int x = rx + ((q & 1) == 1 ? side * 20 : 0), z = rz + ((q & 1) == 0 ? side * 20 : 0);
            int district = CounterRaid.district(cities, zone, new Vec3(x, 0, z));
            if (district < 0) continue;
            int used = 0;
            for (var s : data.sites.values()) {
                if (RoadTargetPlan.covered(x, z, s.x, s.z, RoadTargetPlan.SPACING)) { used = 15; break; }
                if (s.district() == district) used |= 1 << (s.slot % RoadTargetPlan.KINDS);
            }
            int slot = RoadTargetPlan.freeSlot(district, used, e.id + i / 96);
            if (slot < 0) continue;
            var site = new RoadTargetSite(slot, x, line.y[i], z, q, rx, rz);
            if (!permitted(level, campaign, roads, site) || nearby(level, site)) continue;
            return site;
        }
        return null;
    }

    private static boolean permitted(ServerLevel level, CampaignSavedData d, CampaignRoadData roads, RoadTargetSite s) {
        int zone = s.zone();
        if (zone >= d.zoneCount() || roads.graphs[zone] == null || !roads.build[zone] || CampaignRoads.undoing(zone)
                || !d.regions.get(zone).contains(s.x, s.z) || !CampaignRoads.builder(zone).built.test(s.roadX, s.roadZ)
                || CampaignRoadQuery.builtClass(level, s.roadX, s.roadZ) != CampaignRoadQuery.ROAD
                || CampaignTerrain.protectedArea(level, s.x, s.z) || CampaignNuke.ruined(d, s.x, s.z)
                || CampaignNuke.gray(d, s.x, s.z) || s.y <= level.getMinBuildHeight() + RoadTargetWork.MAX_SUPPORT
                || s.y + 7 >= level.getMaxBuildHeight()) return false;
        var cities = CampaignCityData.get(level);
        Vec3 center = new Vec3(s.x, s.y, s.z);
        if (CounterRaid.district(cities, zone, center) != s.district()) return false;
        var territory = CampaignSiegeData.get(level).territory;
        if (territory.ready(s.district()) && territory.controls(zone, s.district(), center)) return false;
        for (int i = 0; i < CampaignCityData.SLOTS; i++) if (cities.vertex(i)
                && RoadTargetPlan.covered(s.x, s.z, cities.x[i], cities.z[i], cities.radius[i] + 90)) return false;
        // Keep both the future node pad and any displaced real launcher clear, even during repairs.
        double range = d.config.get("threat_pac");
        for (var node : d.nodes.values()) {
            if (node.temporary) continue;
            double exclusion = CampaignPacCycle.manages(node) ? Math.max(230, range + 64) : 230;
            if (RoadTargetPlan.covered(s.x, s.z, node.pos.x, node.pos.z, exclusion)) return false;
        }
        for (var u : d.units.values()) if (!u.retired && CampaignPacCycle.launcher(u.kind)
                && RoadTargetPlan.covered(s.x, s.z, u.pos.x, u.pos.z, range)) return false;
        for (var village : CampaignVillageData.get(level).sites.values()) {
            var anchor = BlockPos.of(village.anchor);
            if (RoadTargetPlan.covered(s.x, s.z, anchor.getX(), anchor.getZ(), 90)) return false;
        }
        return true;
    }

    /** DestructionExplosion is resolved in batches. Its source may be gone before Detonate. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void start(ExplosionEvent.Start event) {
        if (!(event.getLevel() instanceof ServerLevel l) || !CampaignProtection.active(l)
                || !(event.getExplosion() instanceof DestructionExplosion ex)) return;
        var data = RoadTargetData.get(l);
        if (data.launches.size() >= 64) data.launches.remove(data.launches.keySet().iterator().next());
        data.launches.put(ex.getPosition(), new RoadTargetShot(owner(ex), l.getGameTime() + 100));
    }

    private static UUID owner(Explosion ex) {
        UUID player = CampaignCombat.owner(ex.getDirectSourceEntity());
        return player != null ? player : CampaignCombat.owner(ex.getIndirectSourceEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void explode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel l) || !CampaignProtection.active(l)
                || event.getAffectedBlocks().isEmpty()) return;
        var data = RoadTargetData.get(l);
        Explosion ex = event.getExplosion();
        UUID player = owner(ex);
        if (ex instanceof DestructionExplosion) {
            var shot = data.launches.remove(ex.getPosition());
            if (player == null && shot != null && shot.expiry() >= l.getGameTime()) player = shot.player();
        }
        NodeSites.hits(CampaignSavedData.get(l),event.getAffectedBlocks(),player);
        if (!data.sites.isEmpty()) for (var p : event.getAffectedBlocks()) hit(l, data, p, player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel l && CampaignProtection.active(l)
                && event.getPlayer() instanceof ServerPlayer p) {
            NodeSites.hits(CampaignSavedData.get(l),java.util.List.of(event.getPos()),p.getUUID());
            hit(l, RoadTargetData.get(l), event.getPos(), p.getUUID());
        }
    }

    private static void hit(ServerLevel level, RoadTargetData data, BlockPos p, UUID player) {
        var site = data.at(p.getX(), p.getZ());
        if (site == null || !site.complete || p.getY() <= site.y) return;
        for (int i = 0; i < site.plan.vital.size(); i++) {
            var core = site.plan.vital.get(i);
            if (!site.pos(core).equals(p)) continue;
            if (CampaignVillages.state(level, p) != CampaignCityBuild.state("minecraft:" + core.block())) return;
            site.hit(i, player, level.getGameTime());
            data.hits.add(site);
            return;
        }
    }

    // Events only supply attribution. Validate the physical blocks after filters and delayed
    // terrain commits. Unloaded blocks are unknown, never treated as destroyed.
    private static void audit(ServerLevel l, RoadTargetData data, long tick, long now) {
        if (data.sites.isEmpty()) return;
        if (!data.hits.isEmpty()) {
            var it = data.hits.iterator();
            var site = it.next();
            it.remove();
            check(l, data, site, tick, now);
        }
        if (data.audit >= data.sites.size()) data.audit = 0;
        int index = data.audit++;
        for (var site : data.sites.values()) if (index-- == 0) {
            if (site.complete) check(l, data, site, tick, now);
            break;
        }
    }

    private static void check(ServerLevel l, RoadTargetData data, RoadTargetSite site, long tick, long now) {
        long missing = 0;
        for (int i = 0; i < site.plan.vital.size(); i++) {
            var core = site.plan.vital.get(i);
            BlockPos p = site.pos(core);
            var chunk = l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (chunk != null && chunk.getBlockState(p) != CampaignCityBuild.state("minecraft:" + core.block()))
                missing |= 1L << i;
        }
        int intact = site.plan.vital.size() - Long.bitCount(missing);
        if (!site.destroyed(intact, now)) return;
        data.setDirty();
        UUID credited = site.credit(missing, tick);
        if (credited != null) CampaignTargetNotice.send(l, credited, 5);
        site.attacker = null;
    }
}
