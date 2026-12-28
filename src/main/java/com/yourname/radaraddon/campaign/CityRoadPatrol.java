package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.GroundRoadNet;
import com.yourname.radaraddon.campaign.front.FrontRoster;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadSection;
import com.yourname.radaraddon.campaign.soldier.FrontPlatoon;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** One town slot, one durable roster. Front bodies exist only while bound to their exact deployment tokens. */
final class CityRoadPatrol {
    static final int MEN = 10, MAX_POINTS = 512;
    final int town;
    final UUID id;
    final long seed;
    final FrontHull[] parked = new FrontHull[2];
    final FrontTank[] tanks = new FrontTank[2];
    final FrontRoster roster = new FrontRoster();
    FrontPlatoon troops;
    CityPatrolState state = CityPatrolState.PATROL;
    boolean home, retiring, localRoad, bionic;
    int strength() { return bionic ? 11 : MEN; }
    int end(int squad) { return squad==0 ? 5 : strength(); }
    String model(int slot) { return bionic && slot==0 ? "s50" : "n54"; }
    int[] route = new int[0];
    int edge = -1, next = 1, dir = 1, turn, attempts;
    long signature, supply, lastCombat = -1000, retry, nextOrder, formUntil;
    double x, z;

    CityRoadPatrol(int town, long seed, UUID id, boolean home, int x, int z) {
        this.town = town;
        this.seed = seed;
        this.id = id;
        this.home = home;
        this.x = x + .5;
        this.z = z + .5;
        for (int i = 0; i < 2; i++) parked[i] = new FrontHull(home, new BlockPos(x,0,z),0);
    }

    boolean active() { return troops != null || tanks[0] != null || tanks[1] != null; }
    int soldiers(int squad) {
        int size=end(squad)-squad*5;
        return size-Long.bitCount((roster.missing >>> (squad*5)) & ((1L<<size)-1));
    }
    boolean wiped() {
        return tanks[0] == null && tanks[1] == null && parked[0] == null && parked[1] == null
                && soldiers(0) + soldiers(1) == 0;
    }

    /** Use the city's actual graph vertex. No shortcut to a nearby but disconnected road. */
    boolean road(ServerLevel level, GroundRoadNet net) {
        int zone = town % CampaignCityData.ZONES;
        var graph = CampaignRoadQuery.graph(level, zone);
        if (graph == null) return false;
        int origin = CampaignCities.CITY_ID + town;
        RoadEdge link = graph.edge(edge);
        if (route.length >= 4 && signature == graph.signature && link != null && link.usable() && link.state != RoadEdge.FERRY
                && (link.state == RoadEdge.BUILT || localRoad && link.done.length != 0)
                && (link.a == origin || link.b == origin)) return true;
        if (active() || !net.refresh(level, zone)) return false;
        link = null;
        for (var e : graph.edges) {
            if (e.state != RoadEdge.BUILT || e.points()<2 || e.a != origin && e.b != origin || net.edgeLine(e.id)==null) continue;
            if (link==null || link.points()<e.points()) link=e;
        }
        localRoad=false;
        if (link!=null) {
            double[] line = net.edgeLine(link.id);
            int n = Math.min(MAX_POINTS, line.length / 2);
            if (n < 2) return false;
            route = new int[2*n];
            for (int i=0; i<n; i++) {
                int j = link.a == origin ? 2*i : line.length-2-2*i;
                route[i*2] = (int)Math.floor(line[j]);
                route[i*2+1] = (int)Math.floor(line[j+1]);
            }
        } else {
            // A long edge can remain under construction for days. Use only a contiguous laid stretch.
            int budget=4;
            for (var e : graph.edges) {
                if (e.done.length==0 || e.a!=origin && e.b!=origin || net.edgeLine(e.id)==null) continue;
                if (budget--==0) break;
                int[] built = paved(e,CampaignRoads.builder(zone).cachedLine(e),origin==e.a);
                if (built==null) continue;
                link=e;
                route=built;
                localRoad=true;
                break;
            }
            if (link==null) return false;
        }
        signature = graph.signature;
        edge = link.id;
        x = route[0] + .5;
        z = route[1] + .5;
        next = dir = 1;
        return true;
    }

