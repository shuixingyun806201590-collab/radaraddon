package com.yourname.radaraddon.vs2;

import com.google.gson.Gson;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.IslandProfilePacket;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class IslandProfiler {
    private static final Map<Long,Deque<IslandHistoryPoint>> history=new LinkedHashMap<>();
    private static final Map<UUID,Integer> viewers=new HashMap<>();
    private static final Map<UUID,Long> focuses=new HashMap<>();
    private static final Set<UUID> waiting=new HashSet<>();
    private static int until,lastExport=-1000;
    private static volatile boolean writing;
    private IslandProfiler() {}
    static void observe(MinecraftServer server) { until=server.getTickCount()+1200; }
    static boolean active(int tick) { return tick<until || PhysAttributionExperiment.busy(); }
    static void clear() {
        history.clear(); viewers.clear(); focuses.clear(); waiting.clear(); until=0; lastExport=-1000;
        ShipCostMeter.configure(false);
        IslandControl.enable(false);
    }
    static void sample(MinecraftServer server, int tick) {
        if (!active(tick)) {
            if (!history.isEmpty()) history.clear();
            viewers.clear(); focuses.clear(); waiting.clear();
            return;
        }
        history.entrySet().removeIf(e->tick-e.getValue().getLast().tick()>240);
        for (var entry:ShipCostMeter.last().entrySet()) {
            if(history.size()>=2048 && !history.containsKey(entry.getKey())) continue;
            var h=history.computeIfAbsent(entry.getKey(),k->new ArrayDeque<>());
            if (h.size()>=48) h.removeFirst();
            h.addLast(IslandHistoryPoint.from(tick,entry.getValue()));
        }
        if (tick%20!=0 && waiting.isEmpty()) return;
        viewers.entrySet().removeIf(e->{
            ServerPlayer player=server.getPlayerList().getPlayer(e.getKey());
            return e.getValue()<tick || player==null || !player.hasPermissions(3);
        });
        focuses.keySet().retainAll(viewers.keySet());
        if (viewers.isEmpty()) return;
        var data=rows(server,0,48);
        String summary=summary(server);
        for (UUID id:viewers.keySet()) {
            var player=server.getPlayerList().getPlayer(id);
            long focus=focuses.getOrDefault(id,0L);
            var visible=focus>0 && data.stream().noneMatch(r->r.id()==focus) ? rows(server,focus,48) : data;
            packet(false,0,summary,visible).send(player);
        }
        waiting.clear();
    }
    private static String summary(MinecraftServer server) {
        var pipe=VS2ReflectionHelper.samplePipeline(server);
        return String.format(Locale.ROOT,"PhysTPS %s   MSPT %.1f   队列 %s   物理步 %d   休眠%s",
                pipe.tps()<0?"—":String.format(Locale.ROOT,"%.1f",pipe.tps()),server.getAverageTickTime(),
                ShipCostMeter.queueDepth()<0?"—":String.valueOf(ShipCostMeter.queueDepth()),
                PhysicsIslandTelemetry.frames(),ShipQosManager.isAutoSleep()?"开":"关");
    }
    private static IslandProfilePacket packet(boolean open,long focus,String summary,List<IslandProfileRow> list) {
        return new IslandProfilePacket(open,focus,summary,IslandControl.status(),PhysAttributionExperiment.conclusion(),list);
    }
    static int open(CommandSourceStack src,long focus,boolean refresh) {
        MinecraftServer server=src.getServer();
        int tick=server.getTickCount();
        until=tick+1200;
        if (src.getEntity() instanceof ServerPlayer player) {
            if (refresh) {
                if (viewers.containsKey(player.getUUID())) viewers.put(player.getUUID(),tick+120);
                return 1;
            }
            var data=packet(true,focus,summary(server),rows(server,focus,48));
            if (data.send(player)) {
                viewers.put(player.getUUID(),tick+120);
                focuses.put(player.getUUID(),focus);
                waiting.add(player.getUUID());
                return 1;
            }
        }
        src.sendSuccess(()->Component.literal(summary(server)+" · 开启采样 60 秒，空表请稍后重查"),false);
        for (var row:rows(server,focus,10))
            src.sendSuccess(()->Component.literal(String.format(Locale.ROOT,
                "#%d %s %s 岛均值 %.3f ms 峰 %.3f ms · Java %.3f ms/窗口 · %s",
                row.id(),row.name(),row.location(),row.meanMs(),row.peakMs(),row.javaMs(),row.membership())),false);
        return 1;
    }

    static int export(CommandSourceStack src) {
        MinecraftServer server=src.getServer();
        int tick=server.getTickCount();
        until=tick+1200;
        if(history.isEmpty() || writing || tick-lastExport<100) {
            src.sendFailure(Component.literal(history.isEmpty()?"采样已启动，请稍后再导出":"导出中或距上次导出不足 5 秒"));
            return 0;
        }
        Map<Long,List<IslandHistoryPoint>> copy=new LinkedHashMap<>();
        history.forEach((id,h)->copy.put(id,List.copyOf(h)));
        Map<String,Object> snapshot=Map.of("tick",tick,"summary",summary(server),"policy",IslandControl.status(),
                "experiment",PhysAttributionExperiment.conclusion(),"ships",rows(server,0,2048),"windows",copy,
                "units","5 ticks/window. Island time is shared, not additive across ships. -1 history = absent.");
        Path path=server.getServerDirectory().toPath().resolve("logs/vs-profile-"+System.currentTimeMillis()+".json");
        writing=true; lastExport=tick;
        CompletableFuture.runAsync(()->{
            try {
                Files.createDirectories(path.getParent());
                try(var writer=Files.newBufferedWriter(path,StandardOpenOption.CREATE_NEW)) {
                    new Gson().toJson(snapshot,writer);
                }
                server.execute(()->src.sendSuccess(()->Component.literal("已导出 "+path.getFileName()+" 至服务端 logs"),false));
            } catch(Exception failure) {
                RadarAddonMod.LOGGER.warn("VS profile export failed",failure);
                server.execute(()->src.sendFailure(Component.literal("导出失败，请检查服务端日志")));
            } finally { writing=false; }
        });
        return 1;
    }
    private static double rank(Deque<IslandHistoryPoint> h,int tick) {
        long work=0,java=0,peak=0;
        int count=0;
        for(var p:h) if(tick-p.tick()<=40) {
            work+=p.totalIslandNs(); java+=p.javaNs(); count+=p.samples(); peak=Math.max(peak,p.peakIslandNs());
        }
        return Math.max(Math.max(work,java)/(double)Math.max(1,count),peak*0.15);
    }
    private static List<IslandProfileRow> rows(MinecraftServer server,long focus,int limit) {
        int tick=server.getTickCount();
        var ids=new ArrayList<Long>();
        Map<Long,Double> scores=new HashMap<>();
        history.forEach((id,h)->{
            if(tick-h.getLast().tick()<=20 || id==focus) {
                ids.add(id);
                scores.put(id,id==focus?Double.MAX_VALUE:rank(h,tick));
            }
        });
        ids.sort(Comparator.<Long>comparingDouble(scores::get).reversed().thenComparingLong(Long::longValue));
        var out=new ArrayList<IslandProfileRow>();
        Map<Object,Map<?,?>> constraints=new IdentityHashMap<>();
        Map<Object,Map<Long,Integer>> neighbors=new IdentityHashMap<>();
        for(long id:ids) {
            if(out.size()>=limit) break;
            var h=history.get(id);
            var p=h.getLast();
            String name="未加载",location="位置未知",structure="无结构数据";
            for(var level:server.getAllLevels()) {
                Object ship=VsPhysics.loadedShipById(level,id);
                if(ship==null || !VsPhysics.isShipInDimension(level,ship)) continue;
                name=Objects.toString(VsPhysics.shipName(ship),"").replaceAll("[\\p{Cntrl}§]","");
                if(name.isBlank()) name="未命名";
                var pos=VsPhysics.worldPos(ship);
                if(pos!=null) location=String.format(Locale.ROOT,"%s  %.0f %.0f %.0f",level.dimension().location().getPath(),pos.x,pos.y,pos.z);
                var links=constraints.computeIfAbsent(level,k->IdleShipGate.constraints(level));
                Object set=links==null?null:links.get(id);
                int joints=links==null?-1:set instanceof Collection<?> c?c.size():0;
                var box=VsPhysics.localBounds(ship);
                int close=neighbors.computeIfAbsent(level,k->IdleShipGate.contactCounts(VsPhysics.loadedShips(level),false)).getOrDefault(id,0);
                String size=box==null?"—":String.format(Locale.ROOT,"%.0f×%.0f×%.0f",box.getXsize(),box.getYsize(),box.getZsize());
                structure=String.format(Locale.ROOT,"%s · 体素区块 %s · 约束 %s · 邻近 %d · %.2f m/s · %.3f rad/s",size,
                    p.chunks()<0?"?":p.chunks(),joints<0?"?":joints,close,VsPhysics.linearVelocity(ship).length(),VsPhysics.angularVelocity(ship).length());
                break;
            }
            var group=p.peakMembers().stream().limit(32).mapToLong(Long::longValue).toArray();
            String membership=p.samples()==0?"无已映射岛":(p.bodies()==1?"独立岛":"共享岛")+" W"+p.world()+" · "+p.mapped()+"/"+p.bodies()
                    +" 已映射"+(p.mapped()>32?" · 仅列前32":"")+(p.steps()>0?" · 子步 "+p.steps()+"/"+p.base():"");
            String change="未观测到成员变动";
            float[] trend=new float[48]; Arrays.fill(trend,-1f);
            for(var sample:h) {
                int idx=47-(tick-sample.tick())/5;
                if(idx>=0 && idx<48 && sample.samples()>0) trend[idx]=sample.peakIslandNs()/1e6f;
                if(sample.transitions()>0) change=String.format(Locale.ROOT,"%dt 前 %s Δ%+.3f ms",tick-sample.tick(),sample.change(),sample.deltaNs()/1e6);
            }
            var top=p.controllersNs().entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
            String controller=top==null?"未观测到施力器":top.getKey().substring(top.getKey().lastIndexOf('.')+1)
                    +String.format(Locale.ROOT," %.3f ms",top.getValue()/1e6);
            out.add(new IslandProfileRow(id,name,location,structure,membership,change,controller,group,trend,
                    p.totalIslandNs()/1e6f/Math.max(1,p.samples()),p.peakIslandNs()/1e6f,p.javaNs()/1e6f,
                    (int)p.callbacks(),p.forceCalls(),p.torqueCalls(),p.samples(),p.single()));
        }
        return out;
    }
}
