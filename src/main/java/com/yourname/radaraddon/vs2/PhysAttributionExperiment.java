package com.yourname.radaraddon.vs2;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Explicit A/B/A diagnostic in a test world. The governor never starts this experiment. */
public final class PhysAttributionExperiment {
    public enum Phase { IDLE, BASELINE, FROZEN, RECOVERY, DONE }
    private static volatile Phase phase=Phase.IDLE;
    private static volatile long id;
    private static volatile String result="";
    private static ServerLevel owner;
    private static int started;
    private static boolean auto;
    private static final Deque<Long> pending=new ArrayDeque<>();
    private static final List<Double> work=new ArrayList<>(), rates=new ArrayList<>();
    private static double before=-1,after=-1,baseWork,isolatedWork;
    private PhysAttributionExperiment() {}
    public static Phase phase(){return phase;}
    public static long targetShipId(){return id;}
    public static double tpsBefore(){return before;}
    public static double tpsAfter(){return after;}
    public static String conclusion(){return result;}
    public static boolean autoMode(){return auto;}
    static boolean busy(){return phase==Phase.BASELINE || phase==Phase.FROZEN || phase==Phase.RECOVERY;}
    private static boolean allowed(ServerLevel level) {
        return level!=null && Boolean.getBoolean("radaraddon.vsTestWorld")
                && level.getServer().getPlayerCount()<=1 && !ShipQosManager.isAutoSleep()
                && !PhysScoreRunner.busy() && !VSPhysicsSoftTuner.isEnabled() && !PhysicsLoadGovernor.isExtremeMode();
    }
    private static boolean owns() { return ShipQosManager.reason(id)==ShipQosManager.FreezeReason.EXPERIMENT; }
    private static boolean release() {
        if (!owns()) return true;
        ShipQosManager.unfreezeShip(owner,id);
        return !owns();
    }
    public static void clear(ServerLevel level){
        if(!release()) { result="释放失败，正在重试"; return; }
        pending.clear(); auto=false; owner=null; id=0; before=after=-1; phase=Phase.IDLE; result="";
    }
    private static void next(Phase p) {
        started=owner.getServer().getTickCount(); phase=p;
        work.clear(); rates.clear();
    }
    private static boolean begin(ServerLevel level,long candidate) {
        if(candidate<=0 || !IdleShipGate.eligibleNow(level,candidate)
                || IdleShipGate.contacts(VsPhysics.loadedShips(level)).contains(candidate)) return false;
        id=candidate; owner=level; before=after=-1;
        next(Phase.BASELINE); result="隔离对照 #"+id+" · 正在采集基线"; return true;
    }
    public static boolean start(ServerLevel level,long candidate,boolean automatic) {
        if(busy()) return false;
        clear(level);
        if(!allowed(level)) { result="仅独立测试存档可用，须启用 radaraddon.vsTestWorld 并关闭休眠及其他调档"; return false; }
        if(!begin(level,candidate)) { result="结构未加载、正在运动或受保护"; return false; }
        return true;
    }
    public static boolean startAuto(ServerLevel level) {
        if(busy()) return false;
        clear(level);
        if(!allowed(level)) { result="仅独立测试存档可用，须启用 radaraddon.vsTestWorld 并关闭休眠及其他调档";return false; }
        for(var row:PhysicsTelemetry.snapshot(level).topSuspects())
            if(!row.frozen() && pending.size()<4) pending.add(row.id());
        while(!pending.isEmpty()) if(begin(level,pending.remove())) {auto=true;return true;}
        result="没有可安全隔离的结构";return false;
    }
    private static double median(List<Double> v) { v.sort(Double::compare);return v.get(v.size()/2); }
    private static void end(String text) {
        result=text;
        if(!release()) { result="释放失败，正在重试";return; }
        phase=Phase.DONE; owner=null;auto=false;pending.clear();
    }
    static void tick(MinecraftServer server) {
        if(!busy()) return;
        if(!allowed(owner) || owner.getServer()!=server || server.getLevel(owner.dimension())!=owner
                || VsPhysics.loadedShipById(owner,id)==null || (phase==Phase.FROZEN && !owns())) {
            end("隔离中断，环境改变或目标已唤醒"); return;
        }
        int elapsed=server.getTickCount()-started;
        if(elapsed<20)return;
        var p=VS2ReflectionHelper.samplePipeline(server);
        int frames=PhysicsIslandTelemetry.frames();
        if(frames>0 && p.running() && p.tps()>0) {
            rates.add(p.tps());
            work.add(PhysicsIslandTelemetry.peek().islandStepNsTotal()/1e6/frames);
        }
        if(elapsed<80)return;
        if(rates.size()<8) { end("有效样本不足，已停止对照");return; }
        double ms=median(work), tps=median(rates);
        if(phase==Phase.BASELINE) {
            baseWork=ms;before=tps;
            if(!ShipQosManager.isolate(owner,id)) { end("目标已不满足隔离条件");return; }
            next(Phase.FROZEN);result="隔离对照 #"+id+" · 暂时静态";
        } else if(phase==Phase.FROZEN) {
            isolatedWork=ms;after=tps;
            if(!release()) { end("释放失败");return; }
            next(Phase.RECOVERY);result="隔离对照 #"+id+" · 恢复复测";
        } else {
            String text=String.format(Locale.ROOT,"#%d 全岛 ms/世界步 %.3f→%.3f→%.3f · PhysTPS %.1f→%.1f→%.1f · 仅对照",id,baseWork,isolatedWork,ms,before,after,tps);
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[vsphys] {}",text);
            if(auto) while(!pending.isEmpty()) if(begin(owner,pending.remove())) return;
            end(text);
        }
    }
}
