package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.ShipForceLedger;
import com.yourname.radaraddon.vs2.ShipForceSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * VS 船红外热度：优先读推进/动力块的实时推力；读不到推力时按水平速度推算（{@link IrMotionHeat}），停着的铁板船仍为 0。
 * 采样 {@link ExistingBlockEntities#forEachBox}，禁止 {@code getBlockEntity}。
 */
public final class IrHeatIndex {

    /** 一台参考喷口（与旋翼 JET_REF 对齐） */
    public static final double JET_UNIT = 300_000.0;
    /** 热焰约 2.5 台满推喷口 */
    public static final double FLARE_HEAT = 2.5 * JET_UNIT;
    /** 低于此视为冷目标，不能锁 */
    public static final double COLD_GATE = JET_UNIT * 0.05;
    public static final double FLARE_WIN = 1.15;
    private static final int MEMO_TICKS = 12;
    private static final double DECAY = 0.88;
    private static final int MAX_BE = 384;

    private static final Map<Long, IrHeatMemo> MEMO = new ConcurrentHashMap<>();

    private IrHeatIndex() {}

    public static boolean isHot(double heat) {
        return heat >= COLD_GATE;
    }

    public static double apparent(double heat, double dist) {
        double d = Math.max(8.0, dist);
        return heat / (d * d);
    }

    /** 1 次点乘的轻量方位角热特征权重：迎头(0.62) / 侧向(0.95) / 尾后(1.35)。 */
    public static double aspectWeight(@Nullable Vec3 targetForward, @Nullable Vec3 targetToSeeker) {
        if (targetForward == null || targetToSeeker == null
                || targetForward.lengthSqr() < 1.0e-8 || targetToSeeker.lengthSqr() < 1.0e-8) {
            return 1.0;
        }
        double dot = targetForward.dot(targetToSeeker) / Math.sqrt(targetForward.lengthSqr() * targetToSeeker.lengthSqr());
        dot = Math.max(-1.0, Math.min(1.0, dot));
        return dot >= 0.0 ? (0.95 - 0.33 * dot) : (0.95 - 0.40 * dot);
    }

    @Nullable
    public static IrHeatMemo memoOfShip(long shipId) {
        return shipId == 0L ? null : MEMO.get(shipId);
    }

    public static boolean flareBeatsShip(double shipHeat, double shipDist, double flareAppSum) {
        if (flareAppSum <= 0.0) {
            return false;
        }
        if (!isHot(shipHeat)) {
            return true;
        }
        return flareAppSum > apparent(shipHeat, shipDist) * FLARE_WIN;
    }

    public static double heatOfShip(@Nullable Level level, long shipId) {
        if (level == null || shipId == 0L) {
            return 0.0;
        }
        if (!VS2ReflectionHelper.isVS2Present() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return 0.0;
        }
        long now;
        try {
            now = level.getGameTime();
        } catch (Throwable t) {
            return 0.0;
        }
        IrHeatMemo prev = MEMO.get(shipId);
        if (prev != null && now - prev.at >= 0 && now - prev.at < MEMO_TICKS) {
            return prev.heat;
        }
        IrHeatMemo m = prev != null ? prev : new IrHeatMemo();
        double raw = scanRaw(level, shipId, m);
        if (raw >= m.heat) {
            m.heat = raw;
        } else {
            m.heat = Math.max(raw, m.heat * DECAY);
        }
        m.raw = raw;
        m.at = now;
        MEMO.put(shipId, m);
        return m.heat;
    }

    public static void forget(long shipId) {
        if (shipId != 0L) {
            MEMO.remove(shipId);
        }
    }

    private static double scanRaw(Level level, long shipId, IrHeatMemo memo) {
        Object ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) {
            return ledgerFallback(shipId, 0);
        }
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) {
            return ledgerFallback(shipId, 0);
        }
        int[] n = {0};
        double[] sum = {0.0};
        double[] wx = {0.0}, wy = {0.0}, wz = {0.0};
        double cx = (yard.minX + yard.maxX) * 0.5;
        double cy = (yard.minY + yard.maxY) * 0.5;
        double cz = (yard.minZ + yard.maxZ) * 0.5;
        memo.hullWidth = (float) Math.max(1.0, Math.max(yard.getXsize(), yard.getZsize()));
        memo.hullHeight = (float) Math.max(1.0, yard.getYsize());
        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        int maxZ = (int) Math.ceil(yard.maxZ);
        ExistingBlockEntities.forEachBox(level, minX, minY, minZ, maxX, maxY, maxZ, be -> {
            if (n[0] >= MAX_BE) {
                return;
            }
            double t = thrustOf(be);
            if (t > 0.0) {
                sum[0] += t;
                wx[0] += (be.getBlockPos().getX() + 0.5 - cx) * t;
                wy[0] += (be.getBlockPos().getY() + 0.5 - cy) * t;
                wz[0] += (be.getBlockPos().getZ() + 0.5 - cz) * t;
                n[0]++;
            } else if (t < 0.0) {
                n[0]++;
            }
        });
        memo.scanned = n[0];
        if (sum[0] > 0.0) {
            memo.thrustOffsetX = wx[0] / sum[0];
            memo.thrustOffsetY = wy[0] / sum[0];
            memo.thrustOffsetZ = wz[0] / sum[0];
        } else {
            memo.thrustOffsetX = 0.0;
            memo.thrustOffsetY = 0.0;
            memo.thrustOffsetZ = 0.0;
        }
        double read = n[0] <= 0 ? ledgerFallback(shipId, 0) : sum[0];
        if (read > 0.0) {
            return read;
        }
        // No readable thrust (e.g. TAOV AI helm): infer engine heat from horizontal speed instead of reading 0.
        Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
        return v == null ? 0.0 : IrMotionHeat.of(v.x, v.z, JET_UNIT);
    }

    private static double ledgerFallback(long shipId, int scanned) {
        if (scanned > 0) {
            return 0.0;
        }
        try {
            ShipForceSnap s = ShipForceLedger.get(shipId);
            if (s == null) {
                return 0.0;
            }
            return Math.max(0.0, s.magSum() * 0.25);
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    /** 正数=推力牛顿；负数=认出是推进块但当前 0 推（计入 scanned）。 */
    private static double thrustOf(BlockEntity be) {
        if (be == null) {
            return 0.0;
        }
        if (be instanceof HeliRotorBlockEntity rotor) {
            double d = Math.abs(rotor.getDeliveredThrust());
            return d > 1.0 ? d : -1.0;
        }
        String id = blockId(be);
        if (!isPropulsionId(id)) {
            return 0.0;
        }
        double v = readThrust(be);
        if (v <= 0.0) {
            return -1.0;
        }
        return normalize(v);
    }

    static boolean isPropulsionId(String id) {
        if (id == null || id.isEmpty()) {
            return false;
        }
        if (id.contains("createpropulsion:thruster") || id.contains("createpropulsion:creative_thruster")) {
            return true;
        }
        if (id.equals("vscontrolcraft:jet") || id.equals("vscontrolcraft:jet_rudder")) {
            return true;
        }
        if (id.contains("vscontrolcraft:propeller") || id.contains("vscontrolcraft:spin_thruster")) {
            return true;
        }
        if (id.equals("taov_core:ai_helm") || id.equals("taov_core:player_helm")) {
            return true;
        }
        if (id.startsWith("radaraddon:") && (id.contains("heli_rotor") || id.contains("tail_rotor"))) {
            return true;
        }
        return id.contains(":thruster") && !id.contains("ordinance") && !id.contains("rocket_thruster");
    }

    private static String blockId(BlockEntity be) {
        try {
            var st = be.getBlockState();
            if (st == null) {
                return "";
            }
            var k = BuiltInRegistries.BLOCK.getKey(st.getBlock());
            return k == null ? "" : k.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static double normalize(double v) {
        if (v < 0.0) {
            v = -v;
        }
        if (v <= 8.0) {
            return v * JET_UNIT;
        }
        return v;
    }

    private static double readThrust(BlockEntity be) {
        Object o = be;
        double v = invokeNum(o, "thrust", "getThrust", "getDeliveredThrust"); // 不读 maxThrust：怠速发动机会被当成满推
        if (v > 0.0) {
            return v;
        }
        Object data = invokeObj(o, "getThrusterData", "getLogicalJet", "getJet");
        if (data != null) {
            v = invokeNum(data, "getThrust", "thrust");
            if (v > 0.0) {
                return v;
            }
        }
        v = fieldNum(o, "thrust");
        return v;
    }

    private static double invokeNum(Object o, String... names) {
        if (o == null) {
            return 0.0;
        }
        for (String n : names) {
            try {
                Method m = o.getClass().getMethod(n);
                Object r = m.invoke(o);
                double d = asNum(r);
                if (d > 0.0) {
                    return d;
                }
            } catch (Throwable ignored) {
            }
        }
        return 0.0;
    }

    @Nullable
    private static Object invokeObj(Object o, String... names) {
        if (o == null) {
            return null;
        }
        for (String n : names) {
            try {
                Method m = o.getClass().getMethod(n);
                Object r = m.invoke(o);
                if (r != null) {
                    return r;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static double fieldNum(Object o, String name) {
        if (o == null) {
            return 0.0;
        }
        Class<?> c = o.getClass();
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return asNum(f.get(o));
            } catch (Throwable ignored) {
            }
            c = c.getSuperclass();
        }
        return 0.0;
    }

    private static double asNum(Object r) {
        if (r instanceof Number n) {
            return Math.abs(n.doubleValue());
        }
        if (r == null) {
            return 0.0;
        }
        try {
            Method get = r.getClass().getMethod("get");
            Object inner = get.invoke(r);
            if (inner instanceof Number n2) {
                return Math.abs(n2.doubleValue());
            }
        } catch (Throwable ignored) {
        }
        return 0.0;
    }
}
