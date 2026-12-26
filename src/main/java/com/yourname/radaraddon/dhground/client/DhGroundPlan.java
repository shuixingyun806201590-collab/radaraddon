package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.campaign.CampaignVillageClusters;
import com.yourname.radaraddon.campaign.CampaignVillageLayout;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Hamlet;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Road;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Runway;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.Town;
import com.yourname.radaraddon.campaign.DhGroundPlanLocal.View;
import com.yourname.radaraddon.campaign.city.CityAirport;
import com.yourname.radaraddon.campaign.client.CampaignClient;
import com.yourname.radaraddon.campaign.client.DhGroundPlanAtlas;
import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static com.yourname.radaraddon.campaign.DhGroundPlanLocal.SIZE;

/** Immutable FarMesh scenery. Capture on the client thread, emit only from a detached view. */
final class DhGroundPlan {
    private static final int UNKNOWN = Integer.MIN_VALUE;
    private static final int GROUND = 7680;
    static final DhGroundPlan EMPTY = new DhGroundPlan(DhGroundPlanLocal.EMPTY);
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static DhGroundPlanAtlas remote;
    private static DhGroundPlanLocal local;
    private static CompletableFuture<View> pending;
    private static long nextTick;
    private static DhGroundPlan current = EMPTY;
    private final View view;
    private final boolean refined;
    private static boolean capturingRefined;

    DhGroundPlan(View view) { this(view, false); }
    DhGroundPlan(View view, boolean refined) { this.view = view; this.refined = refined; }
    boolean empty() { return view.towns().isEmpty() && view.roads().isEmpty() && view.hamlets().isEmpty(); }

    static void reset() {
        // A previous server job only owns its own reader. Dropping its future also drops its publication right.
        world.clear();
        pending = null;
        remote = null;
        local = null;
        current = EMPTY;
        nextTick = Long.MIN_VALUE;
    }

    static DhGroundPlan capture(ClientLevel level) {
        return capture(level, false);
    }

    static DhGroundPlan capture(ClientLevel level, boolean refined) {
        var mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        // An integrated server can validate its own active campaign before the first map packet.
        // A remote client must stay within what this dimension's existing campaign feed reveals.
        boolean needsFeed = !refined || server == null;
        if (level == null || mc.level != level || level.dimension() != Level.OVERWORLD || mc.player == null
                || needsFeed && (!CampaignClient.available()
                || !level.dimension().location().toString().equals(CampaignClient.state.getString("dimension")))) {
            if (world.get() != null || current != EMPTY) reset();
            return EMPTY;
        }
        if (world.get() != level || capturingRefined != refined) {
            reset();
            capturingRefined = refined;
            world = new WeakReference<>(level);
        }
        long tick = level.getGameTime();
        if (tick < nextTick || DhGroundMemoryGuard.critical()) return current;
        // Sustained level-1 pressure must not permanently starve the first chart.
        nextTick = tick + (DhGroundMemoryGuard.pressure() == 0 ? 1 : 4);
        View result;
        if (server == null) {
            if (remote == null) remote = new DhGroundPlanAtlas(refined);
            result = remote.step();
        } else {
            if (pending != null && !pending.isDone()) return current;
            if (pending != null) {
                var done = pending;
                pending = null;
                try {
                    result = done.getNow(null);
                } catch (CompletionException | java.util.concurrent.CancellationException ex) {
                    com.mojang.logging.LogUtils.getLogger().warn("[FarMesh] Skipping failed campaign snapshot", ex);
                    local = null;
                    current = EMPTY;
                    nextTick = tick + 400;
                    return current;
                }
                if (result != null) {
                    // An idle single-player world needs only an occasional read-only probe.
                    nextTick = tick + (refined && result == DhGroundPlanLocal.EMPTY
                            && !CampaignClient.available() ? 600 : 200);
                    if (result != current.view) current = new DhGroundPlan(result, refined);
                    return current;
                }
            }
            if (local == null) local = new DhGroundPlanLocal(refined);
            var reader = local;
            if (server.isRunning()) pending = server.submit(() -> reader.step(server.overworld()));
            return current;
        }
        if (result != current.view) current = new DhGroundPlan(result, refined);
        return current;
    }

    interface Sink {
        boolean full();
        default boolean roads() { return true; }
        default boolean buildings() { return true; }
        default boolean lights() { return true; }
        void box(int x0, int z0, int x1, int z1, int baseY, int h, int wall, int roof);
        void strip(int x0, int z0, int x1, int z1, int baseY, int width, int rgb, boolean bridge);
        void light(int x, int z, int y, int rgb, boolean horizon);
    }

