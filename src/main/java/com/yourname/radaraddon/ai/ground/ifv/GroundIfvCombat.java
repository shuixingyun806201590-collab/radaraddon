package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.GroundPilot;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.GroundRcwsGun;
import com.yourname.radaraddon.ai.ground.GroundState;
import com.yourname.radaraddon.ai.ground.ChunkLineLoaded;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** IFV8's native heavy RCWS only. The existing driver/goto remains the sole movement owner. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundIfvCombat {
    public static final double RANGE = GunPodBallistics.RANGE;
    private static final int SCAN_INTERVAL = 4, SIGHT_CANDIDATES = 8, WARMUP_TICKS = 20, LOST_SIGHT_TICKS = 20;
    private static final Map<ServerLevel, Map<Long, GroundIfvCombatState>> WORLDS = new IdentityHashMap<>();
    private static final Map<ServerLevel, Set<Long>> REJECTED_BUILDS = new IdentityHashMap<>();

    private GroundIfvCombat() {}

    static boolean hasCore(ServerLevel level, long id) {
        var units = WORLDS.get(level);
        var state = units == null ? null : units.get(id);
        return state != null && state.lastTick >= level.getGameTime() - 2 && state.lastTick <= level.getGameTime();
    }

    public static boolean closeContact(ServerLevel level,long id){
        var states=WORLDS.get(level);
        var s=states==null?null:states.get(id);
        return s!=null && s.target!=null && level.getGameTime()-s.lastTick<=2 && s.directClose;
    }

    /** Called after the existing driver, from the live core's server tick, including after save/load. */
    public static void coreTick(ServerLevel level, BlockPos core, String driveModel) {
        if (!VsPhysics.isLiveLevel(level)) return;
        if (!"ifv8".equals(driveModel)) {
            coreRemoved(level, core);
            return;
        }
        Object ship = VsPhysics.shipAt(level, core);
        long id = VsPhysics.shipId(ship);
        if (ship == null || id <= 0L) {
            coreRemoved(level, core);
            return;
        }
        Set<Long> rejected = REJECTED_BUILDS.get(level);
        if (rejected != null && rejected.contains(id)) {
            persistBuildResult(level, core, true);
            coreRemoved(level, core);
            return;
        }
        if (TaovAiBridge.pooled(id)) {
            forget(id);
            return;
        }
        long now = level.getGameTime();
        GroundIfvLoss.resume(level, id);
        Map<Long, GroundIfvCombatState> units = WORLDS.computeIfAbsent(level, unused -> new HashMap<>());
        GroundIfvCombatState state = units.get(id);
        if (state != null && state.lastTick == now) return; // multiple cores must not aim/fire twice
        if (state == null || now < state.lastTick || !state.core.equals(core)) {
            if (state != null && now < state.lastTick) {
                state.clearTarget("世界时钟回退，重新初始化");
                // Warmup can advance past the old sound clock before listen runs again; discard that evidence now.
                GroundIfvHearing.clear(level);
            }
            state = new GroundIfvCombatState(level, id, core, now);
            units.put(id, state);
        }
        state.lastTick = now;
        state.center = VsPhysics.worldPos(ship);
        if (!state.enabled) {
            state.clearTarget("调试停火；驾驶和 goto 保留");
            return;
        }
        GroundPilot pilot = GroundPilots.pilot(id);
        GroundState hull = pilot == null ? null : pilot.lastState();
        if (!finite(state.center) || hull == null || !Double.isFinite(hull.yaw()) || state.sight == null
                || GroundTankSpawner.building(level, id) || now - state.createdAt < WARMUP_TICKS) {
            state.clearTarget("等待 TAOV 初始化与车体状态");
            return;
        }
        state.terrain.own(id, VsPhysics.worldBounds(ship));
        if ((state.gun == null || !state.gun.available()) && now >= state.nextFind) {
            state.nextFind = now + 20;
            BlockPos station = GroundRcwsGun.find(level, id);
            if (station != null && (state.gun == null || !station.equals(state.station))) {
                state.station = station;
                state.gun = new GroundRcwsGun(level, id, station);
                state.clearTarget("机炮已连接");
            }
        }
        if (state.gun == null || !state.gun.available()) {
            state.clearTarget("武器站损坏或未加载，保留驾驶");
            return;
        }
        // GroundState heading is atan2(x,-z); RCWS/nav heading is atan2(x,+z).
        state.gun.hullHeading = Math.PI - hull.yaw();
        if (state.gun.manualControl()) {
            state.clearTarget("玩家正在操作炮塔，AI 让出");
            return;
        }
        Vec3 muzzle = state.gun.muzzlePosition();
        if (!finite(muzzle)) {
            state.clearTarget("炮口世界位置不可用");
            return;
        }
        if (state.target != null) {
            state.target = GroundIfvTargets.refresh(level, id, state.center, RANGE, state.target);
            if (state.target == null) state.clearTarget("目标失效，重新索敌");
        }
        if (state.target == null && now >= state.nextScan && Math.floorMod(now + id, SCAN_INTERVAL) == 0) {
            state.nextScan = now + SCAN_INTERVAL;
            acquire(state, muzzle, now);
        }
        GroundIfvTarget target = state.target;
        if (target == null) {
            state.gun.hold(); // also runs the existing finite-ammo box reload
            state.status = state.gun.manualControl() ? "玩家正在操作炮塔" : "搜索敌方玩家、载具与玩家友军步兵；" + state.gun.blockReason();
            return;
        }
        boolean direct = visible(state, muzzle, target.position());
        state.directClose=direct && muzzle.distanceToSqr(target.position())<=55*55;
        if (direct) {
            state.contact.see(now, target.key(), target.position());
        } else {
            GroundIfvNoise noise = GroundIfvHearing.listen(level, target, muzzle, now);
            if (noise != null) state.contact.hear(now, target.key(), noise.point(), noise.heardAt());
        }
        Vec3 aimPoint = direct ? target.position() : state.contact.point(now, target.key());
        if (!finite(aimPoint) || muzzle.distanceToSqr(aimPoint) > RANGE * RANGE) {
            state.clearTarget("接触记忆到期或离开射程，重新索敌");
            state.gun.hold();
            return;
        }
        // Refresh above certifies identity only. Hidden coordinates and velocity never become the firing solution.
        Vec3 aimVelocity = direct ? target.velocity() : Vec3.ZERO;
        state.aimPosition[0] = aimPoint.x;
        state.aimPosition[1] = aimPoint.y;
        state.aimPosition[2] = aimPoint.z;
        state.aimVelocity[0] = aimVelocity.x;
        state.aimVelocity[1] = aimVelocity.y;
        state.aimVelocity[2] = aimVelocity.z;
        state.gun.aimAt(state.aimPosition, state.aimVelocity, direct ? target.radius() : 1.0);
        if (!state.gun.hasSolution()) {
            state.gate.clear();
            state.status = "当前目标无机炮射击解；" + state.gun.blockReason();
            if (state.unsolvedSince == Long.MIN_VALUE) state.unsolvedSince = now;
            if (now - state.unsolvedSince >= LOST_SIGHT_TICKS) {
                state.rejectedKey = target.key();
                state.rejectUntil = now + 40;
                state.clearTarget("持续无射击解，暂时跳过并重新索敌");
            }
            return;
        }
        state.unsolvedSince = Long.MIN_VALUE;
        boolean acquired = direct ? state.gate.observe(now, target.key(), true, true)
                : state.gate.observeSuppression(now, target.key(), true, state.contact.point(now, target.key()) != null);
        state.status = !acquired ? "确认目标并瞄准" : direct ? "跟踪；" + state.gun.blockReason()
                : "遮挡后短时压制；" + state.gun.blockReason();
        if (!acquired || !state.gun.ready()) return;

        // No cached observation authorizes fire: check current ownership, game mode, life, dimension and range once more.
        GroundIfvTarget fresh = GroundIfvTargets.refresh(level, id, state.center, RANGE, target);
        if (fresh == null || !fresh.key().equals(target.key())) {
            state.clearTarget("发射前目标资格变化，停火");
            return;
        }
        muzzle = state.gun.muzzlePosition();
        Vec3 shotEnd = state.gun.fireRayEnd();
        Vec3[] path = state.gun.firePath();
        boolean contactValid = state.contact.point(now, fresh.key()) != null;
        boolean pathAllowed = direct
                ? finite(muzzle) && finite(shotEnd) && visible(state, muzzle, fresh.position())
                    && visible(state, muzzle, shotEnd) && pathClear(state, path)
                : contactValid && loadedLine(state, muzzle, shotEnd) && pathLoaded(state, path);
        boolean laneClear = pathAllowed && !state.gun.friendlyHullInPath(path)
                && !GroundIfvTargets.friendlyInPath(level, id, path, fresh);
        boolean mayFire = direct
                ? state.gate.mayFire(now, fresh.key(), true, pathAllowed, laneClear, state.gun.ready())
                : state.gate.maySuppressFire(now, fresh.key(), true, contactValid && pathAllowed, laneClear,
                    state.gun.ready(), state.contact.suppressNow(now, fresh.key()));
        if (!mayFire) {
            state.status = !pathAllowed ? "发射方向受阻或区块未加载，停火"
                    : !laneClear ? "弹道上有友军或豁免单位，停火" : "压制点射间歇";
            return;
        }
        if (state.gun.fire()) {
            state.gate.fired(now);
            state.shots++;
            state.status = direct ? "机炮开火" : "向最后观测位置压制射击";
        } else {
            state.status = "等待机炮；" + state.gun.blockReason();
        }
    }

    private static void acquire(GroundIfvCombatState state, Vec3 muzzle, long now) {
        int count = GroundIfvTargets.gather(state.level, state.shipId, state.center, RANGE, state.candidates);
        int start = count == 0 ? 0 : Math.floorMod(state.scanCursor, count);
        double best = Double.POSITIVE_INFINITY;
        GroundIfvTarget choice = null;
        GroundIfvNoise heard = null;
        boolean chosenVisible = false;
        int checked = Math.min(count, SIGHT_CANDIDATES);
        for (int i = 0; i < checked; i++) {
            GroundIfvTarget candidate = state.candidates[(start + i) % count];
            if (candidate == null) continue;
            if (candidate.key().equals(state.rejectedKey) && now < state.rejectUntil) continue;
            double distance = muzzle.distanceToSqr(candidate.position());
            boolean seen = visible(state, muzzle, candidate.position());
            GroundIfvNoise noise = seen ? null : GroundIfvHearing.listen(state.level, candidate, muzzle, now);
            if ((seen || noise != null) && (choice == null || seen && !chosenVisible || seen == chosenVisible && distance < best)) {
                choice = candidate;
                best = distance;
                heard = noise;
                chosenVisible = seen;
            }
        }
        state.scanCursor = start + checked;
        state.target = choice;
        state.gate.clear();
        state.contact.clear();
        if (choice != null) {
            if (chosenVisible) state.contact.see(now, choice.key(), choice.position());
            else state.contact.hear(now, choice.key(), heard.point(), heard.heardAt());
        }
        Arrays.fill(state.candidates, null);
    }

    private static boolean visible(GroundIfvCombatState state, Vec3 from, Vec3 to) {
        return finite(from) && finite(to) && state.sight.rayClear(from.x, from.y, from.z, to.x, to.y, to.z);
    }

    private static boolean pathClear(GroundIfvCombatState state, Vec3[] path) {
        if (path == null || path.length < 2 || path.length > 9) return false;
        for (int i = 1; i < path.length; i++) if (!visible(state, path[i - 1], path[i])) return false;
        return true;
    }

    /** Suppression permits solid cover, but every traversed chunk must already exist. Native CBC collisions remain authoritative. */
    private static boolean loadedLine(GroundIfvCombatState state, Vec3 from, Vec3 to) {
        return finite(from) && finite(to) && ChunkLineLoaded.all(from.x, from.z, to.x, to.z,
                (x, z) -> state.level.getChunkSource().getChunkNow(x, z) != null);
    }

    private static boolean pathLoaded(GroundIfvCombatState state, Vec3[] path) {
        if (path == null || path.length < 2 || path.length > 9) return false;
        for (int i = 1; i < path.length; i++) if (!loadedLine(state, path[i - 1], path[i])) return false;
        return true;
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z)
                && Math.abs(value.x) < 27_000_000 && Math.abs(value.z) < 27_000_000;
    }

    /** Nearest active IFV8, in this world only. */
    static GroundIfvCombatState nearest(ServerLevel level, Vec3 from) {
        Map<Long, GroundIfvCombatState> units = WORLDS.get(level);
        if (units == null || !finite(from)) return null;
        GroundIfvCombatState best = null;
        double distance = RANGE * RANGE;
        for (GroundIfvCombatState state : units.values()) {
            if (!finite(state.center)) continue;
            double d = state.center.distanceToSqr(from);
            if (d <= distance) { best = state; distance = d; }
        }
        return best;
    }

    public static void coreRemoved(Level level, BlockPos core) {
        Map<Long, GroundIfvCombatState> units = WORLDS.get(level);
        if (units == null) return;
        // Chunk unload and actual removal both pass here. Cease fire immediately, keep the lease.
        for (GroundIfvCombatState state : units.values()) {
            if (state.core.equals(core)) state.clearTarget("核心离线，等待心跳恢复");
        }
    }

    /** A result belongs to this actual TAOV build, not merely a ship id left over from a previous pool occupant. */
    public static void buildFinished(ServerLevel level, long shipId, BlockPos core, boolean success) {
        if (!VsPhysics.isLiveLevel(level) || shipId <= 0L) return;
        GroundIfvLoss.resume(level, shipId);
        if (success) {
            Set<Long> rejected = REJECTED_BUILDS.get(level);
            if (rejected != null) {
                rejected.remove(shipId);
                if (rejected.isEmpty()) REJECTED_BUILDS.remove(level);
            }
        } else {
            REJECTED_BUILDS.computeIfAbsent(level, unused -> new HashSet<>()).add(shipId);
        }
        Map<Long, GroundIfvCombatState> units = WORLDS.get(level);
        GroundIfvCombatState state = units == null ? null : units.get(shipId);
        if (state != null) {
            state.clearTarget(success ? "车体初始化完成" : "车体初始化失败，禁止战斗");
            persistBuildResult(level, state.core, !success);
        }
        persistBuildResult(level, core, !success);
    }

    private static void persistBuildResult(ServerLevel level, BlockPos core, boolean blocked) {
        if (core != null && level.isLoaded(core) && level.getBlockEntity(core) instanceof GroundCoreBlockEntity be)
            be.setIfvCombatBlocked(blocked);
    }

    /** Called by the existing TAOV pool-return hook, before the same ship id can be used again. */
    public static void forget(long shipId) {
        GroundIfvLoss.forget(shipId);
        for (Map<Long, GroundIfvCombatState> units : WORLDS.values()) {
            GroundIfvCombatState state = units.remove(shipId);
            if (state != null) state.clearTarget("船体回池");
        }
        for (Set<Long> rejected : REJECTED_BUILDS.values()) rejected.remove(shipId);
    }

    static void expire(Map<Long, GroundIfvCombatState> units, long now, java.util.function.Consumer<GroundIfvCombatState> removed) {
        units.values().removeIf(state -> {
            if (now >= state.lastTick && now - state.lastTick <= 60) return false;
            state.clearTarget(now < state.lastTick ? "世界时钟回退" : "核心心跳丢失");
            removed.accept(state);
            return true;
        });
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Iterator<Map.Entry<ServerLevel, Map<Long, GroundIfvCombatState>>> worlds = WORLDS.entrySet().iterator(); worlds.hasNext();) {
            Map.Entry<ServerLevel, Map<Long, GroundIfvCombatState>> world = worlds.next();
            long now = world.getKey().getGameTime();
            expire(world.getValue(), now, GroundIfvLoss::record);
            if (world.getValue().isEmpty()) worlds.remove();
        }
        GroundIfvLoss.review(); // damage callbacks may release a ship, outside the WORLDS traversal
    }

    @SubscribeEvent
    public static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Map<Long, GroundIfvCombatState> units = WORLDS.remove(level);
            if (units != null) for (GroundIfvCombatState state : units.values()) state.clearTarget("世界卸载");
            GroundIfvLoss.unload(level);
            REJECTED_BUILDS.remove(level);
            GroundIfvTargets.clear(level);
            GroundIfvHearing.clear(level);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        for (Map<Long, GroundIfvCombatState> units : WORLDS.values()) {
            for (GroundIfvCombatState state : units.values()) state.clearTarget("服务器停止");
        }
        WORLDS.clear();
        GroundIfvLoss.clear();
        REJECTED_BUILDS.clear();
        GroundIfvTargets.clearAll();
        GroundIfvHearing.clearAll();
    }
}
