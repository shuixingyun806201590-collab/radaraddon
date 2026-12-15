package com.yourname.radaraddon.vs2;

import java.util.*;
import com.yourname.radaraddon.network.IslandHeatPacket;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-thread-only 100 tick capture. Never scan chunks or time a native island as a block. */
public final class IslandSourceTrace {
    private static final Map<UUID,IslandSourceTrace> traces=new HashMap<>();
    private static volatile Thread owner;
    private final long shipId;
    private final ServerLevel level;
    private final AABB bounds;
    private final int start;
    private final IdentityHashMap<BlockEntity,long[]> blocks=new IdentityHashMap<>();
    private final Map<String,Long> controllers=new HashMap<>();
    private int samples,solo;
    private long peak,heatToken;
    private boolean limited;
    private String text="正在准备采样…";

    private IslandSourceTrace(long id,ServerLevel level,AABB box,int tick) {
        this.shipId=id; this.level=level; bounds=box.inflate(1);
        start=tick-tick%5+5;
    }
    static int request(CommandSourceStack src,long id) {
        if(!(src.getEntity() instanceof ServerPlayer player)) return 0;
        var server=src.getServer();
        var uuid=player.getUUID();
        var old=traces.get(uuid);
        if(old!=null && old.shipId==id && server.getTickCount()<old.start+100) return 1;
        if(old==null && traces.size()>=4) {
            src.sendFailure(Component.literal("已有四项来源采样，请稍后重试")); return 0;
        }
        for(var level:server.getAllLevels()) {
            Object ship=VsPhysics.loadedShipById(level,id);
            if(ship==null || !VsPhysics.isShipInDimension(level,ship)) continue;
            var box=VsPhysics.localBounds(ship);
            if(box==null) continue;
            traces.put(uuid,new IslandSourceTrace(id,level,box,server.getTickCount()));
            IslandProfiler.observe(server);
            return 1;
        }
        src.sendFailure(Component.literal("该船未加载或缺少边界，暂时无法采样"));
        return 0;
    }

    static int heat(CommandSourceStack src,long id,long token) {
        if(!(src.getEntity() instanceof ServerPlayer player) || request(src,id)==0) return 0;
        var t=traces.get(player.getUUID());
        if(t.level!=player.level()) {
            src.sendFailure(Component.literal("请切换到目标船所在维度再开启热点"));
            return 0;
        }
        IslandProfiler.open(src,0,true);
        t.heatToken=token;
        return 1;
    }

    private boolean includes(BlockEntity be) {
        if(be.getLevel()!=level) return false;
        if(blocks.containsKey(be)) return true;
        var p=be.getBlockPos();
        if(!bounds.contains(p.getX(),p.getY(),p.getZ())) return false;
        if(blocks.size()>=2048) { limited=true; return false; }
        if(VsPhysics.shipId(VsPhysics.shipAt(level,p))!=shipId) return false;
        blocks.put(be,new long[3]);
        return true;
    }