    static int[] paved(RoadEdge edge, RoadLine line, boolean forward) {
        if (line==null) return null;
        int[] points=null;
        int used=0, steps=0;
        for (int k=0; k<Math.min(line.n,2048); k++) {
            int j=forward?k:line.n-1-k;
            if (!RoadKind.built(line.kind[j])) {
                if (used==0 && k<128) continue;
                break;
            }
            if (!CampaignRoadBuilder.isDone(edge,j/RoadSection.SECTION)) break;
            if (steps++ % 12 != 0) continue;
            if (points==null) points=new int[2*MAX_POINTS];
            points[used++]=line.x[j];
            points[used++]=line.z[j];
        }
        return used>=10 ? java.util.Arrays.copyOf(points,used) : null;
    }

    Vec3 point(int i) { return new Vec3(route[i*2]+.5, 0, route[i*2+1]+.5); }
    Vec3 pos() { return new Vec3(x,0,z); }
    Vec3 axis() { return point(next).subtract(point(next-dir)).normalize(); }
    void turnAtEnd() {
        if (next == 0 || next == route.length/2-1) dir = -dir;
        next += dir;
        state = dir > 0 ? CityPatrolState.PATROL : CityPatrolState.RETURNING;
    }

    void march(double meters) {
        if (state == CityPatrolState.WIPED || route.length < 4) return;
        for (int k=0; k<16 && meters>0; k++) {
            Vec3 delta = point(next).subtract(pos());
            double d = delta.length();
            if (d > meters) {
                x += delta.x * meters / d;
                z += delta.z * meters / d;
                break;
            }
            x = point(next).x;
            z = point(next).z;
            meters -= d;
            turnAtEnd();
        }
    }

    CompoundTag save(long now) {
        if (troops != null) troops.remember();
        var t = new CompoundTag();
        t.putUUID("patrolId",id);
        t.putInt("city",town);
        t.putLong("seed",seed);
        t.putBoolean("friendly",home);
        t.putBoolean("retiring",retiring);
        t.putBoolean("localRoad",localRoad);
        t.putString("state",state.name());
        t.putLong("supply",supply);
        t.putLong("lastCombat",lastCombat);
        t.putDouble("x",x);
        t.putDouble("z",z);
        t.putIntArray("route",route);
        t.putInt("edge",edge);
        t.putLong("signature",signature);
        t.putInt("next",next);
        t.putInt("dir",dir);
        t.putLong("missing",roster.missing);
        t.putInt("smoke",roster.smokeSpent);
        t.putLongArray("watch",roster.watch.save(now));
        for (int i=0; i<2; i++) {
            t.putInt("squad"+i,soldiers(i));
            var tank = tanks[i];
            if (tank != null && tank.death >= 0) continue;
            if (parked[i] != null) t.put("park"+i,parked[i].save(i));
            if (tank != null) t.put("live"+i,tank.save(i));
        }
        return t;
    }

    static CityRoadPatrol load(CompoundTag t,long now) {
        int slot = t.getInt("city");
        var p = new CityRoadPatrol(slot,t.getLong("seed"),t.getUUID("patrolId"),t.getBoolean("friendly"),0,0);
        p.state = CityPatrolState.valueOf(t.getString("state"));
        p.retiring = t.getBoolean("retiring");
        p.localRoad = t.getBoolean("localRoad");
        p.supply = t.getLong("supply");
        p.lastCombat = t.getLong("lastCombat");
        p.x = t.getDouble("x");
        p.z = t.getDouble("z");
        p.route = t.getIntArray("route");
        p.edge = t.getInt("edge");
        p.signature = t.getLong("signature");
        p.next = t.getInt("next");
        p.dir = t.getInt("dir");
        int n = p.route.length/2;
        if (!Double.isFinite(p.x) || !Double.isFinite(p.z) || Math.abs(p.x)>3e7 || Math.abs(p.z)>3e7
                || n > MAX_POINTS || p.route.length%2 != 0 || n > 0 && (p.next<0 || p.next>=n
                    || Math.abs(p.dir)!=1 || p.next-p.dir<0 || p.next-p.dir>=n)) throw new IllegalArgumentException("patrol route");
        // Existing patrol saves already store both surviving headcounts and the loss mask.
        long missing=t.getLong("missing");
        p.bionic=t.getInt("squad1")+Long.bitCount((missing>>>5)&63)==6;
        p.roster.restoreLoss(missing & ((1L<<p.strength())-1),0);
        p.roster.smokeSpent = t.getInt("smoke");
        p.roster.watch.load(t.getLongArray("watch"),now);
        for (int i=0; i<2; i++) {
            p.parked[i] = FrontHull.load(t.getCompound("park"+i));
            var tank = FrontTank.load(t.getCompound("live"+i));
            if (tank != null) {
                p.tanks[i] = tank;
                tank.patrol = true;
                if (tank.fielded) p.parked[i] = null;
            }
        }
        return p;
    }
}
