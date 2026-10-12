package com.yourname.radaraddon.carrier;

import net.minecraft.util.Mth;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 录制航母幽灵机每 tick 位姿。
 * <p>
 * 默认自动：空中机起飞即写，回甲板或关服时落盘 {@code carrier_mocap/ghost_*.jsonl}。
 * 仍可用 /carrier ghostlog 手动干预。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CarrierGhostFlightLogger {

    private static final CarrierGhostFlightLogger INSTANCE = new CarrierGhostFlightLogger();
    /** 空中后连续在甲板多久才 flush（tick）——避免短暂 DECK 抖动切文件 */
    private static final int DECK_IDLE_FLUSH_TICKS = 40;

    public static CarrierGhostFlightLogger get() {
        return INSTANCE;
    }

    private final Map<Long, Rec> active = new ConcurrentHashMap<>();
    private Path lastFile;
    private boolean autoEnabled = true;

    private CarrierGhostFlightLogger() {}

    public boolean isActive() {
        return !active.isEmpty();
    }

    public Path lastFile() {
        return lastFile;
    }

    public void setAutoEnabled(boolean on) {
        this.autoEnabled = on;
    }

    public String status() {
        if (active.isEmpty()) {
            return lastFile != null
                    ? "§7[GhostLog] 自动待命 · 上次: " + lastFile.getFileName()
                    : "§7[GhostLog] 自动待命 · 起飞后开始写 carrier_mocap/ghost_*.jsonl";
        }
        StringBuilder sb = new StringBuilder("§b[GhostLog] 自动录制中 · ");
        int i = 0;
        for (Rec r : active.values()) {
            if (i++ > 0) sb.append(", ");
            sb.append(String.format(Locale.ROOT, "s%d#p%d(%d帧)", r.sessionId, r.planeId, r.frames.size()));
        }
        return sb.toString();
    }

    /**
     * 手动开始（仍可用）。planeId=0 时取唯一空中机。
     */
    public String start(CarrierSession session, int planeId, double tx, double ty, double tz) {
        if (session == null) return "§c[GhostLog] 无航母会话";
        CarrierSimPlane plane = resolvePlane(session, planeId);
        if (plane == null) {
            return "§c[GhostLog] 找不到飞机（先起飞一架，或指定 id）· " + listAirborne(session);
        }
        long key = key(session.getSessionId(), plane.id);
        if (active.containsKey(key)) {
            return "§e[GhostLog] #" + plane.id + " 已在录制";
        }
        Rec r = new Rec(session.getSessionId(), plane.id, tx, ty, tz, false);
        active.put(key, r);
        return String.format(Locale.ROOT,
                "§a[GhostLog] 手动开始 · session=%d plane=#%d target=(%.0f,%.0f,%.0f)\n" +
                        "§7结束后 /carrier ghostlog stop（或回甲板自动保存）",
                r.sessionId, r.planeId, tx, ty, tz);
    }

    public String stop() {
        if (active.isEmpty()) return "§e[GhostLog] 当前无录制";
        int n = flushAll("manual-stop");
        return "§a[GhostLog] 已停止并保存 " + n + " 个文件"
                + (lastFile != null ? "\n§7最近: " + lastFile.toAbsolutePath() : "");
    }

    /** 由 {@link CarrierSession#serverTick} 在 tickPlane 之后调用 */
    public void afterPlaneTick(CarrierSession session, CarrierSimPlane p) {
        if (session == null || p == null) return;
        long key = key(session.getSessionId(), p.id);
        Rec r = active.get(key);

        boolean airborne = p.state != CarrierPlaneState.DECK;
        if (airborne) {
            if (r == null && autoEnabled) {
                r = new Rec(session.getSessionId(), p.id, 0, 71, 0, true);
                active.put(key, r);
            }
            if (r != null) {
                r.deckIdle = 0;
                appendFrame(r, p);
                // 空中也定期落盘，避免未着陆/未关服时下一会话无日志
                if (r.auto && r.tick > 0 && r.tick % 400 == 0) {
                    flushRec(r, "auto-checkpoint", false);
                }
            }
            return;
        }

        // 甲板：若在录，短暂 idle 后落盘
        if (r != null) {
            r.deckIdle++;
            if (r.deckIdle >= DECK_IDLE_FLUSH_TICKS) {
                active.remove(key);
                flushRec(r, "deck", true);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        get().flushAll("server-stop");
    }

    private int flushAll(String reason) {
        int n = 0;
        Iterator<Map.Entry<Long, Rec>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Rec r = it.next().getValue();
            it.remove();
            if (flushRec(r, reason, true)) n++;
        }
        return n;
    }

    private boolean flushRec(Rec r, String reason) {
        return flushRec(r, reason, true);
    }

    /**
     * @param clearFrames true=结束录制并清空；false=检查点写入后继续累加
     */
    private boolean flushRec(Rec r, String reason, boolean clearFrames) {
        if (r.frames.isEmpty()) return false;
        Path dir = FMLPaths.GAMEDIR.get().resolve("carrier_mocap");
        try {
            Files.createDirectories(dir);
            String name = "ghost_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
                    + "_s" + r.sessionId + "_p" + r.planeId
                    + (r.auto ? "_auto" : "")
                    + (clearFrames ? "" : "_ckpt")
                    + ".jsonl";
            Path file = dir.resolve(name);
            try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                w.write(String.format(Locale.ROOT,
                        "# carrier_ghostlog v2 sessionId=%d planeId=%d target=%.6f,%.6f,%.6f frames=%d auto=%s reason=%s states=%s",
                        r.sessionId, r.planeId, r.targetX, r.targetY, r.targetZ, r.frames.size(),
                        r.auto, reason, String.join(";", r.stateLog)));
                w.newLine();
                w.write("# t\tx\ty\tz\tyaw\tpitch\troll\tcourse\tbodyYaw\tvx\tvy\tvz\tspd\thspd\tstate\txferStage\torbitTransit\tmoveSpeed\tphase\tradius\torbitCx\torbitCz\txferKind\ttag");
                w.newLine();
                for (Frame f : r.frames) {
                    w.write(String.format(Locale.ROOT,
                            "%d\t%.6f\t%.6f\t%.6f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.6f\t%.6f\t%.6f\t%.6f\t%.6f\t%s\t%d\t%d\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%s\t%s",
                            f.t, f.x, f.y, f.z, f.yaw, f.pitch, f.roll, f.course, f.bodyYaw,
                            f.vx, f.vy, f.vz, f.spd, f.hspd,
                            f.state, f.xferStage, f.orbitTransit ? 1 : 0, f.moveSpeed,
                            f.phase, f.radius, f.orbitCx, f.orbitCz,
                            f.xferKind == null || f.xferKind.isEmpty() ? "-" : f.xferKind,
                            f.tag == null || f.tag.isEmpty() ? "-" : f.tag));
                    w.newLine();
                }
            }
            lastFile = file;
            if (clearFrames) {
                r.frames.clear();
                r.stateLog.clear();
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void appendFrame(Rec r, CarrierSimPlane p) {
        String st = p.state.name();
        if (p.orbitTransit) st = st + "+XFER" + p.xferStage;
        if (!st.equals(r.lastState)) {
            r.stateLog.add(r.tick + ":" + st);
            r.lastState = st;
        }

        double vx = p.x - p.prevX;
        double vy = p.y - p.prevY;
        double vz = p.z - p.prevZ;
        double spd = Math.sqrt(vx * vx + vy * vy + vz * vz);
        double hspd = Math.sqrt(vx * vx + vz * vz);
        float bodyYaw = Mth.wrapDegrees(CarrierSteer.toBodyYaw(p.yaw));
        float course = Mth.wrapDegrees(Float.isFinite(p.course) ? p.course : bodyYaw);

        String tag = "-";
        if (p.state == CarrierPlaneState.LAUNCH) tag = "1";
        else if (p.state == CarrierPlaneState.CRUISE && !p.orbitTransit) tag = "2";
        else if (p.state == CarrierPlaneState.ATTACK) tag = "3";
        else if (p.state == CarrierPlaneState.CRUISE && p.orbitTransit) tag = "2";
        else if (p.state == CarrierPlaneState.RETURN
                || p.state == CarrierPlaneState.APPROACH
                || p.state == CarrierPlaneState.RECOVER) tag = "5";

        Frame f = new Frame();
        f.t = r.tick++;
        f.x = p.x;
        f.y = p.y;
        f.z = p.z;
        f.yaw = Mth.wrapDegrees(p.yaw);
        f.pitch = p.pitch;
        f.roll = p.roll;
        f.course = course;
        f.bodyYaw = bodyYaw;
        f.vx = vx;
        f.vy = vy;
        f.vz = vz;
        f.spd = spd;
        f.hspd = hspd;
        f.state = p.state.name();
        f.xferStage = p.xferStage;
        f.orbitTransit = p.orbitTransit;
        f.moveSpeed = p.moveSpeed;
        f.phase = p.phase;
        f.radius = p.radius;
        f.orbitCx = Double.isFinite(p.orbitCx) ? p.orbitCx : Double.NaN;
        f.orbitCz = Double.isFinite(p.orbitCz) ? p.orbitCz : Double.NaN;
        f.xferKind = p.xferKind;
        f.tag = tag;
        r.frames.add(f);
    }

    private static long key(int sessionId, int planeId) {
        return (((long) sessionId) << 32) ^ (planeId & 0xffffffffL);
    }

    private static CarrierSimPlane resolvePlane(CarrierSession session, int wantId) {
        List<CarrierSimPlane> air = new ArrayList<>();
        for (CarrierSimPlane p : session.debugPlanes()) {
            if (p.state != CarrierPlaneState.DECK) air.add(p);
        }
        if (wantId > 0) {
            for (CarrierSimPlane p : session.debugPlanes()) {
                if (p.id == wantId) return p;
            }
            return null;
        }
        if (air.size() == 1) return air.get(0);
        if (air.isEmpty()) {
            CarrierSimPlane best = null;
            for (CarrierSimPlane p : session.debugPlanes()) {
                if (best == null || p.slot < best.slot) best = p;
            }
            return best;
        }
        return null;
    }

    private static String listAirborne(CarrierSession session) {
        StringBuilder sb = new StringBuilder("空中:");
        int n = 0;
        for (CarrierSimPlane p : session.debugPlanes()) {
            if (p.state == CarrierPlaneState.DECK) continue;
            if (n++ > 0) sb.append(',');
            sb.append('#').append(p.id).append('=').append(p.state);
        }
        return n == 0 ? "无空中机" : sb.toString();
    }

}