    public static boolean measuring(BlockEntity be) {
        if(owner!=Thread.currentThread()) return false;
        boolean yes=false;
        for(var t:traces.values()) {
            if(t.done() || t.level.getServer().getTickCount()<=t.start) continue;
            try { yes|=t.includes(be); }
            catch(RuntimeException ex) { t.limited=true; }
        }
        return yes;
    }
    public static void record(BlockEntity be,long ns) {
        if(owner!=Thread.currentThread()) return;
        for(var t:traces.values()) {
            var a=t.blocks.get(be);
            if(a!=null) { a[0]+=ns; a[1]=Math.max(a[1],ns); a[2]++; }
        }
    }
    private boolean done() { return start+100<=lastTick; }
    private int lastTick;
    static void clear() { owner=null; traces.clear(); }
    static IslandSourceTrace get(UUID viewer) { return traces.get(viewer); }
    long id() { return shipId; }
    String report() { return text; }
    static void sample(MinecraftServer server,int tick,Map<UUID,Integer> viewers) {
        owner=null;
        var it=traces.entrySet().iterator();
        while(it.hasNext()) {
            var e=it.next();
            var t=e.getValue();
            var player=server.getPlayerList().getPlayer(e.getKey());
            if(player==null || !player.hasPermissions(3) || viewers.getOrDefault(e.getKey(),0)<tick) {
                it.remove(); continue;
            }
            if(t.done() || tick<t.start) continue;
            try {
                t.collect(tick,player);
                if(!t.done()) owner=Thread.currentThread();
            } catch(RuntimeException failure) {
                t.text="采样中断，请重新点来源";
                t.lastTick=t.start+100;
            }
            if(t.done()) { t.blocks.clear(); t.controllers.clear(); }
        }
    }
    private void collect(int tick,ServerPlayer player) {
        lastTick=tick;
        var m=ShipCostMeter.last().get(shipId);
        if(m!=null && tick>start) {
            samples+=m.samples; solo+=m.alone; peak=Math.max(peak,m.peak);
            m.controllers.forEach((k,v)->controllers.merge(k,v,Long::sum));
        }
        int elapsed=tick-start;
        if(elapsed%20!=0) return;
        StringBuilder s=new StringBuilder(done()?"采样完成  100 tick":"采样中  "+elapsed+"/100 tick");
        s.append(limited?" · 部分方块":"").append("\n");
        s.append(samples==0?"尚无物理步":(solo==samples?"单船":"含整组")+" · 峰值 "+ms(peak)).append("\n");
        s.append("物理线程 · 施力累计\n");
        if(controllers.isEmpty()) s.append("未测到施力回调\n");
        controllers.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(3).forEach(e->{
            String name=e.getKey().substring(e.getKey().lastIndexOf('.')+1);
            s.append(ms(e.getValue())).append("  ").append(name.equals("FlapForceInducer")?"襟翼施力 · "+name:name).append("\n");
        });
        s.append("服务器 · 方块更新累计\n");
        var ship=VsPhysics.loadedShipById(level,shipId);
        var ranked=blocks.entrySet().stream().filter(e->!e.getKey().isRemoved())
                .sorted(Comparator.<Map.Entry<BlockEntity,long[]>>comparingLong(e->e.getValue()[0]).reversed()
                        .thenComparing(e->e.getKey().getBlockPos())).toList();
        if(ranked.isEmpty()) s.append("未测到更新中的方块实体\n");
        ranked.stream().limit(3).forEach(e->{
            var be=e.getKey();
            var a=e.getValue();
            var key=BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock());
            var world=VsPhysics.pointToWorld(ship,Vec3.atCenterOf(be.getBlockPos()),false);
            String xyz=world==null?"位置未知":BlockPos.containing(world).toShortString();
            s.append(ms(a[0])).append("  ").append(be.getBlockState().getBlock().getName().getString()).append("  ")
             .append(key).append("\n  ").append(xyz).append(" · ").append(a[2]).append(" 次 · 最慢 ").append(ms(a[1])).append("\n");
        });
        s.append("碰撞与约束按组求解，不能定位到单块");
        text=s.toString();
        if(heatToken>0 && elapsed>0 && player.level()==level) {
            try { sendHeat(player,elapsed,ranked); }
            catch(RuntimeException ex) {
                heatToken=0;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Unable to send VS hotspots",ex);
            }
        }
    }

    private void sendHeat(ServerPlayer player,int elapsed,List<Map.Entry<BlockEntity,long[]>> ranked) {
        List<IslandHotspot> spots=new ArrayList<>();
        long leader=0;
        boolean truncated=limited;
        for(var e:ranked) {
            var be=e.getKey();
            long ns=e.getValue()[0];
            if(ns<IslandHotspot.MIN_NS_PER_TICK*elapsed) break;
            BlockPos pos=be.getBlockPos();
            if(!level.hasChunkAt(pos) || level.getBlockEntity(pos)!=be
                    || VsPhysics.shipId(VsPhysics.shipAt(level,pos))!=shipId) continue;
            if(leader==0) leader=ns;
            int tier=IslandHotspot.severity(ns,leader,elapsed);
            if(tier==0) break;
            if(spots.size()==IslandHotspot.MAX) { truncated=true; break; }
            int id=BuiltInRegistries.BLOCK.getId(be.getBlockState().getBlock());
            if(id>=0) spots.add(new IslandHotspot(pos.immutable(),id,ns,tier));
        }
        new IslandHeatPacket(shipId,heatToken,elapsed,truncated,spots).send(player);
    }
    private static String ms(long ns) { return String.format(Locale.ROOT,"%.3f ms",ns/1e6); }
}
