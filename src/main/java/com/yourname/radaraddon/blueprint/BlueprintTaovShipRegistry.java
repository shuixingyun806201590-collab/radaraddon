package com.yourname.radaraddon.blueprint;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * TAOV 0.7.2 船只注册随蓝图出入库迁到新 VS 船 ID。
 * <p>
 * 0.7.2 玩家「注册船只」主存储是 {@code TaovTeamShipsStorage}（注册标签），
 * 不是 0.6.x 的港口停泊 {@code TaovShipInfoStorage}。两边都迁；没有 TAOV 时静默跳过。
 */
public final class BlueprintTaovShipRegistry {

    private static final String INFO_STORAGE = "com.verr1.taov.foundation.data.TaovShipInfoStorage";
    private static final String INFO_DATA = "com.verr1.taov.foundation.data.TaovShipInfoData";
    private static final String HELM_STORAGE = "com.verr1.taov.foundation.data.TaovShipHelmPropertiesStorage";
    private static final String HELM_DATA = "com.verr1.taov.foundation.data.TaovShipHelmPropertiesData";
    private static final String TEAM_STORAGE = "com.verr1.taov.foundation.data.TaovTeamShipsStorage";
    private static final String TEAM_DATA = "com.verr1.taov.foundation.data.TaovTeamShipsData";
    private static final String DOCK_STORAGE = "com.verr1.taov.foundation.data.TaovTeamShipdockStorage";
    private static final String FLEET_STORAGE = "com.verr1.taov.foundation.data.islands.fleets.TaovFleetStorage";

    private BlueprintTaovShipRegistry() {}

    public static CompoundTag capture(ServerLevel level, long shipId) {
        if (level == null || shipId <= 0) return null;
        CompoundTag out = new CompoundTag();
        out.putLong("oldId", shipId);
        CompoundTag info = readSerialized(level, INFO_STORAGE, shipId);
        CompoundTag helm = readSerialized(level, HELM_STORAGE, shipId);
        CompoundTag team = readSerialized(level, TEAM_STORAGE, shipId);
        MinecraftServer server = level.getServer();
        if (server != null) {
            for (ServerLevel other : server.getAllLevels()) {
                if (other == null || other == level) continue;
                if (info == null) info = readSerialized(other, INFO_STORAGE, shipId);
                if (helm == null) helm = readSerialized(other, HELM_STORAGE, shipId);
                if (team == null) team = readSerialized(other, TEAM_STORAGE, shipId);
            }
        }
        if (info != null && !info.isEmpty()) out.put("info", info);
        if (helm != null && !helm.isEmpty()) out.put("helm", helm);
        if (team != null && !team.isEmpty()) out.put("team", team);
        if (out.size() <= 1) {
            System.out.println("[TaovShipRegistry] capture #" + shipId + " empty (not registered)");
            return null;
        }
        System.out.println("[TaovShipRegistry] capture #" + shipId
                + " team=" + out.contains("team")
                + " helm=" + out.contains("helm")
                + " info=" + out.contains("info"));
        return out;
    }

    public static void restore(ServerLevel level, long newShipId, CompoundTag blob) {
        if (level == null || newShipId <= 0 || blob == null || blob.isEmpty()) return;
        long oldId = blob.contains("oldId") ? blob.getLong("oldId") : 0L;
        boolean team = blob.contains("team");
        boolean helm = blob.contains("helm");
        boolean info = blob.contains("info");
        int worlds = 0;
        for (ServerLevel dest : allLevels(level)) {
            worlds++;
            if (info) {
                writeSerialized(dest, INFO_STORAGE, INFO_DATA, newShipId, blob.getCompound("info"));
            }
            if (helm) {
                writeSerialized(dest, HELM_STORAGE, HELM_DATA, newShipId, blob.getCompound("helm"));
            }
            if (team) {
                writeTeamShips(dest, newShipId, blob.getCompound("team"));
            }
            if (oldId > 0 && oldId != newShipId) {
                remapShipIdLists(dest, oldId, newShipId);
            }
        }
        System.out.println("[TaovShipRegistry] restore #" + newShipId
                + " team=" + team + " helm=" + helm + " info=" + info
                + " worlds=" + worlds);
    }

