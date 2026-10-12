package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * EMP pulse: cripples TAOV PlayerHelm (thrust/pivot) for a window,
 * and damps VS ship velocity. Must run after helm tick / undo underwater "fix"
 * that would otherwise restore maxThrust.
 */
public final class EmpPulseTracker {

    private static final List<Pulse> PULSES = new ArrayList<>();

    private static Class<?> taovHelmClass;
    private static Class<?> taovContextClass;
    private static Method mMaxThrust;
    private static Method mSetMaxThrust;
    private static Method mMaxPivot;
    private static Method mSetMaxPivot;
    private static Method mSetThrust;
    private static Method mSetPivot;
    private static Field contextField;
    private static Field lerpedThrustField;
    private static Field lerpedPivotField;
    private static boolean reflectTried;
    private static boolean reflectOk;

    private EmpPulseTracker() {}

    public static void start(ServerLevel level, Vec3 center, double radius, double dampen, int durationTicks) {
        PULSES.add(new Pulse(level.dimension(), center, radius, dampen, durationTicks));
        applyPulse(level, center, radius, dampen);
        notifyPlayers(level, center, radius);
        spawnEmpVisuals(level, center, radius);
    }

    public static boolean isActive() {
        return !PULSES.isEmpty();
    }

    /** True if this world-space point is inside any active EMP pulse. */
    public static boolean isWorldPosAffected(ServerLevel level, Vec3 worldPos) {
        if (PULSES.isEmpty()) return false;
        for (Pulse p : PULSES) {
            if (!p.dim.equals(level.dimension())) continue;
            if (worldPos.distanceToSqr(p.center) <= p.radius * p.radius) return true;
        }
        return false;
    }

    public static boolean isBlockPosAffected(ServerLevel level, BlockPos pos) {
        return isWorldPosAffected(level, VsShipCache.getBlockWorldPos(level, pos));
    }

    /** Re-apply helm cripple without advancing pulse timers (call at LevelTick START). */
    public static void crippleActiveHelms(ServerLevel level) {
        if (PULSES.isEmpty()) return;
        for (Pulse p : PULSES) {
            if (!p.dim.equals(level.dimension())) continue;
            crippleTaovHelms(level, p.center, p.radius);
        }
    }

    public static void tick(ServerLevel level) {
        if (PULSES.isEmpty()) return;
        Iterator<Pulse> it = PULSES.iterator();
        while (it.hasNext()) {
            Pulse p = it.next();
            if (!p.dim.equals(level.dimension())) continue;
            p.ticksLeft--;
            if (p.ticksLeft <= 0) {
                it.remove();
                continue;
            }
            // Every tick: keep TAOV helm dead (START-phase underwater fix otherwise restores it)
            applyPulse(level, p.center, p.radius, p.dampen);
            if ((p.ticksLeft % 10) == 0) {
                spawnEmpVisuals(level, p.center, p.radius * 0.6);
            }
        }
    }

    private static void applyPulse(ServerLevel level, Vec3 center, double radius, double dampen) {
        VS2ReflectionHelper.applyEmpBlast(level, center, radius, dampen);
        crippleTaovHelms(level, center, radius);
    }

    private static void crippleTaovHelms(ServerLevel level, Vec3 center, double radius) {
        ensureReflect();
        if (!reflectOk) return;

        double rSq = radius * radius;
        Set<Long> hitShips = new HashSet<>();
        for (VsShipCache.CachedShip ship : VsShipCache.query(level, BlockPos.containing(center), radius + 40.0, Double.NEGATIVE_INFINITY)) {
            if (ship.pos().distanceToSqr(center) <= rSq) {
                hitShips.add(ship.id());
            }
        }

        // 优先走舵机索引，避免每 tick 全图 visibleChunkMap 反射扫
        List<BlockPos> helms = com.yourname.radaraddon.vs2.TaovHelmIndex.snapshot(level);
        if (!helms.isEmpty()) {
            for (BlockPos pos : helms) {
                BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, pos);
                if (be == null || !taovHelmClass.isInstance(be)) {
                    com.yourname.radaraddon.vs2.TaovHelmIndex.unregister(level, pos);
                    continue;
                }
                if (!isHelmInPulse(level, pos, center, rSq, hitShips)) continue;
                crippleOneHelm(be);
            }
            return;
        }

