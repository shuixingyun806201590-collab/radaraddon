package com.yourname.radaraddon.client;

import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierGhostPlane;
import com.yourname.radaraddon.carrier.CarrierPlaneState;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端幽灵机：多会话 + 船局部坐标乘船矩阵 + 速度外推。
 */
public final class CarrierClientGhosts {

    private static final Map<Long, SmoothGhost> BY_KEY = new ConcurrentHashMap<>();

    private CarrierClientGhosts() {}

    public static void apply(int sessionId, List<CarrierGhostPlane> planes) {
        long now = System.nanoTime();
        if (planes == null) planes = List.of();
        java.util.HashSet<Long> seen = new java.util.HashSet<>();
        for (CarrierGhostPlane p : planes) {
            p.sessionId = sessionId;
            long key = p.compositeKey();
            seen.add(key);
            SmoothGhost g = BY_KEY.computeIfAbsent(key, k -> new SmoothGhost(p));
            g.push(p, now);
        }
        BY_KEY.entrySet().removeIf(e -> {
            SmoothGhost g = e.getValue();
            return g.sessionId == sessionId && !seen.contains(e.getKey());
        });
    }

    public static void clearSession(int sessionId) {
        BY_KEY.entrySet().removeIf(e -> e.getValue().sessionId == sessionId);
    }

    public static void clear() {
        BY_KEY.clear();
    }

    public static int count() {
        return BY_KEY.size();
    }

    public static double viewRangeSq() {
        double r = CarrierConfig.VIEW_RANGE;
        return r * r;
    }

    public static List<CarrierGhostPlane> sample(float partialTick) {
        long now = System.nanoTime();
        double expectSec = Math.max(0.04, CarrierConfig.SYNC_INTERVAL / 20.0);
        Level level = Minecraft.getInstance().level;
        List<CarrierGhostPlane> out = new ArrayList<>(BY_KEY.size());
        for (SmoothGhost g : BY_KEY.values()) {
            out.add(g.sample(now, expectSec, level));
        }
        return out;
    }

    private static final class SmoothGhost {
        int sessionId;
        int id;
        ResourceLocation modelId;
        byte state;
        long shipId;
        byte flags;
        int squadronId;
        double x0, y0, z0, x1, y1, z1;
        float yaw0, pitch0, roll0, yaw1, pitch1, roll1;
        float eng0, eng1;
        /** deg/sec，包迟到时外推桨叶角 */
        float engOmega;
        float gear0, gear1;
        double vx, vy, vz;
        long t0, t1;
        double orbitCx = Double.NaN, orbitCz = Double.NaN;
        float orbitRadius;
        double xferExitX, xferExitZ, xferEntryX, xferEntryZ;

        SmoothGhost(CarrierGhostPlane p) {
            sessionId = p.sessionId;
            id = p.id;
            modelId = p.modelId;
            state = p.state;
            shipId = p.shipId;
            flags = p.flags;
            squadronId = p.squadronId;
            x0 = x1 = p.x;
            y0 = y1 = p.y;
            z0 = z1 = p.z;
            yaw0 = yaw1 = p.yaw;
            pitch0 = pitch1 = p.pitch;
            roll0 = roll1 = p.roll;
            eng0 = eng1 = p.engineRot;
            engOmega = 0f;
            gear0 = gear1 = p.gearState;
            t0 = t1 = System.nanoTime();
            copyPath(p);
        }

        void copyPath(CarrierGhostPlane p) {
            flags = p.flags;
            orbitCx = p.orbitCx;
            orbitCz = p.orbitCz;
            orbitRadius = p.orbitRadius;
            xferExitX = p.xferExitX;
            xferExitZ = p.xferExitZ;
            xferEntryX = p.xferEntryX;
            xferEntryZ = p.xferEntryZ;
        }

