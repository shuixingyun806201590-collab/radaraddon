package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.FlightVisualBudget;
import com.yourname.radaraddon.world.FlightWorkPressure;
import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Actual campaign construction demand, independent of rendering subscriptions and player proximity. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignConstruction {
    static final int MAX_CHUNKS = 64, MAX_WAITERS = 64;
    private static final long TTL = 40;
    private static final CampaignConstructionBackend BACKEND = new CampaignConstructionBackend();
    private static final DhGroundObjectPrepareQueue<ServerLevel> QUEUE = new DhGroundObjectPrepareQueue<>(BACKEND, MAX_CHUNKS);
    private static final LinkedHashMap<UUID, CampaignConstructionBatch> BATCHES = new LinkedHashMap<>();
    private static final Map<UUID, UUID> FAMILIES = new HashMap<>();
    private static CampaignConstructionBatch active;
    static void family(UUID owner, UUID parent) { if (parent != null && FAMILIES.size() < 256) FAMILIES.put(owner,parent); }
    private static UUID root(UUID owner) { return FAMILIES.getOrDefault(owner, owner); }
    private static final Map<Long, CampaignConstructionFocus> FOCUS = new LinkedHashMap<>();
    private static long tick;
    private static int workTick = Integer.MIN_VALUE;
    private static long deadline;
    private static boolean workAllowed;
    private CampaignConstruction() {}

    public static void focus(ServerLevel level, long ship, double x, double z, double goalX, double goalZ) {
        if (!enabled(level) || !Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(goalX) || !Double.isFinite(goalZ)) return;
        if (!FOCUS.containsKey(ship) && FOCUS.size() >= 8) return;
        FOCUS.put(ship, new CampaignConstructionFocus(level,x,z,goalX,goalZ,tick+40));
    }
    public static void forget(long ship) { FOCUS.remove(ship); }
    static boolean hasFocus(ServerLevel level) { return FOCUS.values().stream().anyMatch(f -> f.level()==level && f.expires()>=tick); }
    static int[][] focusPoints(ServerLevel level) {
        return FOCUS.values().stream().filter(f -> f.level()==level && f.expires()>=tick)
                .map(f -> new int[]{(int)f.x(),(int)f.z()}).toArray(int[][]::new);
    }
    static double priority(ServerLevel level, double x, double z) {
        double best = Double.POSITIVE_INFINITY;
        for (CampaignConstructionFocus f : FOCUS.values()) if (f.level()==level && f.expires()>=tick) {
            double dx=f.goalX()-f.x(), dz=f.goalZ()-f.z(), length=Math.hypot(dx,dz);
            double ahead=length>0?Math.max(0,Math.min(512,((x-f.x())*dx+(z-f.z())*dz)/length)):0;
            double px=f.x()+(length>0?dx/length*ahead:0), pz=f.z()+(length>0?dz/length*ahead:0);
            double side=(x-px)*(x-px)+(z-pz)*(z-pz);
            if (side <= 512.0*512.0) best=Math.min(best,side+ahead*ahead*.05);
        }
        return best;
    }
    static boolean enabled(ServerLevel level) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread()
                || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return false;
        CampaignSavedData data = CampaignSavedData.get(level);
        return data.enabled && data.initialized && !data.paused && !level.players().isEmpty();
    }
    private static boolean recovery(ServerLevel level){
        if(!MainlandBudget.recovery(level.getServer().getTickCount(),level.getServer().getAverageTickTime(),
                FlightWorkPressure.active() || com.yourname.radaraddon.world.FlightFramePressure.recent(System.nanoTime())!=0))return false;
        return CampaignSavedData.get(level).zoneCount()==1;
    }
    static boolean hasBudget(ServerLevel level) {
        if (!enabled(level)) return false;
        double mspt = level.getServer().getAverageTickTime();
        return Double.isFinite(mspt) && (mspt <= (hasFocus(level) ? 36.0 : 24.0) || recovery(level));
    }
    /** Cooperative limit between bounded construction slices, not a preemption of Minecraft setBlock. */
    static boolean work(ServerLevel level) {
        int now = level.getServer().getTickCount();
        if (workTick != now) {
            workTick = now; workAllowed = hasBudget(level); deadline = System.nanoTime() + 1_000_000L;
        }
        return workAllowed && System.nanoTime() < deadline;
    }
    // Reuse both road slots for local sections. The city slot, write ceiling and shared
    // time deadline still apply; no synchronous chunk generation.
    static boolean localTurn(ServerLevel level) {
        int tick=level.getServer().getTickCount();
        boolean focused=hasFocus(level);
        if((focused?Math.floorMod(tick,5)==4:Math.floorMod(tick,3)==2) || !enabled(level))return false;
        if(workTick!=tick){
            double ms=level.getServer().getAverageTickTime();
            workTick=tick;
            workAllowed=Double.isFinite(ms) && (ms<=36 || (ms<46 && tick%3==0));
            boolean spare = focused && ms < 20 && !com.yourname.radaraddon.world.FlightWorkPressure.active()
                    && com.yourname.radaraddon.world.FlightFramePressure.recent(System.nanoTime()) == 0;
            deadline=System.nanoTime()+(spare?3_000_000L:ms<=24?2_000_000L:ms<=36?1_000_000L:400_000L);
        }
        return workAllowed && System.nanoTime()<deadline;
    }
    static boolean roadsideTurn(ServerLevel level) {
        if (spareConstruction(level)) return true;
        // Remain reachable on steady 20–32 ms servers. Never borrow from flight or road focus.
        return level.getServer().getTickCount()%6==1 && !hasFocus(level)
                && !FlightWorkPressure.active() && com.yourname.radaraddon.world.FlightFramePressure.recent(System.nanoTime())==0
                && level.getServer().getAverageTickTime()<=32 && previousTick<45_000_000L && elapsed(System.nanoTime())<30_000_000L;
    }
    static boolean spareConstruction(ServerLevel level) {
        return previousTick < 38_000_000L && elapsed(System.nanoTime()) < 28_000_000L && citySpare(level);
    }
    static boolean citySpare(ServerLevel level) {
        return MainlandBudget.spare(level.getServer().getAverageTickTime(),
                FlightWorkPressure.active() || com.yourname.radaraddon.world.FlightFramePressure.recent(System.nanoTime())!=0,
                hasFocus(level));
    }
    private static long cityDeadline, serverStart, previousTick;
    private static boolean cityBlocked;
    private static int width = 1;
    private static long elapsed(long now) { return serverStart == 0 ? 0 : now - serverStart; }
    static boolean beginCities(ServerLevel level, boolean mainland) {
        return beginCities(level, mainland, false);
    }
    static boolean beginCities(ServerLevel level, boolean mainland, boolean unfinished) {
        long now = System.nanoTime(), spent = elapsed(now);
        boolean available = mainland && enabled(level);
        boolean pressure = FlightWorkPressure.level() != 0 || FlightWorkPressure.active() || com.yourname.radaraddon.world.FlightFramePressure.recent(now) != 0;
        boolean focused = available && hasFocus(level);
        double ms = available ? level.getServer().getAverageTickTime() : 0;
        long slice = available ? MainlandBudget.cityNanos(ms,pressure,focused) : 0;
        // Lighting, neighbour work and packet delivery can continue beyond setBlock.
        // Leave more time for those after a burst, even when the rolling mean is still low.
        if (unfinished && slice > 0) slice = MainlandBudget.buildSlice(slice, previousTick);
        if (unfinished && available && slice == 0)
            slice = MainlandBudget.continuation(ms,spent,previousTick,pressure,focused);
        // During sustained client pressure keep one small survey slice alive.
        // Preserve the configured block budget on these recovery turns.
        boolean recovery = slice == 0 && available && !focused
                && CityDispatch.recovery(level.getServer().getTickCount(),ms,spent,previousTick);
        if (recovery) slice = 500_000L;
        slice = MainlandBudget.remaining(slice, spent, previousTick);
        cityBlocked = mainland && spent >= 38_000_000L;
        cityDeadline = slice > 0 ? now + slice : 0;
        return slice > 0 && !recovery;
    }
    static void limitFinishing() {
        if(cityDeadline!=0)cityDeadline=Math.min(cityDeadline,System.nanoTime()+1_000_000L);
    }
    static void endCities() { cityDeadline = 0; cityBlocked = false; }
    static boolean moreCityWork() { return cityDeadline != 0 && System.nanoTime() - cityDeadline < 0; }
    static boolean cityAdmitted(ServerLevel level) {
        // Keep the remote path selected until the slice ends. The work loop checks time.
        return cityDeadline != 0 || hasBudget(level);
    }
    static boolean cityWork(ServerLevel level) {
        return cityDeadline != 0 ? moreCityWork() : work(level);
    }
    static boolean cityTurn(ServerLevel level, boolean mainland) {
        // The extra city slice never extends the road deadline.
        if (cityBlocked) return false;
        if (cityDeadline != 0) return moreCityWork();
        return turn(level,2) || mainland && citySpare(level) && work(level);
    }
    static boolean turn(ServerLevel level, int lane) { int now=level.getServer().getTickCount();
        // Give focused roads two slices in five for verification and two for writes. City still gets a turn.
        int slot=hasFocus(level) ? switch(Math.floorMod(now,5)){case 0,2 -> 0;case 1,3 -> 1;default -> 2;} : Math.floorMod(now,3);
        return slot==lane && work(level); }
    static boolean valid(ServerLevel level, int x, int z) {
        return Math.abs((long)x) < 1_875_000 && Math.abs((long)z) < 1_875_000
                && level.getWorldBorder().isWithinBounds(new ChunkPos(x, z))
                && !VS2ReflectionHelper.isShipyardClaimChunk(level, x, z);
    }
    static boolean wanted(ServerLevel level, int x, int z) {
        return active != null && active.level == level && active.expires >= tick && enabled(level)
                && active.chunks.contains(ChunkPos.asLong(x, z));
    }
    static boolean prepare(ServerLevel level, UUID owner, long chunk) {
        if (owner == null || !enabled(level) || !valid(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk))) return false;
        CampaignConstructionBatch batch = BATCHES.get(root(owner));
        if (batch != null && batch.level != level) { release(batch.level, owner); batch = null; }
        if (batch == null) {
            if (BATCHES.size() >= MAX_WAITERS) return false;
            batch = new CampaignConstructionBatch(level, root(owner)); BATCHES.put(root(owner), batch);
        }
        if (!batch.chunks.contains(chunk) && batch.chunks.size() >= MAX_CHUNKS) return false;
        if (cityDeadline != 0) batch.city = true;
        batch.expires = tick + TTL; batch.chunks.add(chunk);
        batch.claims.computeIfAbsent(owner, unused -> new LinkedHashSet<>()).add(chunk);
        batch.renewals.put(owner, tick + TTL);
        if (active == null) active = BATCHES.values().iterator().next();
        if (active != batch) return false;
        int x = ChunkPos.getX(chunk), z = ChunkPos.getZ(chunk);
        return QUEUE.offer(level, x, z, 0, tick, owner) && (batch.city
                ? QUEUE.promoteHeld(level, x, z, owner, tick) : QUEUE.holdsReady(level, x, z, owner, tick))
                && level.getChunkSource().getChunkNow(x, z) != null;
    }
    // Road probes and writes recheck every resident chunk on each slice. Only lease the missing ones.
    static boolean prepareRoad(ServerLevel level, UUID owner, int minX, int minZ, int maxX, int maxZ) {
        int x0=minX>>4,z0=minZ>>4,x1=maxX>>4,z1=maxZ>>4;
        if(x1<x0||z1<z0||((long)x1-x0+1)*((long)z1-z0+1)>MAX_CHUNKS||!enabled(level))return false;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)if(!valid(level,x,z)){release(level,owner);return false;}
        boolean ready=true;
        CampaignConstructionBatch batch=BATCHES.get(root(owner));
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            long key=ChunkPos.asLong(x,z);
            if(level.getChunkSource().getChunkNow(x,z)==null || batch!=null && batch.chunks.contains(key))
                ready &= prepare(level,owner,key);
        }
        return ready;
    }
    static boolean prepareBounds(ServerLevel level, UUID owner, int minX, int minZ, int maxX, int maxZ) {
        int x0 = minX >> 4, z0 = minZ >> 4, x1 = maxX >> 4, z1 = maxZ >> 4;
        if (x1 < x0 || z1 < z0 || ((long)x1-x0+1)*((long)z1-z0+1) > MAX_CHUNKS) return false;
        if (!enabled(level)) return false;
        for (int x=x0;x<=x1;x++) for(int z=z0;z<=z1;z++) if (!valid(level,x,z)) { release(level,owner); return false; }
        boolean ready = true;
        for (int x=x0;x<=x1;x++) for(int z=z0;z<=z1;z++) ready &= prepare(level, owner, ChunkPos.asLong(x,z));
        return ready;
    }
    static void release(ServerLevel level, UUID owner, long chunk) {
        CampaignConstructionBatch batch = BATCHES.get(root(owner));
        if (batch == null) { FAMILIES.remove(owner); return; }
        if (batch.level != level) return;
        Set<Long> own = batch.claims.get(owner);
        if (own == null || !own.remove(chunk)) return;
        QUEUE.releaseOwner(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), owner);
        if (own.isEmpty()) { batch.claims.remove(owner); batch.renewals.remove(owner); FAMILIES.remove(owner); }
        if (batch.claims.values().stream().noneMatch(set -> set.contains(chunk))) batch.chunks.remove(chunk);
        if (batch.chunks.isEmpty()) { BATCHES.remove(batch.owner); if (active == batch) active = null; }
    }
    static void release(ServerLevel level, UUID owner) {
        CampaignConstructionBatch batch = BATCHES.get(root(owner));
        if (batch == null) { FAMILIES.remove(owner); return; }
        if (batch.level != level) return;
        for (long chunk : Set.copyOf(batch.claims.getOrDefault(owner, Set.of()))) release(level, owner, chunk);
        FAMILIES.remove(owner);
    }
    private static void drop(CampaignConstructionBatch batch) {
        for (UUID owner : Set.copyOf(batch.claims.keySet())) release(batch.level, owner);
    }
    @SubscribeEvent public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) { serverStart = System.nanoTime(); return; }
        tick++;
        FOCUS.values().removeIf(f -> f.expires()<tick || !enabled(f.level()));
        for (CampaignConstructionBatch batch : List.copyOf(BATCHES.values()))
            if (batch.expires < tick || !enabled(batch.level)) drop(batch);
            else for (UUID owner : Set.copyOf(batch.claims.keySet()))
                if (batch.renewals.getOrDefault(owner, 0L) < tick) release(batch.level, owner);
        boolean focused=active!=null && hasFocus(active.level);
        int ceiling=focused && (!FlightWorkPressure.active() || tick%5==0) ? 36 : 24;
        if(focused && tick%10==0)ceiling=45;
        // A steady 25–32 ms/tick used to park the queue indefinitely. Serve one request on a sparse city turn.
        if(active!=null && !focused && recovery(active.level))ceiling=33;
        long now = System.nanoTime(), spent = elapsed(now);
        boolean city = active != null && active.city && !focused;
        width = city ? MainlandBudget.width(active.level.getServer().getAverageTickTime(), spent, previousTick,
                FlightWorkPressure.active() || com.yourname.radaraddon.world.FlightFramePressure.recent(now) != 0) : 1;
        if (city && spent < 28_000_000L && previousTick < 38_000_000L
                && !FlightWorkPressure.active() && com.yourname.radaraddon.world.FlightFramePressure.recent(now) == 0)
            ceiling = Math.max(ceiling, 32);
        if (city && CityDispatch.recovery(active.level.getServer().getTickCount(),active.level.getServer().getAverageTickTime(),spent,previousTick))
            ceiling = Math.max(ceiling, 35);
        BACKEND.limit(width);
        // Always retire completed/expired tickets. An expensive tick admits no new city work.
        QUEUE.tick(tick, width, city && spent >= 38_000_000L ? -1 : ceiling, width);
        previousTick = elapsed(System.nanoTime());
        serverStart = 0;
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (CampaignConstructionBatch batch : List.copyOf(BATCHES.values())) if (batch.level == level) drop(batch);
        QUEUE.closeWorld(level);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        serverStart = previousTick = 0; width = 1; endCities();
        BATCHES.clear(); FAMILIES.clear(); FOCUS.clear(); active=null; QUEUE.clear(); BACKEND.stopped(); tick=0; workTick=Integer.MIN_VALUE;
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("campaign").requires(s -> s.hasPermission(2))
                .then(Commands.literal("infrastructure").then(Commands.literal("status").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal("基础设施预建：等待任务="+BATCHES.size()
                            +" 当前片区="+(active==null?0:active.chunks.size())+"/64 实际生成="+BACKEND.physicalCount()
                            +"/"+width+" 已提交="+QUEUE.started+" 完成="+QUEUE.completed+" 压力等待="+QUEUE.pressureTicks
                            +" 失败="+QUEUE.failed+" 超时="+QUEUE.timedOut), false); return 1;
                }))));
    }
}
