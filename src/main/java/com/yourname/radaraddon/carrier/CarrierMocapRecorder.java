package com.yourname.radaraddon.carrier;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 单人 mocap：骑 IA/WW 录完整任务（起飞→盘旋→空袭→盘旋→降落）。
 * 每 tick 记世界坐标、yaw/pitch/roll（优先读 VehicleEntity.roll）、速度。
 * 阶段用 /carrier rec tag 标注，投弹用 /carrier rec mark。
 */
public final class CarrierMocapRecorder {

    private static final CarrierMocapRecorder INSTANCE = new CarrierMocapRecorder();

    public static CarrierMocapRecorder get() {
        return INSTANCE;
    }

    private boolean active;
    private UUID riderId;
    private String riderName = "";
    private double targetX, targetY, targetZ;
    private int tick;
    private boolean releaseMarked;
    private String pendingTag = "";
    private final List<Frame> frames = new ArrayList<>();
    private final List<String> tagLog = new ArrayList<>();
    private Path lastFile;
    private int rollOkCount;
    private int rollZeroCount;

    private CarrierMocapRecorder() {}

    public boolean isActive() {
        return active;
    }

    public Path lastFile() {
        return lastFile;
    }

    public String start(ServerPlayer player, Vec3 target) {
        if (active) {
            return "§e[Mocap] 已在录制，先 /carrier rec stop";
        }
        frames.clear();
        tagLog.clear();
        active = true;
        riderId = player.getUUID();
        riderName = player.getGameProfile().getName();
        targetX = target.x;
        targetY = target.y;
        targetZ = target.z;
        tick = 0;
        releaseMarked = false;
        pendingTag = "start";
        lastFile = null;
        rollOkCount = 0;
        rollZeroCount = 0;
        return String.format(Locale.ROOT,
                "§a[Mocap] 全程录制开始 · 空袭目标 (%.1f, %.1f, %.1f)\n" +
                        "§7建议顺序飞：起飞 → 盘旋 → 空袭 → 盘旋 → 降落\n" +
                        "§7快捷键 F 投弹 / V 阶段：仅在本指令开始录制后生效（stop 后自动关闭）\n" +
                        "§7或命令：/carrier rec tag takeoff|orbit|strike|orbit2|land · /carrier rec mark · stop\n" +
                        "§7滚转优先读 IA VehicleEntity.getRoll()/roll 字段",
                targetX, targetY, targetZ);
    }

    public String markRelease() {
        if (!active) return "§c[Mocap] 未在录制";
        releaseMarked = true;
        return "§a[Mocap] 已标记下一帧为投弹 (release=1)";
    }