        // 索引尚未建立时退回一次范围扫描（随后 START 的 helm fix 会填索引）
        try {
            Object chunkSource = level.getClass().getMethod("getChunkSource").invoke(level);
            Object chunkMap = chunkSource.getClass().getDeclaredField("chunkMap").get(chunkSource);
            @SuppressWarnings("unchecked")
            java.util.Map<?, ?> visibleChunkMap =
                    (java.util.Map<?, ?>) chunkMap.getClass().getDeclaredField("visibleChunkMap").get(chunkMap);

            List<BlockPos> found = new ArrayList<>();
            for (Object holder : visibleChunkMap.values()) {
                Object chunk = holder.getClass().getMethod("getFullChunk").invoke(holder);
                if (chunk == null) continue;
                @SuppressWarnings("unchecked")
                java.util.Map<?, ?> blockEntities =
                        (java.util.Map<?, ?>) chunk.getClass().getMethod("getBlockEntities").invoke(chunk);
                for (Object raw : blockEntities.values()) {
                    if (!(raw instanceof BlockEntity be)) continue;
                    if (!taovHelmClass.isInstance(be)) continue;
                    BlockPos pos = be.getBlockPos();
                    found.add(pos.immutable());
                    if (!isHelmInPulse(level, pos, center, rSq, hitShips)) continue;
                    crippleOneHelm(be);
                }
            }
            if (!found.isEmpty()) {
                com.yourname.radaraddon.vs2.TaovHelmIndex.replaceAll(level, found);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isHelmInPulse(ServerLevel level, BlockPos pos, Vec3 center, double rSq, Set<Long> hitShips) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (hitShips.contains(id)) return true;
        }
        Vec3 world = VsShipCache.getBlockWorldPos(level, pos);
        return world.distanceToSqr(center) <= rSq;
    }

    private static void crippleOneHelm(Object be) {
        try {
            mSetThrust.invoke(be, 0.0);
            mSetPivot.invoke(be, 0.0);
            mSetMaxThrust.invoke(be, 0.01);
            mSetMaxPivot.invoke(be, 0.01);
            if (contextField != null && lerpedThrustField != null && lerpedPivotField != null) {
                Object ctx = contextField.get(be);
                if (ctx != null) {
                    lerpedThrustField.setDouble(ctx, 0.0);
                    lerpedPivotField.setDouble(ctx, 0.0);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void ensureReflect() {
        if (reflectTried) return;
        reflectTried = true;
        try {
            ClassLoader cl = EmpPulseTracker.class.getClassLoader();
            taovHelmClass = Class.forName("com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity", true, cl);
            taovContextClass = Class.forName("com.verr1.taov.blocks.player_helm.PlayerHelmControlContext", true, cl);
            mMaxThrust = taovHelmClass.getMethod("maxThrust");
            mSetMaxThrust = taovHelmClass.getMethod("setMaxThrust", double.class);
            mMaxPivot = taovHelmClass.getMethod("maxPivot");
            mSetMaxPivot = taovHelmClass.getMethod("setMaxPivot", double.class);
            mSetThrust = taovHelmClass.getMethod("setThrust", double.class);
            mSetPivot = taovHelmClass.getMethod("setPivot", double.class);
            contextField = taovHelmClass.getDeclaredField("context");
            contextField.setAccessible(true);
            lerpedThrustField = taovContextClass.getDeclaredField("lerpedThrust");
            lerpedThrustField.setAccessible(true);
            lerpedPivotField = taovContextClass.getDeclaredField("lerpedPivot");
            lerpedPivotField.setAccessible(true);
            reflectOk = true;
        } catch (Throwable t) {
            reflectOk = false;
            System.err.println("[EMP] TAOV PlayerHelm reflect failed: " + t.getMessage());
        }
    }

    private static void spawnEmpVisuals(ServerLevel level, Vec3 center, double radius) {
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 40, radius * 0.4, 2.0, radius * 0.4, 0.15);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 50, radius * 0.35, 1.5, radius * 0.35, 0.2);
        level.sendParticles(ParticleTypes.WITCH, center.x, center.y, center.z, 25, radius * 0.3, 1.0, radius * 0.3, 0.05);
        level.sendParticles(ParticleTypes.FLASH, center.x, center.y + 1.0, center.z, 3, 0.5, 0.5, 0.5, 0);
        // Arc sparks around the rim
        for (int i = 0; i < 12; i++) {
            double a = (Math.PI * 2.0 * i) / 12.0;
            double ox = Math.cos(a) * radius * 0.55;
            double oz = Math.sin(a) * radius * 0.55;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    center.x + ox, center.y + 1.0, center.z + oz, 4, 0.3, 0.8, 0.3, 0.08);
        }
    }

    private static void notifyPlayers(ServerLevel level, Vec3 center, double radius) {
        double r = Math.max(radius, 64.0);
        AABB box = new AABB(center.x - r, center.y - r, center.z - r,
                center.x + r, center.y + r, center.z + r);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, box)) {
            player.displayClientMessage(
                    Component.literal("§b§l[EMP] §f电磁脉冲！§eTAOV 船舵推力/转向失灵"), true);
            RadarAddonNetwork.sendToClient(player, new ScreenShakePacket(1.6f, 35));
        }
    }

    private static final class Pulse {
        final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim;
        final Vec3 center;
        final double radius;
        final double dampen;
        int ticksLeft;

        Pulse(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim,
              Vec3 center, double radius, double dampen, int ticks) {
            this.dim = dim;
            this.center = center;
            this.radius = radius;
            this.dampen = dampen;
            this.ticksLeft = ticks;
        }
    }
}