        void push(CarrierGhostPlane p, long now) {
            sessionId = p.sessionId;
            id = p.id;
            modelId = p.modelId;
            state = p.state;
            shipId = p.shipId;
            flags = p.flags;
            squadronId = p.squadronId;

            // 甲板机：硬切不插值（组装/机位固定后仍可能跟船微动，插值会抖）
            boolean deckSnap = p.state == CarrierPlaneState.DECK.id || state == CarrierPlaneState.DECK.id;
            boolean spaceChanged = ((flags ^ p.flags) & CarrierGhostPlane.FLAG_SHIP_LOCAL) != 0
                    || shipId != p.shipId;
            if (spaceChanged || deckSnap) {
                x0 = x1 = p.x;
                y0 = y1 = p.y;
                z0 = z1 = p.z;
                yaw0 = yaw1 = p.yaw;
                pitch0 = pitch1 = p.pitch;
                roll0 = roll1 = p.roll;
                eng0 = eng1 = p.engineRot;
                gear0 = gear1 = p.gearState;
                vx = vy = vz = 0;
                t0 = t1 = now;
            } else {
                x0 = x1;
                y0 = y1;
                z0 = z1;
                yaw0 = yaw1;
                pitch0 = pitch1;
                roll0 = roll1;
                eng0 = eng1;
                gear0 = gear1;
                t0 = t1;
                x1 = p.x;
                y1 = p.y;
                z1 = p.z;
                yaw1 = p.yaw;
                pitch1 = p.pitch;
                roll1 = p.roll;
                eng1 = p.engineRot;
                gear1 = p.gearState;
                t1 = now;
                double dt = Math.max(1e-3, (t1 - t0) / 1_000_000_000.0);
                // 桨叶角单调累加：用差分估角速度，避免外推固定 +10 造成抽搐
                float dEng = eng1 - eng0;
                if (dEng < -500f) dEng += 1_000_000f; // 服务端大数回绕
                engOmega = Mth.clamp((float) (dEng / dt), 0f, 2400f);
                // 卡顿导致包间隔很大时，勿用巨位移估超高速（否则外推会飞）
                double nx = (x1 - x0) / dt;
                double ny = (y1 - y0) / dt;
                double nz = (z1 - z0) / dt;
                if (dt > 0.12) {
                    vx = vx * 0.7 + nx * 0.3;
                    vy = vy * 0.7 + ny * 0.3;
                    vz = vz * 0.7 + nz * 0.3;
                } else {
                    vx = vx * 0.35 + nx * 0.65;
                    vy = vy * 0.35 + ny * 0.65;
                    vz = vz * 0.35 + nz * 0.65;
                }
                double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
                double maxSpd = 28.0; // 格/秒上限，挡住异常尖峰
                if (speed > maxSpd) {
                    double s = maxSpd / speed;
                    vx *= s;
                    vy *= s;
                    vz *= s;
                }
            }

            modelId = p.modelId;
            state = p.state;
            shipId = p.shipId;
            flags = p.flags;
            copyPath(p);
        }

        CarrierGhostPlane sample(long now, double expectSec, Level level) {
            double dt = (t1 - t0) / 1_000_000_000.0;
            if (dt < 1e-4) dt = expectSec;

            double age = (now - t1) / 1_000_000_000.0;
            double alpha = (now - t0) / 1_000_000_000.0 / dt;
            CarrierGhostPlane o = new CarrierGhostPlane();
            o.sessionId = sessionId;
            o.id = id;
            o.modelId = modelId;
            o.state = state;
            o.shipId = shipId;
            o.flags = flags;
            o.squadronId = squadronId;
            o.orbitCx = orbitCx;
            o.orbitCz = orbitCz;
            o.orbitRadius = orbitRadius;
            o.xferExitX = xferExitX;
            o.xferExitZ = xferExitZ;
            o.xferEntryX = xferEntryX;
            o.xferEntryZ = xferEntryZ;

            double lx, ly, lz;
            if (alpha <= 1.0) {
                lx = Mth.lerp(alpha, x0, x1);
                ly = Mth.lerp(alpha, y0, y1);
                lz = Mth.lerp(alpha, z0, z1);
                o.yaw = lerpAngle(alpha, yaw0, yaw1);
                o.pitch = (float) Mth.lerp(alpha, pitch0, pitch1);
                o.roll = (float) Mth.lerp(alpha, roll0, roll1);
                o.engineRot = (float) Mth.lerp(alpha, eng0, eng1);
                o.gearState = (float) Mth.lerp(alpha, gear0, gear1);
            } else {
                // 同步包迟到（tick 卡）：沿速度外推更久，渲染跟帧率走而不是定格等包
                double coast = Math.min(0.40, Math.max(expectSec * 2.5, 0.12));
                double ext = Math.min(age, coast);
                lx = x1 + vx * ext;
                ly = y1 + vy * ext;
                lz = z1 + vz * ext;
                // 航向跟水平速度，避免外推位移与机头脱节
                double hs = Math.sqrt(vx * vx + vz * vz);
                if (hs > 0.8) {
                    float wantYaw = (float) Math.toDegrees(Math.atan2(-vx, vz));
                    o.yaw = lerpAngle(Math.min(1.0, ext * 4.0), yaw1, wantYaw);
                } else {
                    o.yaw = yaw1;
                }
                o.pitch = pitch1;
                o.roll = roll1;
                float omega = engOmega > 1f ? engOmega : 900f;
                o.engineRot = eng1 + (float) (ext * omega);
                o.gearState = gear1;
            }

            // 仅当包明确带船坞局部且变换成功时才用；失败则本帧不画（避免画在船坞坐标当世界）
            if ((flags & CarrierGhostPlane.FLAG_SHIP_LOCAL) != 0 && shipId != 0 && level != null
                    && VS2ReflectionHelper.isVS2Present()) {
                Object ship = VS2ReflectionHelper.getShipById(level, shipId);
                if (ship != null) {
                    Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship, lx, ly, lz);
                    if (world != null) {
                        o.x = world.x;
                        o.y = world.y;
                        o.z = world.z;
                        return o;
                    }
                }
                // 变换失败：藏起来，别用船坞数当世界坐标
                o.x = Double.NaN;
                return o;
            }
            o.x = lx;
            o.y = ly;
            o.z = lz;
            return o;
        }

        private static float lerpAngle(double a, float from, float to) {
            float d = Mth.wrapDegrees(to - from);
            return from + (float) (d * a);
        }
    }
}