    /** Source quotas bound work even for a sink whose GPU page fills unevenly. */
    private static final class Output {
        final Sink sink;
        final boolean refined;
        int boxes, strips, lamps;
        Output(Sink sink, boolean refined) { this.sink = sink; this.refined = refined; }
        boolean full() { return sink.full() || boxes >= 5500 && strips >= 7000 && lamps >= 4000; }
        void box(int x, int z, int w, int d, int y, int h, int wall, int roof) {
            if (!sink.buildings() || boxes >= 5500 || sink.full()) return;
            boxes++;
            sink.box(x-w/2, z-d/2, x+(w+1)/2, z+(d+1)/2, y, h, wall, roof);
        }
        void strip(int x, int z, int ex, int ez, int y, int width, int rgb, boolean bridge) {
            if (!sink.roads()) return;
            surface(x,z,ex,ez,y,width,rgb,bridge);
        }
        void surface(int x, int z, int ex, int ez, int y, int width, int rgb, boolean bridge) {
            if (strips >= 7000 || sink.full()) return;
            strips++;
            sink.strip(x,z,ex,ez,y,width,rgb,bridge);
        }
        void light(int x, int z, int y, int rgb, boolean horizon) {
            if (!sink.lights() || lamps >= 4000 || sink.full()) return;
            lamps++;
            sink.light(x,z,y,rgb,horizon);
        }
    }

    void emit(int minX, int minZ, int maxX, int maxZ, Sink sink) {
        int cx = minX + (maxX-minX)/2, cz = minZ + (maxZ-minZ)/2;
        Output out = new Output(sink, refined);
        if (!sink.buildings() && !sink.roads() && !sink.lights()) return;
        var towns = new ArrayList<>(view.towns());
        towns.removeIf(t -> t.x + t.extent < minX || t.x - t.extent > maxX
                || t.z + t.extent < minZ || t.z - t.extent > maxZ);
        towns.sort(Comparator.comparingLong(t -> distance(t.x,t.z,cx,cz)));
        // Reserve one sparse skyline pass before nearby streets can exhaust the lamp budget.
        // The same markers survive as the ordinary 5.6–7 km light pass fades out.
        if (sink.lights()) for (var town : towns) {
            if (out.full()) return;
            city(out, town, cx, cz, true);
        }
        for (var town : towns) {
            if (out.full()) return;
            if (town.runway != null && (sink.buildings() || sink.lights())
                    && near(town.x,town.z,cx,cz,town.extent)) airport(out,town.runway);
        }
        // Leave room for buildings and streets even when roads cross several zones.
        if (refined && (sink.roads() || sink.lights())) {
            var routes = new ArrayList<Route>();
            for (Road r : view.roads()) {
                if (out.full()) return;
                long best = Long.MAX_VALUE;
                for (int i = 1; i < r.size(); i++) {
                    if (r.gap(i)) continue;
                    int mx = (r.x(i-1)+r.x(i))>>1, mz = (r.z(i-1)+r.z(i))>>1;
                    best = Math.min(best,distance(mx,mz,cx,cz));
                }
                if (best <= (long)(GROUND+256)*(GROUND+256)) routes.add(new Route(r,best));
            }
            routes.sort(Comparator.comparingLong(Route::distance));
            for (var route : routes) {
                if (out.full()) return;
                road(out,route.road(),cx,cz);
            }
        } else if (!refined) for (var r : view.roads()) {
            if (out.full()) return;
            if (out.strips >= 2800) break;
            road(out, r, cx, cz);
        }
        for (var town : towns) {
            if (out.full()) return;
            if (near(town.x,town.z,cx,cz,town.extent)) city(out, town, cx, cz, false);
        }
        for (var v : view.hamlets()) {
            if (out.full()) return;
            if (v.x() >= minX && v.x() <= maxX && v.z() >= minZ && v.z() <= maxZ
                    && near(v.x(),v.z(),cx,cz,0)) village(out, v);
        }
    }

    private record Route(Road road, long distance) {}

    private static long distance(int x, int z, int cx, int cz) {
        long dx = (long)x-cx, dz = (long)z-cz;
        return dx*dx+dz*dz;
    }
    private static boolean near(int x, int z, int cx, int cz, int margin) {
        return distance(x,z,cx,cz) <= (long)(GROUND+margin)*(GROUND+margin);
    }

