package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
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

/** N90M/Z90M attack and installed-device assistance. Driving/goto remains owned by the existing ground driver. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundGuardCombat {
    private static final Map<ServerLevel, Map<Long, GroundGuardState>> WORLDS = new IdentityHashMap<>();
    private static final Map<ServerLevel, Set<Long>> REJECTED = new IdentityHashMap<>();
    private GroundGuardCombat() {}
    public static boolean supports(String model) { return GroundGuardRules.supports(model); }

    public static void coreTick(ServerLevel level, BlockPos pos, String model) {
        if (!supports(model) || !VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()) return;
        if (!(ExistingBlockEntities.get(level, pos) instanceof GroundCoreBlockEntity core)) return;
        Object ship = VsPhysics.shipAt(level, pos);
        long id = VsPhysics.shipId(ship);
        if (ship == null || id <= 0 || TaovAiBridge.pooled(id)) { coreRemoved(level, pos); return; }
        Set<Long> rejected = REJECTED.get(level);
        if (rejected != null && rejected.contains(id)) {
            core.setGuardCombatBlocked(true); coreRemoved(level, pos); return;
        }
        long now = level.getGameTime();
        Map<Long, GroundGuardState> units = WORLDS.computeIfAbsent(level, unused -> new HashMap<>());
        GroundGuardState state = units.get(id);
        if (state != null && state.core != core && !state.core.isRemoved()
                && ExistingBlockEntities.get(level, state.core.getBlockPos()) == state.core
                && now >= state.lastTick && now - state.lastTick <= 2) return; // one controller per hull
        if (state == null || state.core != core || !state.model.equals(model) || now < state.lastTick) {
            if (state != null) state.release("核心实例变化");
            state = new GroundGuardState(level, id, core, model, now);
            units.put(id, state);
        }
        if (state.lastTick == now) return;
        state.lastTick = now;
        state.center = VsPhysics.worldPos(ship);
        if (!finite(state.center) || state.sight == null || GroundTankSpawner.building(level, id)) {
            state.clear("等待 TAOV 车体初始化"); return;
        }
        // APS stays active during targeting, reloads, explicit attack-off and manual gun control.
        state.devices.defend(level, now);
        state.terrain.own(id, VsPhysics.worldBounds(ship));
        if (now - state.createdAt < GroundGuardRules.WARMUP_TICKS) { stop(state, now, "等待出生稳定"); return; }
        if ((state.gun == null || !state.gun.available()) && now >= state.nextFind) {
            if (state.gun != null) state.gun.release();
            state.nextFind = now + GroundGuardRules.DEVICE_SCAN_INTERVAL;
            state.gun = "n90m".equals(model) ? GroundGuardCannon.find(level, id, core) : GroundGuardHeavyGun.find(level, id);
            state.clear(state.gun == null ? "等待原生主武器" : "主武器已连接");
        }
        if (core.getPersistentData().getBoolean("GuardAttackDisabled")) { stop(state, now, "攻击关闭，APS保持激活"); return; }
        if (state.gun != null && state.gun.manual()) { stop(state, now, "玩家操作主炮，攻击让权"); return; }
        Vec3 origin = state.gun == null ? state.center.add(0, 2, 0) : state.gun.muzzle();
        if (!finite(origin)) {
            if (state.gun != null) state.gun.idle();
            origin = state.gun == null ? state.center.add(0, 2, 0) : state.gun.muzzle();
        }
        if (!finite(origin)) { stop(state, now, "炮口坐标未就绪"); return; }
        if (state.target != null) {
            state.target = GroundIfvTargets.refresh(level, id, state.center, GroundGuardRules.RANGE, state.target);
            if (state.target == null) state.clear("目标资格变化");
        }
        if (state.target == null && now >= state.nextScan) {
            state.nextScan = now + GroundGuardRules.SCAN_INTERVAL;
            acquire(state, origin);
        }
        GroundIfvTarget target = state.target;
        if (target == null) { stop(state, now, "搜索敌方玩家、载具与玩家友军步兵"); return; }
        if (!visible(state, origin, target.position())) { stop(state, now, "目标被遮挡，重新索敌"); return; }
        boolean acquired = state.gate.observe(now, target.key(), true, true);
        if (state.gun != null) state.gun.aim(target);
        state.devices.attack(level, now, state.center, target, acquired);
        if (state.gun != null && !state.gun.hasSolution()) {
            if (state.unsolvedSince == Long.MIN_VALUE) state.unsolvedSince = now;
            state.status = "主武器当前目标无可用射击解";
            if (now - state.unsolvedSince >= 20) {
                state.rejectedKey = target.key(); state.rejectUntil = now + 40;
                state.clear("短暂跳过无法命中的目标");
            }
            return;
        }
        state.unsolvedSince = Long.MIN_VALUE;
        state.status = !acquired ? "确认并瞄准目标" : state.gun == null ? "主炮不可用，副武器交战" : state.gun.status();
        if (!acquired || state.gun == null || !state.gun.ready()) return;
        // Revalidate the ownership feed immediately before the actual shot, then its curved native trajectory.
        GroundIfvTarget current = GroundIfvTargets.refresh(level, id, state.center, GroundGuardRules.RANGE, target);
        Vec3 muzzle = state.gun.muzzle();
        Vec3[] path = state.gun.path();
        boolean sight = current != null && visible(state, muzzle, current.position());
        boolean lane = sight && pathClear(state, path) && !GroundIfvTargets.friendlyInPath(level, id, path, current);
        if (!state.gate.mayFire(now, target.key(), current != null, sight, lane, state.gun.ready())) {
            state.status = "弹道受阻或存在友军，等待"; return;
        }
        if (state.gun.fire()) { state.gate.fired(now); state.shots++; state.status = "主武器开火"; }
    }

    private static void acquire(GroundGuardState state, Vec3 origin) {
        int count = GroundIfvTargets.gather(state.level, state.shipId, state.center, GroundGuardRules.RANGE, state.candidates);
        int checked = Math.min(count, 8), start = count == 0 ? 0 : Math.floorMod(state.scanCursor, count);
        GroundIfvTarget best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < checked; i++) {
            GroundIfvTarget candidate = state.candidates[(start + i) % count];
            if (candidate.key().equals(state.rejectedKey) && state.level.getGameTime() < state.rejectUntil) continue;
            double distance = origin.distanceToSqr(candidate.position());
            if (distance < nearest && visible(state, origin, candidate.position())) { best = candidate; nearest = distance; }
        }
        state.scanCursor = start + checked;
        state.target = best; state.gate.clear(); Arrays.fill(state.candidates, null);
    }

    private static void stop(GroundGuardState state, long now, String why) {
        state.clear(why);
        if (state.gun != null) state.gun.idle();
        state.devices.attack(state.level, now, state.center, null, false);
    }
    private static boolean visible(GroundGuardState state, Vec3 from, Vec3 to) {
        return finite(from) && finite(to) && state.sight.rayClear(from.x, from.y, from.z, to.x, to.y, to.z);
    }
    private static boolean pathClear(GroundGuardState state, Vec3[] path) {
        if (path == null || path.length < 2 || path.length > 9) return false;
        for (int i = 1; i < path.length; i++) if (!visible(state, path[i - 1], path[i])) return false;
        return true;
    }
    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z)
                && Math.abs(p.x) < 27_000_000 && Math.abs(p.z) < 27_000_000;
    }

    public static void coreRemoved(Level level, BlockPos core) {
        Map<Long, GroundGuardState> units = WORLDS.get(level);
        if (units == null) return;
        for (Iterator<GroundGuardState> it = units.values().iterator(); it.hasNext();) {
            GroundGuardState state = it.next();
            if (state.core.getBlockPos().equals(core)) { state.release("核心卸载或移除"); it.remove(); }
        }
        if (units.isEmpty()) WORLDS.remove(level);
    }

    public static void buildFinished(ServerLevel level, long shipId, BlockPos pos, boolean success) {
        if (!VsPhysics.isLiveLevel(level) || shipId <= 0) return;
        if (success) {
            Set<Long> rejected = REJECTED.get(level);
            if (rejected != null) { rejected.remove(shipId); if (rejected.isEmpty()) REJECTED.remove(level); }
        } else REJECTED.computeIfAbsent(level, unused -> new HashSet<>()).add(shipId);
        Object ship = VsPhysics.loadedShipById(level, shipId);
        if (ship != null && VsPhysics.shipLevel(level, ship) instanceof ServerLevel yard) {
            CrewShipScan.forEach(yard, ship, be -> {
                if (be instanceof GroundCoreBlockEntity core) core.setGuardCombatBlocked(!success);
            });
        } else if (pos != null && ExistingBlockEntities.get(level, pos) instanceof GroundCoreBlockEntity core)
            core.setGuardCombatBlocked(!success);
        GroundGuardState state = get(level, shipId);
        if (state != null) state.clear(success ? "车体生成完成" : "生成失败，持久停火");
    }

    public static void forget(long shipId) {
        for (Map<Long, GroundGuardState> units : WORLDS.values()) {
            GroundGuardState state = units.remove(shipId);
            if (state != null) state.release("TAOV船体回池");
        }
        for (Set<Long> rejected : REJECTED.values()) rejected.remove(shipId);
    }
    public static int apsRemaining(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId); return state == null ? -1 : state.devices.apsRemaining();
    }
    public static void capApsRemaining(ServerLevel level, long shipId, int remaining) {
        GroundGuardState state = get(level, shipId); if (state != null) state.devices.capApsRemaining(remaining);
    }
    public static void apsRoundSpent(ServerLevel level, long shipId, com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity launcher) {
        GroundGuardState state = get(level, shipId);
        if (state != null) state.devices.apsRoundSpent(level, launcher);
    }
    public static String status(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId); return state == null ? "N90M/Z90M攻击系统未连接" : state.describe();
    }
    public static String model(ServerLevel level, long shipId) {
        GroundGuardState state = get(level, shipId); return state == null ? "" : state.model;
    }
    public static boolean setAttackEnabled(ServerLevel level, long shipId, boolean enabled) {
        GroundGuardState state = get(level, shipId);
        if (state == null) return false;
        state.core.getPersistentData().putBoolean("GuardAttackDisabled", !enabled);
        state.core.setChanged();
        state.clear(enabled ? "攻击开启" : "攻击关闭，APS保持激活");
        if (!enabled && state.gun != null) state.gun.release();
        return true;
    }
    private static GroundGuardState get(ServerLevel level, long shipId) {
        Map<Long, GroundGuardState> units = WORLDS.get(level); return units == null ? null : units.get(shipId);
    }
    public static void clearAll() {
        for (Map<Long, GroundGuardState> units : WORLDS.values()) for (GroundGuardState state : units.values()) state.release("服务器停止");
        WORLDS.clear(); REJECTED.clear();
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Iterator<Map.Entry<ServerLevel, Map<Long, GroundGuardState>>> worlds = WORLDS.entrySet().iterator(); worlds.hasNext();) {
            var world = worlds.next(); long now = world.getKey().getGameTime();
            world.getValue().values().removeIf(state -> {
                if (now >= state.lastTick && now - state.lastTick <= 2) return false;
                state.release("核心心跳丢失"); return true;
            });
            if (world.getValue().isEmpty()) worlds.remove();
        }
    }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Map<Long, GroundGuardState> units = WORLDS.remove(level);
            if (units != null) for (GroundGuardState state : units.values()) state.release("世界卸载");
            REJECTED.remove(level);
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { clearAll(); }
}
