package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.network.NavalFcPlotFxPacket;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;
import com.yourname.radaraddon.firecontrol.FireControlSolution;

/** 每船最近一轮 GREEN/解算弹道，供打开射击计算机的玩家下发。 */
public final class NavalFcPlotFxServer {

    private static final Map<Long, List<NavalFcPlotArc>> ARCS = new ConcurrentHashMap<>();
    private static final Map<Long, List<NavalFcPlotArc>> LAST = new ConcurrentHashMap<>();

    private NavalFcPlotFxServer() {}

    /** 维度卸载 / 关服：按船 id 缓存，不清会一直涨且带进下一个存档 */
    public static void clearAll() {
        ARCS.clear();
        LAST.clear();
    }

    public static void beginShip(long shipId) {
        if (shipId == 0L) return;
        ARCS.put(shipId, new ArrayList<>(4));
    }

    public static void addSol(long shipId, Vec3 muzzle, Vec3 gunVel, Vec3 splash,
                               FireControlSolution sol, MunitionLoadout load,
                               boolean green, int maxTicks) {
        if (shipId == 0L || sol == null || !sol.ok() || muzzle == null || muzzle.lengthSqr() < 1) return;
        List<NavalFcPlotArc> list = ARCS.computeIfAbsent(shipId, k -> new ArrayList<>(4));
        if (list.size() >= NavalFcPlotFxPacket.MAX_ARCS) return;
        float[] xs = new float[NavalFcPlotArc.MAX_PTS];
        float[] ys = new float[NavalFcPlotArc.MAX_PTS];
        float[] zs = new float[NavalFcPlotArc.MAX_PTS];
        Vec3 lead = sol.leadTarget() != null ? sol.leadTarget() : splash;
        double charge = load != null ? load.charge() : FireControlSolver.DEFAULT_CHARGE;
        double g = load != null ? load.gravity() : FireControlSolver.DEFAULT_GRAVITY;
        double drag = load != null ? load.cd() : FireControlSolver.DEFAULT_DRAG;
        boolean q = load != null && load.solverQuadratic();
        int n = FireControlSolver.sampleArc(muzzle, gunVel, lead,
                sol.yawDeg(), sol.pitchDeg(), charge, g, drag, q, maxTicks,
                xs, ys, zs, NavalFcPlotArc.MAX_PTS);
        if (n < 2) return;
        NavalFcPlotArc a = new NavalFcPlotArc();
        a.x = trim(xs, n);
        a.y = trim(ys, n);
        a.z = trim(zs, n);
        a.muzzleX = (float) muzzle.x;
        a.muzzleY = (float) muzzle.y;
        a.muzzleZ = (float) muzzle.z;
        int last = n - 1;
        a.splashX = a.x[last];
        a.splashY = a.y[last];
        a.splashZ = a.z[last];
        a.tofSec = (float) sol.timeOfFlight();
        a.pitchDeg = (float) sol.pitchDeg();
        a.rangeM = (float) sol.horizontalRange();
        a.green = green;
        a.maxRange = FireControlSolver.MAX_RANGE_HINT.equals(sol.failReason());
        list.add(a);
    }

    public static NavalFcPlotFxPacket build(ServerLevel sl, long shipId, Vec3 own) {
        List<NavalFcPlotArc> live = ARCS.get(shipId);
        if (live != null && !live.isEmpty()) {
            LAST.put(shipId, new ArrayList<>(live));
        }
        List<NavalFcPlotArc> arcs = (live != null && !live.isEmpty())
                ? live
                : LAST.getOrDefault(shipId, List.of());
        float hdg = 0f;
        var cached = VsShipCache.get(sl, shipId);
        if (cached.isPresent() && cached.get().vel() != null && cached.get().vel().lengthSqr() > 0.002) {
            Vec3 v = cached.get().vel();
            hdg = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
        }
        Vec3 origin = own != null && own.lengthSqr() > 1 ? own : Vec3.ZERO;
        if (origin.lengthSqr() < 1 && !arcs.isEmpty()) {
            NavalFcPlotArc a = arcs.get(0);
            origin = new Vec3(a.muzzleX, a.muzzleY, a.muzzleZ);
        }
        List<NavalFcPlotShell> shells = origin.lengthSqr() < 1
                ? List.of()
                : FireControlShellTrace.collectNear(sl, origin, 22000);
        List<NavalFcPlotLaser> lasers = origin.lengthSqr() < 1
                ? List.of()
                : collectLasers(sl, origin);
        return new NavalFcPlotFxPacket(shipId, hdg, new ArrayList<>(arcs), shells, lasers);
    }

    private static List<NavalFcPlotLaser> collectLasers(ServerLevel sl, Vec3 origin) {
        List<NavalFcPlotLaser> out = new ArrayList<>(8);
        for (LaserIlluminationSnap snap : LaserIlluminationIndex.near(sl, origin, 12000)) {
            if (out.size() >= NavalFcPlotFxPacket.MAX_LASERS) break;
            if (snap.aim == null) continue;
            Vec3 op = snap.operatorPos != null ? snap.operatorPos : origin;
            NavalFcPlotLaser l = new NavalFcPlotLaser();
            l.ox = (float) op.x;
            l.oy = (float) op.y;
            l.oz = (float) op.z;
            l.ax = (float) snap.aim.x;
            l.ay = (float) snap.aim.y;
            l.az = (float) snap.aim.z;
            l.kind = snap.source == LaserIlluminationSnap.POD
                    ? NavalFcPlotLaser.KIND_POD : NavalFcPlotLaser.KIND_HAND;
            l.iff = snap.iff;
            out.add(l);
        }
        return out;
    }

    private static float[] trim(float[] src, int n) {
        float[] o = new float[n];
        System.arraycopy(src, 0, o, 0, n);
        return o;
    }
}