    private static void road(Output out, Road r, int cx, int cz) {
        for (int i = 1; i < r.size() && out.strips < 2800 && !out.full(); i++) {
            if (r.gap(i)) continue;
            int x = r.x(i-1), z = r.z(i-1), ex = r.x(i), ez = r.z(i);
            int mx = (x+ex)>>1, mz = (z+ez)>>1;
            if (!near(mx,mz,cx,cz,256) || x == ex && z == ez) continue;
            boolean bridge = r.bridge(i);
            int y = r.y(i);
            if (bridge && y != UNKNOWN && r.y(i-1) != UNKNOWN) y = Math.max(y, r.y(i-1));
            if (out.refined) {
                int rgb = bridge ? 0x888988 : r.paved(i) ? 0x87827a : 0xa28b68;
                if (r.lamp(i) && out.lamps < 1450) out.light(mx,mz,y+4,0xebbd83,false);
                out.strip(x,z,ex,ez,y,9,rgb,bridge);
            } else {
                out.strip(x,z,ex,ez,y,9,bridge ? 0x898988 : 0x8b8273,bridge);
                if (bridge && (i&1) == 0 && out.lamps < 1450) out.light(mx,mz,y+3,0xf8c987,false);
            }
        }
    }

    private static int ax(Runway r, int u, int v) { return r.x() + u*r.dx() + v*r.vx(); }
    private static int az(Runway r, int u, int v) { return r.z() + u*r.dz() + v*r.vz(); }
    private static void airport(Output out, Runway r) {
        int length = r.length();
        if (length < 100 || length > 2048) return;
        int width = CityAirport.RUN_B1 - CityAirport.RUN_B0 + 1;
        if (out.sink.buildings()) {
            out.surface(r.x(),r.z(),ax(r,length,0),az(r,length,0),r.y(),width,
                    out.refined ? 0xa3a4a1 : 0x898b8b,false);
            int taxi = (CityAirport.TAXI_B0 + CityAirport.TAXI_B1)/2 - 23;
            out.surface(ax(r,15,taxi),az(r,15,taxi),ax(r,length-15,taxi),az(r,length-15,taxi),
                    r.y(),10,0x62666a,false);
            for (int u : new int[]{32,length/2,length-32})
                out.surface(ax(r,u,width/2),az(r,u,width/2),ax(r,u,taxi+4),az(r,u,taxi+4),r.y(),10,0x787b7b,false);
            for (int i = -2; i <= 2; i++) {
                int u = length/2 + i*34, v = 69 - 2*i*i;
                int w = i == 0 ? 40 : 33, d = i == 0 ? 34 : 17;
                out.box(ax(r,u,v),az(r,u,v),r.dx()==0 ? d:w,r.dx()==0 ? w:d,r.y(),
                        i == 0 ? CityAirport.ENT_TOP : CityAirport.BAND_TOP,
                        out.refined ? 0xb3afa3 : 0xc3b99e,0x777e82);
            }
        }
        if (out.sink.lights()) for (int u = 0; u <= length; u += out.refined ? 100 : 50) {
            int rgb = out.refined ? 0xe3d6bb : 0xffefd1;
            out.light(ax(r,u,-20),az(r,u,-20),r.y()+2,rgb,false);
            out.light(ax(r,u,21),az(r,u,21),r.y()+2,rgb,false);
        }
    }

    private static void lane(Output out, Hamlet v, int u, int w, int endU, int endW) {
        if (u == endU && w == endW) return;
        int[] start = CampaignVillageLayout.rotate(u,w,v.quarter());
        int[] end = CampaignVillageLayout.rotate(endU,endW,v.quarter());
        out.strip(v.x()+start[0],v.z()+start[1],v.x()+end[0],v.z()+end[1],UNKNOWN,3,0x8c8578,false);
    }