    /**
     * 旧蓝图没抓到 {@code TaovTeamShipsStorage} 时：若旧船 ID 还留在 TAOV 表里，迁到新 ID。
     */
    public static void migrateIfPresent(ServerLevel level, long oldShipId, long newShipId) {
        if (level == null || oldShipId <= 0 || newShipId <= 0 || oldShipId == newShipId) return;
        CompoundTag leftoverTeam = firstSerialized(level, TEAM_STORAGE, oldShipId);
        CompoundTag leftoverInfo = firstSerialized(level, INFO_STORAGE, oldShipId);
        CompoundTag leftoverHelm = firstSerialized(level, HELM_STORAGE, oldShipId);
        for (ServerLevel dest : allLevels(level)) {
            if (readSerialized(dest, TEAM_STORAGE, newShipId) == null && leftoverTeam != null) {
                writeTeamShips(dest, newShipId, leftoverTeam);
            }
            if (readSerialized(dest, INFO_STORAGE, newShipId) == null && leftoverInfo != null) {
                writeSerialized(dest, INFO_STORAGE, INFO_DATA, newShipId, leftoverInfo);
            }
            if (readSerialized(dest, HELM_STORAGE, newShipId) == null && leftoverHelm != null) {
                writeSerialized(dest, HELM_STORAGE, HELM_DATA, newShipId, leftoverHelm);
            }
            remapShipIdLists(dest, oldShipId, newShipId);
        }
        remove(level, oldShipId);
    }

    public static void remove(ServerLevel level, long shipId) {
        if (level == null || shipId <= 0) return;
        MinecraftServer server = level.getServer();
        if (server == null) {
            removeOne(level, INFO_STORAGE, shipId);
            removeOne(level, HELM_STORAGE, shipId);
            removeOne(level, TEAM_STORAGE, shipId);
            return;
        }
        for (ServerLevel l : server.getAllLevels()) {
            removeOne(l, INFO_STORAGE, shipId);
            removeOne(l, HELM_STORAGE, shipId);
            removeOne(l, TEAM_STORAGE, shipId);
        }
    }

    /** TAOV 注册过的船（0.7.2 团队注册表 或 旧港口停泊）：24h 无人认领回收应跳过。 */
    public static boolean isHarborRegistered(MinecraftServer server, long shipId) {
        if (server == null || shipId <= 0) return false;
        for (ServerLevel l : server.getAllLevels()) {
            if (contains(l, TEAM_STORAGE, shipId) || contains(l, INFO_STORAGE, shipId)) return true;
        }
        return false;
    }

    /** VS 船坞维 / 主世界 SavedData 是分开的；敌我识别读 BE 所在维，必须各维都写。 */
    private static Iterable<ServerLevel> allLevels(ServerLevel level) {
        if (level == null) return List.of();
        MinecraftServer server = level.getServer();
        if (server != null) return server.getAllLevels();
        return List.of(level);
    }

    private static CompoundTag firstSerialized(ServerLevel level, String storageClz, long shipId) {
        for (ServerLevel dest : allLevels(level)) {
            CompoundTag t = readSerialized(dest, storageClz, shipId);
            if (t != null && !t.isEmpty()) return t;
        }
        return null;
    }

