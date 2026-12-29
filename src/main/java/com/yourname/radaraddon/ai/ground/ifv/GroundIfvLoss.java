package com.yourname.radaraddon.ai.ground.ifv;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.body.GroundTaovTurret;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlock;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Server-thread diagnostics. No BE, weapon or ship references survive a lost heartbeat. */
final class GroundIfvLoss {
    private static final Map<ServerLevel, Map<Long, GroundIfvLoss>> LOST = new IdentityHashMap<>();
    private final BlockPos core;
    private long missingSince = -1;
    private boolean disabled;
    private String reason = "核心心跳丢失，等待复核";

    GroundIfvLoss(BlockPos core) { this.core = core; }

    static void record(GroundIfvCombatState state) {
        ServerLevel level = state.level;
        if (level.getGameTime() < state.lastTick) GroundIfvHearing.clear(level);
        else LOST.computeIfAbsent(level, k -> new HashMap<>()).put(state.shipId, new GroundIfvLoss(state.core));
        RadarAddonMod.LOGGER.warn("[IFV8] shipId={} core={} lastTick={} now={} reason={}",
                state.shipId, state.core, state.lastTick, level.getGameTime(), state.status);
    }

    static void resume(ServerLevel level, long id) {
        var lost = LOST.get(level);
        if (lost != null) lost.remove(id);
    }
    static void forget(long id) { for (var map : LOST.values()) map.remove(id); }
    static void unload(ServerLevel level) { LOST.remove(level); }
    static void clear() { LOST.clear(); }

    private static boolean deployed(ServerLevel level, long id) {
        var pool = AIServer.MANAGER;
        if (pool == null || !pool.isAI(id) || pool.isInPool(id) || pool.getLevelOf(id).orElse(null) != level)
            return false;
        var net = pool.getNetworkOf(id);
        var info = net == null ? null : net.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        return info != null && "radaraddon".equals(info.namespace) && "ifv8".equalsIgnoreCase(info.name);
    }

    static String nearer(ServerLevel level, Vec3 from, GroundIfvCombatState active) {
        double best = active == null ? GroundIfvCombat.RANGE * GroundIfvCombat.RANGE : active.center.distanceToSqr(from);
        var lost = LOST.get(level);
        String result = null;
        for (Object ship : VsPhysics.loadedShips(level)) {
            long id = VsPhysics.shipId(ship);
            if (active != null && id == active.shipId) continue;
            Vec3 pos = VsPhysics.worldPos(ship);
            if (pos == null || !(pos.distanceToSqr(from) <= best) || !deployed(level, id)) continue;
            GroundIfvLoss entry = lost == null ? null : lost.get(id);
            best = pos.distanceToSqr(from);
            result = "八轮步战车 shipId=" + id + "；" + (entry == null ?
                    (GroundTankSpawner.building(level, id) ? "车体初始化中" : "未收到核心心跳") : entry.reason);
        }
        return result;
    }

    static void review() {
        LOST.forEach((level, map) -> {
            long now = level.getGameTime();
            if (map.isEmpty() || now % 20 != 0) return;
            // A synchronous loss callback may return the original hull to its pool.
            for (long id : List.copyOf(map.keySet())) {
                GroundIfvLoss loss = map.get(id);
                if (loss != null && !loss.disabled) loss.check(level, id, now);
            }
        });
    }

    boolean confirmed(long now, boolean verified, boolean missing) {
        if (!verified || !missing) {
            reason = verified ? "核心仍在，战斗心跳暂停" : "核心心跳丢失，区块或船体归属待确认";
            missingSince = -1;
            return false;
        }
        reason = "核心缺失，复核中";
        if (missingSince < 0 || now < missingSince) missingSince = now;
        return now - missingSince >= 20;
    }

    private void check(ServerLevel level, long id, long now) {
        Object ship = VsPhysics.loadedShipById(level, id);
        var chunk = ship == null ? null : level.getChunkSource().getChunkNow(core.getX() >> 4, core.getZ() >> 4);
        if (chunk == null || !deployed(level, id) || GroundTankSpawner.building(level, id)
                || VsPhysics.shipId(VsPhysics.shipAt(level, core)) != id) {
            confirmed(now, false, false);
            return;
        }
        boolean block = chunk.getBlockState(core).getBlock() instanceof GroundCoreBlock;
        boolean present = ExistingBlockEntities.get(level, core) instanceof GroundCoreBlockEntity be && !be.isRemoved();
        // A core block without its BE can still be loading. Count only fully ticking samples in that case.
        if (!confirmed(now, present || !block || level.isPositionEntityTicking(core), !present)) return;
        var box = VsPhysics.localBounds(ship);
        if (box == null) return;
        for (int x = (int)Math.floor(box.minX) >> 4; x <= (int)Math.floor(box.maxX) >> 4; x++)
            for (int z = (int)Math.floor(box.minZ) >> 4; z <= (int)Math.floor(box.maxZ) >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) { confirmed(now, false, false); return; }
        boolean[] replacement = {false};
        CrewShipScan.forEach(level, ship, be -> {
            if (be instanceof GroundCoreBlockEntity && !be.isRemoved()
                    && VsPhysics.shipId(VsPhysics.shipAt(level, be.getBlockPos())) == id) replacement[0] = true;
        });
        if (replacement[0]) { reason = "存在替换核心，等待心跳"; missingSince = -1; return; }
        double mass = GroundTaovTurret.inertiaMass(ship);
        if (!(mass > 0 && Double.isFinite(mass))) return;
        disabled = true;
        reason = "核心缺失，车体已失能";
        AiCombatMass.sinkExact(level, id, mass);
    }
}