    private static void village(Output out, Hamlet v) {
        if (v.roadside()) {
            if (out.refined && out.sink.roads()) {
                int length = v.laneLength();
                int dx = Integer.signum(v.x()-v.entryX()), dz = Integer.signum(v.z()-v.entryZ());
                // RoadsideSurvey starts on the outer shoulder, six columns off the road centre.
                if (length > 6) out.strip(v.entryX()+6*dx,v.entryZ()+6*dz,
                        v.entryX()+length*dx,v.entryZ()+length*dz,UNKNOWN,3,0x908a7f,false);
            }
            if (!out.sink.buildings() && !out.sink.lights()) return;
            int index = 0;
            for (var house : v.lane()) {
                if (out.full()) return;
                out.box(house.x(),house.z(),house.width(),house.depth(),UNKNOWN,house.height(),
                        out.refined ? 0xb0a698 : 0xb5a591, out.refined ? 0x806258 : 0x754b40);
                if (!out.refined || index++ % 3 == 0)
                    out.light(house.x(),house.z(),UNKNOWN+house.height()+1,0xf8bc78,false);
            }
            return;
        }
        var layout = CampaignVillageClusters.plan(v.type(),v.seed());
        var pieces = layout.pieces();
        int east = layout.gateX();
        for (int i = 0; i < Math.min(v.pieces(),pieces.size()) && !out.full(); i++) {
            var p = pieces.get(i);
            if (out.refined && out.sink.roads()) {
                // CampaignVillages.clusterRoute joins the door, common lane and gate. No speculative
                // link to an external road: the gate can still be waiting on construction.
                lane(out,v,p.entranceX(),p.entranceZ(),p.entranceX(),0);
                east = Math.max(east,p.entranceX());
            }
            int[] at = CampaignVillageLayout.rotate(p.x(),p.z(),v.quarter());
            int x = v.x()+at[0], z = v.z()+at[1];
            boolean turn = (v.quarter() & 1) == 1;
            int h = (out.refined ? p.id().startsWith("clusters/command") : p.id().startsWith("command")) ? 12 : 7;
            out.box(x,z,turn ? p.depth():p.width(),turn ? p.width():p.depth(),UNKNOWN,h,0xa39983,0x61574a);
            if (i % (out.refined ? 4 : 2) == 0) out.light(x,z,UNKNOWN+h+2,0xf3b66d,false);
        }
        if (out.refined && out.sink.roads() && east > layout.gateX()) {
            lane(out,v,east,0,layout.gateX(),0);
            lane(out,v,layout.gateX(),0,layout.gateX(),layout.gateZ());
        }
    }

    private static final int[] WALLS = {0xb1a79a,0xccc7b5,0xa06854,0x91928f,0xb29a7e,0x938a7b};
    private static final int[] ROOFS = {0x724b3e,0x615b57,0x503f3d,0x5b6167,0x8c5748,0x555655};

    private static final int[] STONE = {0xaea799,0xc6c2b7,0x9e8074,0x969792,0xad9f90,0x958c82};
    private static final int[] SLATE = {0x80645c,0x696360,0x6d5853,0x5c6369,0x8c6a5c,0x5c6061};