    private static CompoundTag readSerialized(ServerLevel level, String storageClz, long shipId) {
        try {
            Object storage = storageGet(level, storageClz);
            if (storage == null) return null;
            Object data = storage.getClass().getMethod("get", long.class).invoke(storage, shipId);
            if (data == null) return null;
            Object nbt = data.getClass().getMethod("serialize").invoke(data);
            return nbt instanceof CompoundTag t && !t.isEmpty() ? t.copy() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void writeSerialized(ServerLevel level, String storageClz, String dataClz,
                                        long shipId, CompoundTag tag) {
        if (level == null || tag == null || tag.isEmpty()) return;
        try {
            Object storage = storageGet(level, storageClz);
            if (storage == null) return;
            Class<?> dataType = Class.forName(dataClz);
            Method deser = dataType.getMethod("deserialize", CompoundTag.class);
            Object data = deser.invoke(null, tag.copy());
            if (data == null) return;
            storage.getClass().getMethod("put", long.class, dataType).invoke(storage, shipId, data);
        } catch (Throwable t) {
            System.err.println("[TaovShipRegistry] restore skipped: " + t.getMessage());
        }
    }

    private static void writeTeamShips(ServerLevel level, long newShipId, CompoundTag tag) {
        if (level == null || tag == null || tag.isEmpty()) return;
        try {
            Object storage = storageGet(level, TEAM_STORAGE);
            if (storage == null) return;
            Class<?> dataType = Class.forName(TEAM_DATA);
            Object data = dataType.getMethod("deserialize", CompoundTag.class).invoke(null, tag.copy());
            if (data == null) return;
            setLongField(data, "shipId", newShipId);
            storage.getClass().getMethod("put", long.class, dataType).invoke(storage, newShipId, data);
        } catch (Throwable t) {
            System.err.println("[TaovShipRegistry] team restore skipped: " + t.getMessage());
        }
    }

    private static void remapShipIdLists(ServerLevel level, long oldId, long newId) {
        remapListField(level, DOCK_STORAGE, "deployedShipId", oldId, newId);
        remapListField(level, FLEET_STORAGE, "deployedShipIds", oldId, newId);
    }

    @SuppressWarnings("unchecked")
    private static void remapListField(ServerLevel level, String storageClz, String field, long oldId, long newId) {
        try {
            Object storage = storageGet(level, storageClz);
            if (storage == null) return;
            Object map = storage.getClass().getMethod("getMap").invoke(storage);
            Collection<?> values;
            if (map instanceof Map<?, ?> m) {
                values = m.values();
            } else {
                Method valuesM = map.getClass().getMethod("values");
                Object raw = valuesM.invoke(map);
                if (!(raw instanceof Collection<?> c)) return;
                values = c;
            }
            boolean dirty = false;
            for (Object row : values) {
                if (row == null) continue;
                Field f = findField(row.getClass(), field);
                if (f == null) continue;
                f.setAccessible(true);
                Object list = f.get(row);
                if (!(list instanceof List<?> rawList)) continue;
                List<Object> ids = (List<Object>) rawList;
                boolean hit = false;
                for (int i = 0; i < ids.size(); i++) {
                    Object v = ids.get(i);
                    long id = v instanceof Number n ? n.longValue() : Long.MIN_VALUE;
                    if (id == oldId) {
                        ids.set(i, newId);
                        hit = true;
                    }
                }
                if (hit) {
                    dirty = true;
                    try {
                        row.getClass().getMethod("setDirty").invoke(row);
                    } catch (Throwable ignored) {}
                }
            }
            if (dirty) {
                try {
                    storage.getClass().getMethod("setDirty").invoke(storage);
                } catch (Throwable ignored) {
                    try {
                        storage.getClass().getMethod("m_77762_").invoke(storage);
                    } catch (Throwable ignored2) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void removeOne(ServerLevel level, String storageClz, long shipId) {
        try {
            Object storage = storageGet(level, storageClz);
            if (storage == null) return;
            storage.getClass().getMethod("remove", long.class).invoke(storage, shipId);
        } catch (Throwable ignored) {}
    }

    private static boolean contains(ServerLevel level, String storageClz, long shipId) {
        try {
            Object storage = storageGet(level, storageClz);
            if (storage == null) return false;
            Object r = storage.getClass().getMethod("contains", long.class).invoke(storage, shipId);
            return r instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object storageGet(ServerLevel level, String storageClz) throws Exception {
        if (level == null) return null;
        Class<?> clz = Class.forName(storageClz);
        return clz.getMethod("get", ServerLevel.class).invoke(null, level);
    }

    private static void setLongField(Object obj, String name, long value) {
        try {
            Field f = findField(obj.getClass(), name);
            if (f == null) return;
            f.setAccessible(true);
            f.set(obj, value);
        } catch (Throwable ignored) {}
    }

    private static Field findField(Class<?> clz, String name) {
        Class<?> c = clz;
        while (c != null && c != Object.class) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }
}
