package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * PL-010 活动库蓝图文件：{@code <world>/radaraddon/event_vehicles/<uuid>.vschem}，内容就是 VMod
 * {@code ShipSchematic.writeSchematicToBuffer} 的字节（与 VMod 工具枪客户端 VMod-Schematics/*.vschem 同格式，可互拷）。
 * 只在服务端读写，不发客户端；单文件 ≤ {@link EventVehRules#MAX_FILE_BYTES}。顶层类。
 */
public final class EventVehLibrary {

    private EventVehLibrary() {}

    public static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("radaraddon").resolve("event_vehicles");
    }

    private static Path file(MinecraftServer server, UUID id) {
        String s = id == null ? "" : id.toString();
        if (!EventVehRules.safeFileId(s)) return null;
        return dir(server).resolve(s + ".vschem");
    }

    static Path staged(MinecraftServer server, UUID id, boolean pending) {
        Path path = file(server, id);
        if (path == null) throw new IllegalArgumentException("Invalid blueprint id");
        return path.getParent().resolve(pending ? "pending" : "approved").resolve(path.getFileName());
    }

    /** @return null 成功，否则原因 */
    public static String write(MinecraftServer server, UUID id, byte[] data) {
        return write(file(server, id), data);
    }

    static String write(Path f, byte[] data) {
        if (f == null || data == null || data.length == 0) return "内部错误：非法 id 或空蓝图";
        if (data.length > EventVehRules.MAX_FILE_BYTES) {
            return "蓝图过大（" + (data.length / 1024 / 1024) + " MiB > " + (EventVehRules.MAX_FILE_BYTES / 1024 / 1024) + " MiB）";
        }
        try {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.write(tmp, data);
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return null;
        } catch (IOException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] write blueprint {} failed", f, e);
            return "写蓝图文件失败：" + e.getClass().getSimpleName();
        }
    }

    /** 读不到/过大返回 null（日志写原因）。 */
    public static byte[] read(MinecraftServer server, UUID id) {
        return read(file(server, id));
    }

    static byte[] read(Path f) {
        if (f == null || !Files.isRegularFile(f, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null;
        try {
            long size = Files.size(f);
            if (size <= 0L || size > EventVehRules.MAX_FILE_BYTES) {
                RadarAddonMod.LOGGER.warn("[EventVeh] blueprint {} bad size on disk: {} bytes", f, size);
                return null;
            }
            return Files.readAllBytes(f);
        } catch (IOException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] read blueprint {} failed", f, e);
            return null;
        }
    }

    public static void delete(MinecraftServer server, UUID id) {
        delete(file(server, id));
    }

    static void delete(Path f) {
        if (f == null) return;
        try {
            Files.deleteIfExists(f);
        } catch (IOException e) {
            RadarAddonMod.LOGGER.warn("[EventVeh] delete blueprint {} failed", f, e);
        }
    }
}