    /** Use the same accepted 144-square map as the campaign. Trace pixels are outlines, not lots.
     * Coalesce footprints to unequal-width blocks, leaving the surveyed empty spaces open. */
    private static void city(Output out, Town t, int cx, int cz, boolean sparse) {
        // Keep cells fixed as the camera moves. Pick one occupied roof in each of 16 sectors
        // for the long-range lamp type; never duplicate that marker in the regular pass.
        int step = 6, sectors = 0;
        int extent = t.extent, span = extent * 2;
        int lampLimit = out.lamps + (out.refined ? 48 : 180);
        int minimumLots = out.refined ? 1 : 2;
        for (int v = 0; v < SIZE && !out.full(); v += step) for (int u = 0; u < SIZE; u += step) {
            if (out.full()) return;
            int sector = 1 << ((v*4/SIZE)*4 + (u*4/SIZE));
            if (sparse && (sectors & sector) != 0) continue;
            int u1 = Math.min(SIZE,u+step), v1 = Math.min(SIZE,v+step);
            int lots = 0, road = 0, dock = 0, sx = 0, sz = 0;
            int minU = u1, minV = v1, maxU = u, maxV = v;
            int left = u1, right = u, top = v1, bottom = v;
            for (int b = v; b < v1; b++) for (int a = u; a < u1; a++) {
                int p = t.pixel(a,b);
                if (p == 4 || p == 7) {
                    if (out.refined) {
                        left = Math.min(left,a); right = Math.max(right,a);
                        top = Math.min(top,b); bottom = Math.max(bottom,b);
                    }
                    lots++;
                    sx += a;
                    sz += b;
                } else if (p == 3) {
                    road++;
                    minU = Math.min(minU,a); maxU = Math.max(maxU,a);
                    minV = Math.min(minV,b); maxV = Math.max(maxV,b);
                } else if (p == 5) dock++;
            }
            if (lots + road + dock == 0) continue;
            int a = lots == 0 ? (u+u1)>>1 : sx/lots, b = lots == 0 ? (v+v1)>>1 : sz/lots;
            // A centroid between two frontages may be water or street. Anchor the roof and
            // its lamp to the nearest actual lot in the same fixed block of at most 36 pixels.
            if (out.refined && lots > 0 && t.pixel(a,b) != 4 && t.pixel(a,b) != 7) {
                int best = Integer.MAX_VALUE;
                for (int j = top; j <= bottom; j++) for (int i = left; i <= right; i++) {
                    int p = t.pixel(i,j);
                    if (p != 4 && p != 7) continue;
                    int dx = i*lots-sx, dz = j*lots-sz, d2 = dx*dx+dz*dz;
                    if (d2 < best) { best = d2; a = i; b = j; }
                }
            }
            int x = t.x-extent + span*(2*a+1)/(2*SIZE);
            int z = t.z-extent + span*(2*b+1)/(2*SIZE);
            int y = t.elevation(a,b);
            int seed = x * 73856093 ^ z * 19349663;
            seed = (seed ^ (seed >>> 16)) & 0x7fffffff;
            boolean centre = distance(x,z,t.x,t.z) < (long)extent*extent/5;
            int profile = t.profile(a,b);
            int h = profile & 255;
            if (h == 0) h = centre ? 17 + seed%23 : 9 + seed%14;
            if (out.refined && profile == 0) h = centre ? 14 + seed%17 : 7 + seed%10;
            boolean beacon = lots >= minimumLots && (sectors & sector) == 0;
            if (beacon) sectors |= sector;
            if (sparse) {
                if (beacon) {
                    boolean lamp = (profile & 0x800) != 0;
                    int rgb = out.refined ? (lamp ? 0xf5c88f : 0xd9ab79) : (lamp ? 0xffd293 : 0xf2b875);
                    out.light(x,z,y+h+1,rgb,true);
                }
                continue;
            }
            if (!near(x,z,cx,cz,0)) continue;
            if (road >= step && out.strips < 7000) {
                int x0 = t.x-extent+minU*span/SIZE, x1 = t.x-extent+(maxU+1)*span/SIZE;
                int z0 = t.z-extent+minV*span/SIZE, z1 = t.z-extent+(maxV+1)*span/SIZE;
                if (maxU-minU >= maxV-minV) out.strip(x0,(z0+z1)>>1,x1,(z0+z1)>>1,y,7,0x827d73,false);
                else out.strip((x0+x1)>>1,z0,(x0+x1)>>1,z1,y,7,0x827d73,false);
                if (lots == 0 && (seed & (out.refined ? 15 : 3)) == 0 && out.lamps < lampLimit)
                    out.light(x,z,y+5,out.refined ? 0xe6bc84 : 0xf7be76,false);
            }
            int cell = Math.max(6, step*span/SIZE);
            if (lots < minimumLots) {
                if (dock >= step) out.box(x,z,cell*3/4,cell/2,y,4,0x787873,0x8e8a80);
                continue;
            }
            int family = (profile >> 8) & 7;
            if (family == 0) family = seed % WALLS.length;
            // Do not draw a single giant concrete slab over the whole neighbourhood.
            int width = Math.max(5,Math.min(40,cell*(lots*2 > step*step ? 76 : 57)/100));
            int depth = Math.max(5,width*(73 + ((seed>>9)%27))/100);
            if (out.refined) {
                width = Math.min(width, Math.max(5,(right-left+1)*span/SIZE));
                depth = Math.min(depth, Math.max(5,(bottom-top+1)*span/SIZE));
                out.box(x,z,width,depth,y,h,STONE[family],SLATE[family]);
                boolean surveyedLamp = (profile & 0x800) != 0;
                if (!beacon && out.lamps < lampLimit && (surveyedLamp || seed%(centre ? 6 : 18) == 0))
                    out.light(x,z,y+h+1,surveyedLamp ? 0xf5c88f : 0xe2b881,false);
                continue;
            }
            out.box(x,z,width,depth,y,h,WALLS[family],ROOFS[family]);
            if (!beacon && out.lamps < lampLimit && ((profile & 0x800) != 0 || (centre ? seed%3 != 0 : seed%4 == 0)))
                out.light(x,z,y+h+1,0xffc67e,false);
        }
    }
}
