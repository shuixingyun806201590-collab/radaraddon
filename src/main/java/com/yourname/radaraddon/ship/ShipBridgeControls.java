package com.yourname.radaraddon.ship;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.TaovHelmIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 桥楼控件 → 飞艇中央总线 + TAOV {@code player_helm}。
 * 车钟/舵机始终双写：总线（旋翼）+ TAOV 战舰舵，避免互相踩死。
 */
public final class ShipBridgeControls {

    private static final int FALLBACK_R = 48;

    private static Class<?> taovHelmClass;
    private static Method setThrust;
    private static Method setPivot;
    private static boolean taovResolved;

    private ShipBridgeControls() {}

    public static int applyThrust(ServerLevel level, BlockPos from, double thrust) {
        if (level == null || from == null) return 0;
        double t = clamp(thrust, -1.0, 1.0);
        int n = 0;

        Object ship = VsPhysics.shipAt(level, from);
        long shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        if (shipId > 0L) {
            AirshipForceBus.setThrust(shipId, ship, t);
            n++;
        }

        // 始终写 TAOV：有旋翼时总线也吃 thrust，但车钟必须能动战舰舵
        int taov = writeTaovHelms(level, from, shipId, t, true);
        n += taov;
        diagBridge("thrust", t, shipId, taov);
        return n;
    }

    public static int applyPivot(ServerLevel level, BlockPos from, double pivot) {
        if (level == null || from == null) return 0;
        double p = clamp(pivot, -1.0, 1.0);
        int n = 0;

        Object ship = VsPhysics.shipAt(level, from);
        long shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        if (shipId > 0L) {
            AirshipForceBus.setPivot(shipId, ship, p);
            n++;
        }

        int taov = writeTaovHelms(level, from, shipId, p, false);
        n += taov;
        diagBridge("pivot", p, shipId, taov);
        return n;
    }

    private static long lastBridgeDiagNanos;
    private static void diagBridge(String kind, double v, long shipId, int taovN) {
        if (!AirshipForceBus.helmDiagEnabled()) return;
        long now = System.nanoTime();
        if (now - lastBridgeDiagNanos < 1_000_000_000L) return;
        lastBridgeDiagNanos = now;
        RadarAddonMod.LOGGER.info(
                "[HelmBridge] {}={}/ ship={} taovN={} rotors={} hdgHold={}",
                kind, String.format("%.2f", v), shipId, taovN,
                AirshipForceBus.hasActiveRotors(shipId),
                AirshipForceBus.hasHeadingHold(shipId));
    }

    private static int writeTaovHelms(ServerLevel level, BlockPos from, long shipId,
                                      double value, boolean thrust) {
        ensureTaov();
        if (taovHelmClass == null) return 0;

        int n = 0;
        List<BlockEntity> helms = findTaovHelms(level, from, shipId);
        for (BlockEntity be : helms) {
            try {
                if (thrust) {
                    setThrust.invoke(be, value);
                } else {
                    setPivot.invoke(be, value);
                }
                n++;
            } catch (Throwable ignored) {
            }
        }
        return n;
    }

    private static List<BlockEntity> findTaovHelms(ServerLevel level, BlockPos from, long shipId) {
        List<BlockEntity> out = new ArrayList<>();
        ensureTaov();
        if (taovHelmClass == null) return out;

        TaovHelmIndex.forEachPresent(level, taovHelmClass, (pos, be) -> {
            if (shipId != 0L) {
                Object other = VsPhysics.shipAt(level, pos);
                if (other == null || VS2ReflectionHelper.getShipId(other) != shipId) return;
            }
            out.add(be);
        });
        if (!out.isEmpty()) return out;

        Object ship = shipId > 0L ? VsPhysics.shipAt(level, from) : null;
        AABB yard = ship != null ? VS2ReflectionHelper.getShipyardAABB(ship) : null;
        if (yard != null) {
            int minX = (int) Math.floor(yard.minX) - 1;
            int maxX = (int) Math.ceil(yard.maxX) + 1;
            int minY = (int) Math.floor(yard.minY) - 1;
            int maxY = (int) Math.ceil(yard.maxY) + 1;
            int minZ = (int) Math.floor(yard.minZ) - 1;
            int maxZ = (int) Math.ceil(yard.maxZ) + 1;
            MutableBlockPos m = new MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        m.set(x, y, z);
                        collect(level, m, shipId, out);
                    }
                }
            }
            if (!out.isEmpty()) return out;
        }

        MutableBlockPos m = new MutableBlockPos();
        for (int dx = -FALLBACK_R; dx <= FALLBACK_R; dx += 2) {
            for (int dy = -12; dy <= 20; dy += 2) {
                for (int dz = -FALLBACK_R; dz <= FALLBACK_R; dz += 2) {
                    m.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                    collect(level, m, shipId, out);
                }
            }
        }
        return out;
    }

    private static void collect(ServerLevel level, BlockPos pos, long shipId, List<BlockEntity> out) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null || taovHelmClass == null || !taovHelmClass.isInstance(be)) return;
        if (shipId != 0L) {
            Object other = VsPhysics.shipAt(level, pos);
            if (other == null || VS2ReflectionHelper.getShipId(other) != shipId) return;
        }
        for (BlockEntity existing : out) {
            if (existing.getBlockPos().equals(pos)) return;
        }
        out.add(be);
    }

    private static void ensureTaov() {
        if (taovResolved) return;
        taovResolved = true;
        try {
            ClassLoader cl = ShipBridgeControls.class.getClassLoader();
            taovHelmClass = Class.forName("com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity", true, cl);
            setThrust = taovHelmClass.getMethod("setHelmThrustOutput", double.class);
            setPivot = taovHelmClass.getMethod("setHelmPivotOutput", double.class);
        } catch (Throwable t) {
            taovHelmClass = null;
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
