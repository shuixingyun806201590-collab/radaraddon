package com.yourname.radaraddon.vs2;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import com.yourname.radaraddon.RadarAddonMod;

/** Server-only admission; no Level or mutable VS object is sent to worker threads. */
final class IslandControl {
    private static boolean enabled;
    private static String reason="未启用";
    private static final Map<Long,Integer> stable=new HashMap<>();
    private static long peak;
    private static int frames;
    private IslandControl() {}
    static boolean enabled() { return enabled; }
    static void enable(boolean on) {
        enabled=on;
        reason=on ? "等待连续样本" : "已关闭";
        reset();
    }
    private static void reset() {
        stable.clear(); peak=0; frames=0; IslandScheduler.reset();
    }
    static String status() {
        return "分岛调度 " + (enabled?"开":"关")+" · "+reason+" · 档 "+IslandScheduler.pressure()
            +" · 候选 "+IslandScheduler.candidates()+" · 已降档岛次 "+IslandScheduler.reduced()
            +" · 少调子步 "+IslandScheduler.saved();
    }
    static void tick(MinecraftServer server) {
        if (!enabled) return;
        try {
            if (PhysScoreRunner.busy() || PhysAttributionExperiment.busy() || VSPhysicsSoftTuner.isEnabled()
                    || PhysicsLoadGovernor.isExtremeMode()) {
                reason="其他调档或实验运行中，恢复原精度"; reset(); return;
            }
            peak=Math.max(peak,PhysicsIslandTelemetry.peek().islandStepNsMax());
            frames+=PhysicsIslandTelemetry.frames();
            if (server.getTickCount()%20==0) {
                var pipe=VS2ReflectionHelper.samplePipeline(server);
                double tps=pipe.tps(), mspt=server.getAverageTickTime();
                int queue=ShipCostMeter.queueDepth();
                if (!pipe.running() || !(tps>0) || !Double.isFinite(tps) || frames==0 || queue<0) {
                    reason="缺少实时管线数据，恢复原精度"; reset(); return;
                }
                boolean critical=tps<VSPhysicsSoftTuner.critPhysTps() || peak>=1e6*VSPhysicsSoftTuner.critIslandMs();
                boolean warn=tps<VSPhysicsSoftTuner.warnPhysTps() || peak>=1e6*VSPhysicsSoftTuner.warnIslandMs();
                int level=critical && (queue>=4 || mspt>=50) ? 3 : critical || queue>=6 ? 2 : warn || queue>=3 ? 1 : 0;
                IslandScheduler.update(level);
                reason="输入队列 "+queue+" · 压力 "+level;
                peak=0; frames=0;
            }
            if (IslandScheduler.pressure()==0) {
                if (!stable.isEmpty() || IslandScheduler.candidates()>0) {
                    stable.clear(); IslandScheduler.publish(Map.of());
                }
                return;
            }
            var plan=new HashMap<Long,Integer>();
            var seen=new HashSet<Long>();
            int columns=32768;
            for (ServerLevel level:server.getAllLevels()) {
                if (!VsPhysics.isLiveLevel(level)) continue;
                var ships=VsPhysics.loadedShips(level);
                if (ships.isEmpty()) continue;
                var attached=IdleShipGate.constraints(level);
                var near=IdleShipGate.contacts(ships);
                for (Object ship:ships) {
                    long id=VsPhysics.shipId(ship);
                    if (id<=0 || near.contains(id) || VsPhysics.isStaticNow(ship)
                            || ShipQosManager.isFrozen(id) || !IdleShipGate.independent(level,ship,id,attached)
                            || ShipQosManager.isOccupied(level,ship)) continue;
                    AABB box=VsPhysics.worldBounds(ship);
                    if (box==null) continue;
                    double dist=ShipQosManager.nearestPlayerDist(level,ship,VsPhysics.worldPos(ship));
                    int budget=VsPhysics.budgetForMotion(ship,dist,IslandScheduler.pressure());
                    if (budget==0 || !com.yourname.radaraddon.vs2.facade.ForceBus.observeLegacyApplier(ship,id)) continue;
                    box=box.expandTowards(VsPhysics.linearVelocity(ship).scale(0.6)).inflate(2);
                    double area=(box.getXsize()+2)*(box.getZsize()+2);
                    if (!(area>0 && area<=Math.min(columns,4096)) || !Double.isFinite(box.minY)) continue;
                    columns-=(int)Math.ceil(area);
                    if (!clear(level,box)) continue;
                    seen.add(id);
                    int samples=stable.merge(id,1,(a,b)->Math.min(12,a+1));
                    if (samples>=8) plan.put(id,budget);
                }
            }
            stable.keySet().retainAll(seen);
            IslandScheduler.publish(plan);
        } catch (RuntimeException failure) {
            enable(false);
            RadarAddonMod.LOGGER.error("[vsphys] failed to prepare island budgets, restored full steps",failure);
        }
    }

    // Static terrain and liquids do not appear in the dynamic body list. Require an empty swept column
    // above the surface, and never request chunks or synthesize missing height maps.
    private static boolean clear(ServerLevel level,AABB box) {
        if (!(Math.abs(box.minX)<30_000_000 && Math.abs(box.minZ)<30_000_000
                && Math.abs(box.maxX)<30_000_000 && Math.abs(box.maxZ)<30_000_000)) return false;
        int minX=(int)Math.floor(box.minX), minZ=(int)Math.floor(box.minZ);
        int maxX=(int)Math.floor(box.maxX), maxZ=(int)Math.floor(box.maxZ);
        for (int cx=minX>>4;cx<=maxX>>4;cx++) for (int cz=minZ>>4;cz<=maxZ>>4;cz++) {
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if (chunk==null || !chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)) return false;
            for(int x=Math.max(cx*16,minX);x<=Math.min(cx*16+15,maxX);x++)
                for(int z=Math.max(cz*16,minZ);z<=Math.min(cz*16+15,maxZ);z++)
                    if (chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15)+2>=box.minY) return false;
        }
        return true;
    }
}
