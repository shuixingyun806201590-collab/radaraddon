package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.bombsight.net.NordenCcipPacket;
import com.yourname.radaraddon.bombsight.net.NordenCcipWatchPacket;
import com.yourname.radaraddon.bombsight.net.NordenNetwork;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.firecontrol.norden.NordenBallistics;
import com.yourname.radaraddon.firecontrol.norden.NordenCcip;
import com.yourname.radaraddon.firecontrol.norden.NordenImpact;
import com.yourname.radaraddon.munition.BombDrag;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CCIP-1 server: the airborne HUD's CCIP solution (user 11-03: "做一个和战争雷霆差不多的CCIP"). A pilot whose HUD has a free-fall
 * bomb or unguided rocket selected sends {@link NordenCcipWatchPacket} (radar, the rack its fire key releases next). At every server tick END this
 * reads that rack's spawn and VS point velocity: the state the fire packet will read when the server runs it from its task
 * queue before the next tick (the same functions BombDropSafe.finishDrop uses, loaded chunks and existing block entities only).
 * Every 2 ticks it solves NordenCcip.releaseNow on the real ground (heightmap, loaded chunks; sea level and the EST flag
 * elsewhere) and sends {@link NordenCcipPacket}. Loaded rocket racks use the release-now rocket predictor. Unsupported racks get
 * UNSUPPORTED. A watch lapses after WATCH_TICKS without a refresh, on logout, dimension change and server stop.
 * Nothing saved. Top-level class (EventBus subscriber).
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NordenCcipService {
    static final int WATCH_TICKS = 40, SEND_EVERY = 2;
    static final double SEA_LEVEL = 63;
    private static final Map<UUID, NordenCcipWatch> WATCH = new ConcurrentHashMap<>();

    private static final RocketPrediction ROCKET = new RocketPrediction();

    private NordenCcipService() {}

    public static void onWatch(ServerPlayer sp, NordenCcipWatchPacket p) {
        if (!p.on) { WATCH.remove(sp.getUUID()); return; }
        ServerLevel sl = sp.serverLevel();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl) || !NetworkGuards.requireNearBlock(sp, p.radar, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
        BlockEntity station = ExistingBlockEntities.get(sl, p.radar);
        // A sole pod also has a T view. Require its current operator and a real shared carrier.
        if (!isCockpit(station) && !(station instanceof com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity pod
                && sp.getUUID().equals(pod.getUser()) && VS2ReflectionHelper.getShipManagingPos(sl, p.radar) != null
                && sameShip(sl, p.radar, p.rack))) return;
        long now = sl.getGameTime();
        NordenCcipWatch w = WATCH.get(sp.getUUID());
        if (w == null || w.dim != sl.dimension()) {
            WATCH.put(sp.getUUID(), new NordenCcipWatch(sl.dimension(), p.radar.immutable(), p.rack.immutable(), now + WATCH_TICKS));
            return;
        }
        if (!w.rack.equals(p.rack) || !w.radar.equals(p.radar)) { w.prevSpawn = null; w.prevPlat = null; w.cooldown = 0; }
        w.radar = p.radar.immutable();
        w.rack = p.rack.immutable();
        w.until = now + WATCH_TICKS;
    }

    public static boolean watching(ServerPlayer p) {
        var w=WATCH.get(p.getUUID());
        return w!=null && w.dim==p.serverLevel().dimension() && w.until>=p.serverLevel().getGameTime();
    }

    private static boolean isCockpit(BlockEntity be) {
        return be instanceof AirborneRadarBlockEntity r ? r.isPowered() : be instanceof AirborneFcrBlockEntity f && f.isPowered();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || WATCH.isEmpty()) return;
        MinecraftServer server = e.getServer();
        if (server == null) return;
        for (Iterator<Map.Entry<UUID, NordenCcipWatch>> it = WATCH.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, NordenCcipWatch> en = it.next();
            ServerPlayer sp = server.getPlayerList().getPlayer(en.getKey());
            NordenCcipWatch w = en.getValue();
            if (sp == null || sp.serverLevel().dimension() != w.dim || sp.serverLevel().getGameTime() > w.until) { it.remove(); continue; }
            try {
                tick(sp, sp.serverLevel(), w);
            } catch (RuntimeException ex) {
                RadarAddonMod.LOGGER.error("[CCIP] solution for {} at rack {} failed", sp.getGameProfile().getName(), w.rack, ex);
                it.remove();
            }
        }
    }

    private static void tick(ServerPlayer sp, ServerLevel sl, NordenCcipWatch w) {
        long now = sl.getGameTime();
        boolean send = --w.cooldown <= 0;
        if (send) w.cooldown = SEND_EVERY;
        BlockState state = sl.isLoaded(w.rack) && sameShip(sl, w.radar, w.rack) ? sl.getBlockState(w.rack) : null;
        var slot = state == null ? null : LaserPodRackScan.classify(sl, state, w.rack, ExistingBlockEntities.get(sl,w.rack));
        if (slot != null && slot.loaded() && LaserPodRackScan.isRocketKind(slot.kind())) {
            w.prevSpawn = null; w.prevPlat = null;
            if (!send) return;
            boolean logical = com.yourname.radaraddon.munition.runtime.MunitionRuntime.get(sl).enabled();
            Vec3 p = ROCKET.solve(sl, w.rack, slot.kind(), logical);
            Vec3 v = ROCKET.platform;
            int rocketFlags = p == null ? 0 : NordenCcipPacket.HAS_SOLUTION
                    | (ROCKET.estimated() ? NordenCcipPacket.ESTIMATED_GROUND : 0);
            NordenNetwork.sendTo(sp, new NordenCcipPacket(w.radar, w.rack, rocketFlags,
                    p == null ? 0 : p.x, p == null ? 0 : p.y, p == null ? 0 : p.z, ROCKET.ticks, 0,
                    (float)v.x, (float)v.y, (float)v.z));
            return;
        }
        int[] burst = new int[1];
        BombDrag drag = slot == null ? null : dragOf(state, slot, burst);
        if (drag == null) {
            w.prevSpawn = null; w.prevPlat = null;
            if (send) NordenNetwork.sendTo(sp, new NordenCcipPacket(w.radar, w.rack, NordenCcipPacket.UNSUPPORTED, 0, 0, 0, 0, 0, 0, 0, 0));
            return;
        }
        RackLaunchSpawn spawn = NordenRackGeometry.spawn(sl, w.rack);
        Vec3 sp0 = spawn.pos();
        Vec3 hang = spawn.dir().lengthSqr() > 1e-10 ? spawn.dir().normalize() : new Vec3(0, 0, 1);
        Vec3 down = BombDropSafe.shipDown(sl, w.rack);
        Vec3 plat = BombDropSafe.releasePlatformVelocity(sl, w.rack, sp0);
        boolean continuous = w.prevSpawn != null && w.prevTick == now - 1;
        Vec3 dsp = continuous ? sp0.subtract(w.prevSpawn) : plat;
        Vec3 dpl = continuous && w.prevPlat != null ? plat.subtract(w.prevPlat) : Vec3.ZERO;
        w.prevSpawn = sp0; w.prevPlat = plat; w.prevTick = now;
        if (!send) return;
        boolean[] est = new boolean[1];
        NordenImpact impact = NordenCcip.releaseNow(arr(sp0), arr(plat), arr(down), arr(hang), drag.k0,
                (x, z) -> NordenSightBlockEntity.groundY(sl, x, z), SEA_LEVEL, est, burst[0]);
        boolean inAir = impact != null && impact.burst;
        double step = 0;
        if (impact != null && inAir) {
            // cluster: the canister opens in the air and its bomblets fall to the ground; aim at their pattern centre
            impact = NordenCcip.effect(impact, (x, z) -> NordenSightBlockEntity.groundY(sl, x, z), SEA_LEVEL, est);
            NordenImpact next = NordenCcip.effect(NordenCcip.releaseNow(arr(sp0.add(dsp)), arr(plat.add(dpl)), arr(down), arr(hang), drag.k0,
                    (x, z) -> NordenSightBlockEntity.groundY(sl, x, z), SEA_LEVEL, new boolean[1], burst[0]),
                    (x, z) -> NordenSightBlockEntity.groundY(sl, x, z), SEA_LEVEL, new boolean[1]);
            if (next != null && impact != null) step = Math.hypot(next.x - impact.x, next.z - impact.z);
        } else if (impact != null) {
            // one tick of release delay later (the HUD's quantisation): spawn and velocity stepped by their measured change
            NordenImpact next = NordenBallistics.release(arr(sp0.add(dsp)), arr(plat.add(dpl)), arr(down), arr(hang), drag.k0, impact.y,
                    NordenCcip.PHASE);
            if (next != null) step = Math.hypot(next.x - impact.x, next.z - impact.z);
        }
        int flags = (impact != null ? NordenCcipPacket.HAS_SOLUTION : 0) | (est[0] ? NordenCcipPacket.ESTIMATED_GROUND : 0)
                | (inAir ? NordenCcipPacket.BURST : 0) | (com.yourname.radaraddon.munitions.kg.KgDrop.cycling(sl, w.rack) ? NordenCcipPacket.CYCLING : 0);
        NordenNetwork.sendTo(sp, new NordenCcipPacket(w.radar, w.rack, flags, impact != null ? impact.x : 0, impact != null ? impact.y : 0,
                impact != null ? impact.z : 0, impact != null ? (float) impact.ticks : 0f, (float) step, (float) plat.x, (float) plat.y, (float) plat.z));
    }

    /** Drag class of a loaded free-fall bomb rack the CCIP takes, else null; burst[0] = its airburst age (cluster), else 0. */
    private static BombDrag dragOf(BlockState st, LaserPodRackScan.Slot slot, int[] burst) {
        if (slot == null || !slot.loaded() || !NordenRackGeometry.freeFall(slot.kind())) return null;
        Block b = st.getBlock();
        burst[0] = NordenRackGeometry.ccipBurstAge(b, slot.kind());
        return NordenRackGeometry.ccipDrag(b, slot.kind());
    }

    private static boolean sameShip(ServerLevel sl, BlockPos a, BlockPos b) {
        Object sa = VS2ReflectionHelper.getShipManagingPos(sl, a), sb = VS2ReflectionHelper.getShipManagingPos(sl, b);
        if (sa == null || sb == null) return sa == sb;
        return VS2ReflectionHelper.getShipId(sa) == VS2ReflectionHelper.getShipId(sb);
    }

    private static double[] arr(Vec3 v) { return new double[]{v.x, v.y, v.z}; }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) { WATCH.remove(e.getEntity().getUUID()); }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) { WATCH.remove(e.getEntity().getUUID()); }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent e) { WATCH.clear(); }
}
