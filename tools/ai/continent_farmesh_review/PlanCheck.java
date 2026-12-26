package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Hamlet;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Road;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Runway;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Town;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.View;
import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Detached CPU checks using production emitters and a fake sink, no game, live level or GL context. */
public final class PlanCheck {
    private static void require(boolean yes, String reason) {
        if (!yes) throw new AssertionError(reason);
    }

    private static final class Collect implements DhGroundPlan.Sink {
        int boxes, strips, lamps, horizon, runways, bridges, hash = 1, max = 50_000;
        boolean night = true, roads = true, buildings = true;
        int lanes, approaches, tracks, airportSurfaces, lastHeight, firstStripX;
        public boolean roads() { return roads; }
        public boolean buildings() { return buildings; }
        final Set<Long> skyline = new HashSet<>();

        public boolean full() { return boxes + strips + lamps >= max; }
        public boolean lights() { return night; }

        public void box(int x, int z, int endX, int endZ, int y, int height, int wall, int roof) {
            require(!full() && endX > x && endZ > z && height >= 1, "box extent or sink overflow");
            require(buildings, "building when disabled");
            boxes++;
            lastHeight = height;
            hash = 31 * hash + Objects.hash(x,z,endX,endZ,y,height,wall,roof);
        }

        public void strip(int x, int z, int endX, int endZ, int y, int width, int color, boolean bridge) {
            require(!full() && (x != endX || z != endZ), "empty road or sink overflow");
            require(width >= 10 ? buildings : roads, "disabled strip class " + width);
            if (strips == 0) firstStripX = x;
            strips++;
            if (width >= 10) airportSurfaces++;
            if (width == 3) lanes++;
            if (width == 9 && color == 0xa28b68) tracks++;
            if (width == 9 && color == 0x87827a) approaches++;
            if (width == 40) runways++;
            if (bridge) bridges++;
            hash = 31 * hash + Objects.hash(x,z,endX,endZ,y,width,color,bridge);
        }

        public void light(int x, int z, int y, int rgb, boolean far) {
            require(!full() && night, "daylight lamp or sink overflow");
            lamps++;
            if (far) {
                horizon++;
                skyline.add(((long)x << 32) ^ (z & 0xffffffffL));
            }
            hash = 31 * hash + Objects.hash(x,z,y,rgb,far);
        }

        public String toString() {
            return "box=" + boxes + " strip=" + strips + " light=" + lamps + " horizon=" + horizon
                    + " runways=" + runways + " bridges=" + bridges;
        }
    }

    private static Collect emit(DhGroundPlan plan, int cx, Collect out) {
        plan.emit(cx - 14848, -14848, cx + 14848, 14848, out);
        return out;
    }

