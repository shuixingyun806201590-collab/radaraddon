package com.yourname.radaraddon.carrier;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 幽灵机雷达接触点：三套雷达共用。id 高位标记避免与 VS shipId 冲突。
 * 判为「小型目标」；同舰友好过滤由雷达侧用 hostShipId 完成。
 */
public final class GhostAircraftRegistry {

    /** id = 0x4C47000000000000 | (sessionId<<16) | planeId */
    public static final long ID_PREFIX = 0x4C47_0000_0000_0000L;

    public record Contact(
            long id,
            int sessionId,
            int planeId,
            long hostShipId,
            ResourceLocation dim,
            ResourceLocation modelId,
            Vec3 pos,
            Vec3 vel,
            float yaw,
            byte state
    ) {
        public double dx() { return 8.0; }
        public double dy() { return 3.0; }
        public double dz() { return 10.0; }
        public double volume() { return dx() * dy() * dz(); }
        public double maxDim() { return 10.0; }
    }

    private static final Map<Long, Contact> BY_ID = new ConcurrentHashMap<>();

    private GhostAircraftRegistry() {}

    public static boolean isGhostId(long id) {
        return (id & 0xFFFF_0000_0000_0000L) == ID_PREFIX;
    }

    public static long makeId(int sessionId, int planeId) {
        return ID_PREFIX | (((long) (sessionId & 0xFFFF)) << 16) | (planeId & 0xFFFF);
    }

    public static Optional<Contact> get(long id) {
        return Optional.ofNullable(BY_ID.get(id));
    }

    public static Optional<Contact> get(ServerLevel level, long id) {
        Contact c = BY_ID.get(id);
        if (c == null) return Optional.empty();
        if (!c.dim().equals(level.dimension().location())) return Optional.empty();
        return Optional.of(c);
    }

    public static List<Contact> inRange(ServerLevel level, Vec3 origin, double radius) {
        ResourceLocation dim = level.dimension().location();
        double r2 = radius * radius;
        List<Contact> out = new ArrayList<>();
        for (Contact c : BY_ID.values()) {
            if (!c.dim().equals(dim)) continue;
            if (c.pos().distanceToSqr(origin) <= r2) out.add(c);
        }
        return out;
    }

    public static void rebuildFromSessions(Collection<CarrierSession> sessions, MinecraftServer server) {
        BY_ID.clear();
        if (sessions == null) return;
        for (CarrierSession s : sessions) {
            if (!s.isActive()) continue;
            s.publishRadarContacts(BY_ID);
        }
    }

    public static Collection<Contact> all() {
        return BY_ID.values();
    }
}
