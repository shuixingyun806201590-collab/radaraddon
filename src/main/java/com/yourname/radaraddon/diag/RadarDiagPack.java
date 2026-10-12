package com.yourname.radaraddon.diag;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.RadarDiagChunkPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 后台打 zip，服务端 tick 上每拍只发几块。 */
public final class RadarDiagPack {

    private static final int CHUNK = 16 * 1024;
    private static final int PER_TICK = 4;
    private static final long ZIP_LIMIT = 8L * 1024L * 1024L;
    private static final AtomicBoolean WANT = new AtomicBoolean();
    private static final Object LOCK = new Object();
    private static final ArrayDeque<Job> OUT = new ArrayDeque<>();
    private static volatile boolean building;
    private static volatile UUID target;
    private static volatile boolean toPlayer;
    private static volatile MinecraftServer server;

    private RadarDiagPack() {}

    public static void request(ServerPlayer player, MinecraftServer srv, boolean profile) {
        server = srv;
        toPlayer = player != null;
        target = player == null ? null : player.getUUID();
        if (profile) {
            if (!RadarDiagGate.on()) return;
            RadarDiagWorker.requestProfile();
            return;
        }
        if (!requestBuild()) return;
        RadarDiagWorker.ensure();
        RadarDiagWorker.poke();
    }

    public static boolean requestBuild() {
        if (building) return false;
        WANT.set(true);
        RadarDiagWorker.ensure();
        return true;
    }

    public static boolean wantsBuild() {
        return WANT.get() || building;
    }

    public static boolean takeBuild() {
        return WANT.compareAndSet(true, false);
    }

    private static volatile int queued;

    public static boolean pending() {
        return queued > 0;
    }

    public static void build() {
        building = true;
        try {
            RadarDiagWeapons.writeSummary();
            List<Named> entries = new ArrayList<>();
            entries.add(new Named("README.md", readme().getBytes(StandardCharsets.UTF_8)));
            entries.add(new Named("health-summary.json", RadarDiagHealth.lastSummary.getBytes(StandardCharsets.UTF_8)));
            entries.add(new Named("mods.txt", mods().getBytes(StandardCharsets.UTF_8)));
            entries.add(new Named("latest-tail.txt", tail().getBytes(StandardCharsets.UTF_8)));
            addTree(RadarDiagFiles.debugDir(), "debug", entries);
            addTree(FMLPaths.GAMEDIR.get().resolve("logs").resolve("radaraddon"), "logs", entries);
            MinecraftServer srv = server;
            if (srv != null) {
                try {
                    addTree(srv.getWorldPath(LevelResource.ROOT).resolve("radaraddon").resolve("telemetry"), "telemetry", entries);
                } catch (Throwable ignored) {}
            }
            Path export = RadarDiagFiles.exportDir();
            Files.createDirectories(export);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            List<byte[]> zips = zipSplit(entries);
            StringBuilder paths = new StringBuilder();
            for (int i = 0; i < zips.size(); i++) {
                String name = zips.size() == 1 ? "diag-" + stamp + ".zip" : "diag-" + stamp + "-" + (i + 1) + ".zip";
                Path file = export.resolve(name);
                Files.write(file, zips.get(i));
                if (paths.length() > 0) paths.append(' ');
                paths.append(file.toAbsolutePath());
                if (toPlayer && target != null) {
                    synchronized (LOCK) {
                        OUT.add(new Job(target, name, zips.get(i)));
                        queued = OUT.size();
                    }
                }
            }
            RadarAddonMod.LOGGER.info("[radardiag] export {}", paths);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[radardiag] pack failed: {}", t.toString());
        } finally {
            building = false;
        }
    }

    public static void drain(MinecraftServer srv) {
        if (srv == null) return;
        Job job;
        synchronized (LOCK) {
            job = OUT.peek();
        }
        if (job == null) return;
        ServerPlayer player = srv.getPlayerList().getPlayer(job.player);
        if (player == null) {
            synchronized (LOCK) {
                OUT.poll();
                queued = OUT.size();
            }
            return;
        }
        for (int n = 0; n < PER_TICK; n++) {
            if (job.offset >= job.bytes.length && job.bytes.length > 0) break;
            int len = Math.min(CHUNK, job.bytes.length - job.offset);
            if (job.bytes.length == 0) len = 0;
            byte[] part = new byte[len];
            if (len > 0) System.arraycopy(job.bytes, job.offset, part, 0, len);
            final ServerPlayer who = player;
            ExtNetwork.sendToClient(who,
                    new RadarDiagChunkPacket(job.session, job.index, job.parts, job.name, part));
            job.offset += len;
            job.index++;
            if (job.index >= job.parts) {
                synchronized (LOCK) {
                    OUT.poll();
                    queued = OUT.size();
                    job = OUT.peek();
                }
                if (job == null) return;
                player = srv.getPlayerList().getPlayer(job.player);
                if (player == null) {
                    synchronized (LOCK) {
                        OUT.poll();
                        queued = OUT.size();
                    }
                    return;
                }
            }
        }
    }