    public static void main(String[] args) throws Exception {
        byte[] pixels = new byte[144 * 144];
        for (int i = 0; i < pixels.length; i++) pixels[i] = (byte)(i % 144 % 9 < 2 || i / 144 % 9 < 2 ? 3 : 4);
        var runway = new Runway(-3000,700,70,1,0,1000,0,-1);
        var ctor = Town.class.getDeclaredConstructor(int.class,int.class,int.class,byte[].class,
                Runway.class,CityHeights.class,CityPlan.class);
        ctor.setAccessible(true);
        Town a = ctor.newInstance(-2500,500,680,pixels,runway,null,null);
        Town b = Town.remote(9000,-1000,480,pixels);
        Town c = Town.remote(16000,0,560,pixels);
        Arrays.fill(pixels,(byte)0);
        require(b.pixel(0,0) == 3 && a.pixel(8,8) == 4, "mutable atlas array");

        RoadEdge e = new RoadEdge();
        e.px = new int[520]; e.pz = new int[520]; e.py = new int[520]; e.kind = new byte[520];
        for (int i = 0; i < 520; i++) {
            e.px[i] = i*8-2000;
            e.pz[i] = -1500;
            e.py[i] = 81;
            e.kind[i] = i == 32 ? RoadKind.GAP : i > 90 && i < 220 ? RoadKind.BRIDGE : RoadKind.GROUND;
        }
        e.a = 1; e.b = 2;
        var make = Road.class.getDeclaredMethod("local",RoadEdge.class,boolean.class);
        make.setAccessible(true);
        RoadEdge stub = new RoadEdge();
        require(make.invoke(null,stub,true) == null, "empty edge");
        stub.px = new int[]{1}; stub.pz = new int[]{2};
        require(make.invoke(null,stub,true) == null, "one-point edge");
        stub.px = new int[]{1,2};
        require(make.invoke(null,stub,true) == null, "mismatched edge");
        Road r = (Road)make.invoke(null,e,false);
        Road dressed = (Road)make.invoke(null,e,true);
        e.px[0] = 0;
        require(r.x(0) == -2000 && r.size() == 128, "mutable or unbounded road");
        boolean gap = false;
        for (int i = 0; i < r.size(); i++) gap |= r.gap(i);
        require(gap, "lost the ferry gap when simplifying waypoints");

        var hamlet = new Hamlet(1200,800,1,"PAC",124L,5,false,0,0);
        var lane = new Hamlet(2000,1010,0,"",1002L,5,true,2000,1000);
        require(!lane.lane().isEmpty(), "missing civilian roadside plots");
        var view = new DhGroundPlan(new View(List.of(a,b,c),List.of(r),List.of(hamlet,lane)));
        Collect first = emit(view,0,new Collect());
        System.out.println("mixed: " + first);
        require(first.runways == 1 && first.bridges > 0 && first.boxes > 50 && first.lamps > 20, "missing scenery");
        require(first.hash == emit(view,0,new Collect()).hash, "static camera instability");
        Collect day = new Collect();
        day.night = false;
        emit(view,0,day);
        require(day.lamps == 0 && day.boxes == first.boxes && day.strips == first.strips, "daylight path");
        Collect stop = new Collect();
        stop.max = 3;
        require(emit(view,0,stop).full(), "early termination");

        var sweep = new DhGroundPlan(new View(List.of(a),List.of(),List.of()));
        var markers = emit(sweep,3000,new Collect()).skyline;
        require(!markers.isEmpty() && markers.size() <= 16, "missing or oversized sparse subset");
        for (int x : new int[]{3350,4100,4500,5000,5700,8000}) {
            var next = emit(sweep,x,new Collect());
            require(next.skyline.equals(markers), "changing skyline at camera X " + x);
            if (x == 8000) require(next.boxes + next.strips == 0 && next.lamps == markers.size(), "horizon cost");
        }
        var max = new DhGroundPlan(new View(Collections.nCopies(64,a),Collections.nCopies(256,r),
                Collections.nCopies(128,hamlet)));
        var stress = emit(max,0,new Collect());
        require(stress.boxes <= 5500 && stress.lamps <= 4000 && stress.strips <= 7000, "quota");
        System.out.println("stress: " + stress);
        require(first.boxes == 591 && first.strips == 642 && first.lamps == 271, "101 fallback changed");

        var polished = new DhGroundPlan(new View(List.of(a,b,c),List.of(dressed),List.of(hamlet,lane)),true);
        var enhanced = emit(polished,0,new Collect());
        System.out.println("refined: " + enhanced);
        require(enhanced.approaches > 0 && enhanced.tracks > 0 && enhanced.lanes > 1
                && enhanced.bridges == first.bridges && enhanced.runways == 1, "surface categories or village route");
        require(enhanced.lamps < first.lamps && enhanced.horizon == first.horizon, "lamp density or horizon");
        require(enhanced.hash == emit(polished,0,new Collect()).hash, "refined stability");
        for (int mask=0; mask<8; mask++) {
            Collect toggle = new Collect();
            toggle.buildings = (mask&1)!=0;
            toggle.roads = (mask&2)!=0;
            toggle.night = (mask&4)!=0;
            emit(polished,0,toggle);
            require(toggle.boxes == (toggle.buildings ? enhanced.boxes : 0), "building toggle");
            require(toggle.airportSurfaces == (toggle.buildings ? enhanced.airportSurfaces : 0), "airport toggle");
            require(toggle.strips-toggle.airportSurfaces == (toggle.roads ? enhanced.strips-enhanced.airportSurfaces : 0),
                    "road toggle");
            require(toggle.lamps == (toggle.night ? enhanced.lamps : 0), "lights toggle");
        }
        var airOnly = ctor.newInstance(-2500,500,680,null,runway,null,null);
        var airfield = emit(new DhGroundPlan(new View(List.of(airOnly),List.of(),List.of()),true),0,new Collect());
        require(airfield.runways==1 && airfield.boxes==5 && airfield.horizon==0, "unmapped airport or phantom city");
        CityPlan approved = new CityPlan(1200,100,320);
        var house = CityPlan.House.class.getDeclaredConstructor(String.class,int[].class,int.class,int.class,
                int.class,int.class,int.class,int.class,int.class,int.class);
        house.setAccessible(true);
        approved.houses.add(house.newInstance("villa",new int[]{1204,106,1212,112},80,0,1208,81,106,1208,105,19));
        var set = CityPlan.class.getDeclaredMethod("set",int.class,int.class,int.class,String.class);
        set.setAccessible(true);
        set.invoke(approved,1208,83,106,"minecraft:lantern");
        var pending = ctor.newInstance(1200,100,368,null,null,null,approved);
        approved.houses.clear();
        var preview = emit(new DhGroundPlan(new View(List.of(pending),List.of(),List.of()),true),0,new Collect());
        require(preview.boxes == 1 && preview.lastHeight == 19 && preview.horizon == 1
                && pending.elevation(73,73)==80 && (pending.profile(73,73)&0x800)!=0,
                "approved footprint, height or CityLights lost before chart");
        var near = Road.remote(new int[]{950,500,1000,500},true);
        var far = Road.remote(new int[]{5500,500,6000,500},true);
        var order = new DhGroundPlan(new View(List.of(),List.of(far,near),List.of()),true);
        var narrow = new Collect();
        narrow.night = false;
        narrow.max = 1;
        require(emit(order,0,narrow).firstStripX == 950 && narrow.full(), "last route starved at allocation limit");
        var busy = new DhGroundPlan(new View(Collections.nCopies(64,a),Collections.nCopies(256,dressed),
                Collections.nCopies(128,hamlet)),true);
        var capped = emit(busy,0,new Collect());
        require(capped.boxes <= 5500 && capped.lamps <= 4000 && capped.strips <= 7000, "refined quota");
        System.out.println("refined stress: " + capped);
        System.out.println("PASS 101, toggles, copies, surfaces, ferry gap, airfield, villages, CityLights, abort, skyline and limits");
    }
}
