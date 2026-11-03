package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PL-010 活动库蓝图文件：{@code <world>/radaraddon/event_vehicles/<uuid>.nbt}（GZip NBT）。
 * 只在服务端读写，不进物品 NBT、不发客户端；单文件 ≤ {@link EventVehRules#MAX_FILE_BYTES}。
 * 顶层类。
 */
public final class EventVehLibrary {

    private static final int CACHE = 2;
    /** 访问序 LRU；手动裁剪，不用匿名内部类（本项目顶层类约束）。 */
    private static final Map<UUID, AircraftBlueprint> CACHE_MAP = new LinkedHashMap<>(4, 0.75f, true);

    private static void cachePut(UUID id, AircraftBlueprint bp) {
        CACHE_MAP.put(id, bp);
        while (CACHE_MAP.size() > CACHE) {
            UUID eldest = CACHE_MAP.keySet().iterator().next();
            CACHE_MAP.remove(eldest);
        }
    }

    private EventVehLibrary() {}

    public static Path dir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("radaraddon").resolve("event_vehicles");
    }

    private static Path file(MinecraftServer server, UUID id) {
        String s = id == null ? "" : id.toString();
        if (!EventVehRules.safeFileId(s)) return null;
        return dir(server).resolve(s + ".nbt");
    }

    /** @return null 成功，否则原因 */
    public static String write(MinecraftServer server, UUID id, AircraftBlueprint bp) {
        Path f = file(server, id);
        if (f == null || bp == null) return "内部错误：非法 id";
        try {
            CompoundTag tag = bp.save();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(tag, bytes);
            if (bytes.size() > EventVehRules.MAX_FILE_BYTES) {
                return "蓝图过大（" + (bytes.size() / 1024 / 1024) + " MiB > "
                        + (EventVehRules.MAX_FILE_BYTES / 1024 / 1024) + " MiB）";
            }
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.write(tmp, bytes.toByteArray());
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            synchronized (CACHE_MAP) { CACHE_MAP.remove(id); }
            return null;
        } catch (IOException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] write blueprint {} failed", id, e);
            return "写蓝图文件失败：" + e.getClass().getSimpleName();
        }
    }

    /** 读不到/过大/损坏返回 null（日志写原因）。返回的是缓存对象：调用方要先深拷贝再改。 */
    public static AircraftBlueprint read(MinecraftServer server, UUID id) {
        synchronized (CACHE_MAP) {
            AircraftBlueprint c = CACHE_MAP.get(id);
            if (c != null) return c;
        }
        Path f = file(server, id);
        if (f == null || !Files.isRegularFile(f)) return null;
        try {
            long size = Files.size(f);
            if (size > EventVehRules.MAX_FILE_BYTES) {
                RadarAddonMod.LOGGER.warn("[EventVeh] blueprint {} too large on disk: {} bytes", id, size);
                return null;
            }
            CompoundTag tag;
            try (InputStream in = Files.newInputStream(f)) {
                tag = NbtIo.readCompressed(in);
            }
            AircraftBlueprint bp = AircraftBlueprint.load(tag);
            if (bp != null) {
                synchronized (CACHE_MAP) { cachePut(id, bp); }
            }
            return bp;
        } catch (IOException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] read blueprint {} failed", id, e);
            return null;
        }
    }

    public static void delete(MinecraftServer server, UUID id) {
        Path f = file(server, id);
        synchronized (CACHE_MAP) { CACHE_MAP.remove(id); }
        if (f == null) return;
        try {
            Files.deleteIfExists(f);
        } catch (IOException e) {
            RadarAddonMod.LOGGER.warn("[EventVeh] delete blueprint {} failed", id, e);
        }
    }

    public static void clearCache() {
        synchronized (CACHE_MAP) { CACHE_MAP.clear(); }
    }
}