    private static List<byte[]> zipSplit(List<Named> entries) throws Exception {
        List<byte[]> out = new ArrayList<>();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(bos);
        long size = 0;
        for (Named e : entries) {
            byte[] data = e.bytes == null ? new byte[0] : e.bytes;
            if (size > 0 && size + data.length > ZIP_LIMIT) {
                zip.close();
                out.add(bos.toByteArray());
                bos = new ByteArrayOutputStream();
                zip = new ZipOutputStream(bos);
                size = 0;
            }
            zip.putNextEntry(new ZipEntry(e.name));
            zip.write(data);
            zip.closeEntry();
            size += data.length + e.name.length();
        }
        zip.close();
        out.add(bos.toByteArray());
        return out;
    }

    private static void addTree(Path root, String prefix, List<Named> entries) {
        if (root == null || !Files.isDirectory(root)) return;
        try (var walk = Files.walk(root, 2)) {
            walk.filter(Files::isRegularFile).forEach(p -> {
                String rel = prefix + "/" + root.relativize(p).toString().replace('\\', '/');
                if (rel.endsWith(".zip")) return;
                try {
                    entries.add(new Named(rel, Files.readAllBytes(p)));
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }

    private static String readme() {
        return "雷达诊断包\n"
                + "health.jsonl / health-summary.json：TPS、MSPT 最小/中位/95分位/最大、CPU、堆、GC、磁盘。字段对齐 Spark 健康报告。\n"
                + "s5/s10/m1/m5 是 5秒、10秒、1分钟、5分钟窗口。slow.t 是游戏 tick，slow.ms 是这一拍的耗时。\n"
                + "weapons-summary.json：每种武器的发射、命中、击毁、命中率，按发射数从高到低。\n"
                + "engagements.jsonl：每一发导弹或爆炸一行。机枪和穿甲按秒合并，n 是这一秒的全部次数。kind=kill 是一张击毁卡。\n"
                + "debug/agent.jsonl：模组 WARN/ERROR，以及打开 DEBUG 时的调试行。\n"
                + "logs：反导、火控、弹药架等已经打开的诊断。telemetry：世界遥测。\n"
                + "mods.txt：mod 列表。latest-tail.txt：latest.log 里和本模组、Mixin、Exception 有关的行。\n"
                + "profile.txt：只有执行过 /radardiag profile 才有，约 20 秒的服务端线程调用栈。\n"
                + "诊断记录默认关。开关在 /vsphys gui 的开关页，重启后回到关。\n";
    }

    private static String mods() {
        StringBuilder sb = new StringBuilder();
        try {
            ModList.get().getMods().forEach(mod -> sb.append(mod.getModId()).append('\t')
                    .append(mod.getVersion()).append('\n'));
        } catch (Throwable t) {
            sb.append("modlist failed\n");
        }
        return sb.toString();
    }

    private static String tail() {
        Path log = FMLPaths.GAMEDIR.get().resolve("logs").resolve("latest.log");
        if (!Files.isRegularFile(log)) return "";
        try (var ch = Files.newByteChannel(log)) {
            long size = ch.size();
            int take = (int) Math.min(262144, size);
            ch.position(size - take);
            byte[] buf = new byte[take];
            ch.read(ByteBuffer.wrap(buf));
            String text = new String(buf, StandardCharsets.UTF_8);
            String[] lines = text.split("\n");
            StringBuilder sb = new StringBuilder();
            int kept = 0;
            for (String line : lines) {
                String l = line.toLowerCase(Locale.ROOT);
                if (!(l.contains("radaraddon") || line.contains("Mixin") || line.contains("Exception")
                        || line.contains("ERROR"))) {
                    continue;
                }
                sb.append(line).append('\n');
                if (++kept >= 400) break;
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static final class Named {
        final String name;
        final byte[] bytes;

        Named(String name, byte[] bytes) {
            this.name = name;
            this.bytes = bytes;
        }
    }

    private static final class Job {
        final int session = SESSION.incrementAndGet();
        final UUID player;
        final String name;
        final byte[] bytes;
        final int parts;
        int offset;
        int index;

        Job(UUID player, String name, byte[] bytes) {
            this.player = player;
            this.name = name;
            this.bytes = bytes == null ? new byte[0] : bytes;
            int n = this.bytes.length == 0 ? 1 : (this.bytes.length + CHUNK - 1) / CHUNK;
            this.parts = n;
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger SESSION = new java.util.concurrent.atomic.AtomicInteger();
}