    public String tag(String name) {
        if (!active) return "§c[Mocap] 未在录制";
        if (name == null || name.isBlank()) return "§c[Mocap] 标签为空";
        String clean = name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "");
        if (clean.isEmpty()) return "§c[Mocap] 标签无效";
        pendingTag = clean;
        tagLog.add(tick + ":" + clean);
        return "§a[Mocap] 标签 @" + tick + " → " + clean + "（写入下一帧起）";
    }

    /** 快捷键：在 takeoff→orbit→strike→orbit2→land 间循环 */
    public String cycleTag() {
        if (!active) return "§c[Mocap] 未在录制 · 先 /carrier rec start";
        String[] cycle = com.yourname.radaraddon.network.CarrierMocapActionPacket.cycleTags();
        int idx = 0;
        for (int i = 0; i < cycle.length; i++) {
            if (cycle[i].equals(pendingTag)) {
                idx = (i + 1) % cycle.length;
                break;
            }
        }
        // 若当前不是标准阶段，从 takeoff 起
        boolean known = false;
        for (String s : cycle) {
            if (s.equals(pendingTag)) { known = true; break; }
        }
        if (!known) idx = 0;
        return tag(cycle[idx]);
    }

    public String status() {
        if (!active) {
            return lastFile != null
                    ? "§7[Mocap] 空闲 · 上次: " + lastFile.getFileName()
                    : "§7[Mocap] 空闲";
        }
        return String.format(Locale.ROOT,
                "§b[Mocap] 录制中 · frames=%d · tick=%d · tag=%s · roll采样非零=%d/%d · target=(%.0f,%.0f,%.0f)",
                frames.size(), tick, pendingTag.isEmpty() ? "-" : pendingTag,
                rollOkCount, rollOkCount + rollZeroCount,
                targetX, targetY, targetZ);
    }

    public void serverTick(Iterable<ServerPlayer> players) {
        if (!active || riderId == null) return;
        ServerPlayer rider = null;
        for (ServerPlayer p : players) {
            if (p.getUUID().equals(riderId)) {
                rider = p;
                break;
            }
        }
        if (rider == null || rider.level().isClientSide) return;

        Entity veh = rider.getVehicle();
        Entity src = veh != null ? veh : rider;
        float yaw = src.getYRot();
        float pitch = src.getXRot();
        float roll = readRoll(src);
        if (Math.abs(roll) > 0.01f) rollOkCount++;
        else rollZeroCount++;

        Vec3 vel = src.getDeltaMovement();
        double spd = Math.sqrt(vel.x * vel.x + vel.y * vel.y + vel.z * vel.z);
        double hspd = Math.sqrt(vel.x * vel.x + vel.z * vel.z);

        String type = veh != null
                ? String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(veh.getType()))
                : "player";

        boolean release = releaseMarked;
        releaseMarked = false;
        String tag = pendingTag;
        // 标签只打在切换那一帧，避免整段重复；下一帧清空（阶段名仍可从 tagLog 重建）
        pendingTag = "";

        frames.add(new Frame(
                tick,
                src.getX(), src.getY(), src.getZ(),
                yaw, pitch, roll,
                vel.x, vel.y, vel.z, spd, hspd,
                type,
                veh != null,
                release,
                tag
        ));
        tick++;
    }

    public String stop() {
        if (!active) return "§e[Mocap] 没有进行中的录制";
        active = false;
        if (frames.isEmpty()) {
            return "§c[Mocap] 停止：0 帧（是否上了飞机？）";
        }
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve("carrier_mocap");
            Files.createDirectories(dir);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            Path file = dir.resolve("mission_" + stamp + ".jsonl");
            writeJsonl(file);
            lastFile = file;
            Frame first = frames.get(0);
            Frame last = frames.get(frames.size() - 1);
            Frame nearest = nearestToTarget();
            int releaseIdx = -1;
            for (int i = 0; i < frames.size(); i++) {
                if (frames.get(i).release) {
                    releaseIdx = i;
                    break;
                }
            }
            double maxAbsRoll = 0;
            for (Frame f : frames) maxAbsRoll = Math.max(maxAbsRoll, Math.abs(f.roll));
            String msg = String.format(Locale.ROOT,
                    "§a[Mocap] 已保存 %d 帧 (~%.1fs)\n§f%s\n" +
                            "§7起点 (%.1f,%.1f,%.1f) → 终点 (%.1f,%.1f,%.1f)\n" +
                            "§7距空袭目标最近 tick=%d 距=%.1f · |roll|max=%.1f° · 非零roll帧=%d\n" +
                            "§7标签: %s%s",
                    frames.size(), frames.size() / 20.0,
                    file.toAbsolutePath(),
                    first.x, first.y, first.z,
                    last.x, last.y, last.z,
                    nearest.t,
                    Math.sqrt(distSqToTarget(nearest)),
                    maxAbsRoll,
                    rollOkCount,
                    tagLog.isEmpty() ? "(无)" : String.join(", ", tagLog),
                    releaseIdx >= 0 ? "\n§7投弹 tick=" + releaseIdx : "\n§e未 mark 投弹"
            );
            frames.clear();
            tagLog.clear();
            return msg;
        } catch (IOException e) {
            frames.clear();
            tagLog.clear();
            return "§c[Mocap] 写文件失败: " + e.getMessage();
        }
    }

    private void writeJsonl(Path file) throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write(String.format(Locale.ROOT,
                    "# carrier_mocap v2 rider=%s target=%.6f,%.6f,%.6f frames=%d tags=%s note=full_mission_world_xyz",
                    riderName, targetX, targetY, targetZ, frames.size(),
                    tagLog.isEmpty() ? "-" : String.join(";", tagLog)));
            w.newLine();
            w.write("# t\tx\ty\tz\tyaw\tpitch\troll\tvx\tvy\tvz\tspd\thspd\trelX\trelY\trelZ\tonVehicle\trelease\ttag\ttype");
            w.newLine();
            for (Frame f : frames) {
                double rx = f.x - targetX;
                double ry = f.y - targetY;
                double rz = f.z - targetZ;
                w.write(String.format(Locale.ROOT,
                        "%d\t%.6f\t%.6f\t%.6f\t%.4f\t%.4f\t%.4f\t%.6f\t%.6f\t%.6f\t%.6f\t%.6f\t%.6f\t%.6f\t%.6f\t%d\t%d\t%s\t%s",
                        f.t, f.x, f.y, f.z, f.yaw, f.pitch, f.roll,
                        f.vx, f.vy, f.vz, f.spd, f.hspd, rx, ry, rz,
                        f.onVehicle ? 1 : 0, f.release ? 1 : 0,
                        f.tag.isEmpty() ? "-" : f.tag, f.type));
                w.newLine();
            }
        }
    }

    private Frame nearestToTarget() {
        Frame best = frames.get(0);
        double bestD = distSqToTarget(best);
        for (Frame f : frames) {
            double d = distSqToTarget(f);
            if (d < bestD) {
                bestD = d;
                best = f;
            }
        }
        return best;
    }

    private double distSqToTarget(Frame f) {
        double dx = f.x - targetX;
        double dy = f.y - targetY;
        double dz = f.z - targetZ;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * IA {@code VehicleEntity} 有 {@code roll} 字段与 {@code getRoll()}。
     * 沿继承链反射查找，避免 WW 子类包名变化。
     */
    private static float readRoll(Entity e) {
        Class<?> c = e.getClass();
        while (c != null && c != Object.class) {
            try {
                Method m = c.getMethod("getRoll");
                Object v = m.invoke(e);
                if (v instanceof Float f) return f;
                if (v instanceof Double d) return d.floatValue();
            } catch (ReflectiveOperationException ignored) {
            }
            try {
                Method m = c.getMethod("getRoll", float.class);
                Object v = m.invoke(e, 0f);
                if (v instanceof Float f) return f;
                if (v instanceof Double d) return d.floatValue();
            } catch (ReflectiveOperationException ignored) {
            }
            try {
                Field field = c.getDeclaredField("roll");
                field.setAccessible(true);
                Object v = field.get(e);
                if (v instanceof Float f) return f;
                if (v instanceof Double d) return d.floatValue();
            } catch (ReflectiveOperationException ignored) {
            }
            c = c.getSuperclass();
        }
        return 0f;
    }

    private record Frame(
            int t,
            double x, double y, double z,
            float yaw, float pitch, float roll,
            double vx, double vy, double vz, double spd, double hspd,
            String type,
            boolean onVehicle,
            boolean release,
            String tag
    ) {}
}
