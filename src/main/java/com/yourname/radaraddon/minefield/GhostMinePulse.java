package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.network.GhostMineSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;

/**
 * 幽灵雷 SavedData 读写。禁止放进 {@link GhostMineServer}：那是 EventBus tick 类，
 * Forge ModuleClassLoader 硬引用本类会 CNF（jar 里有 class 也会）。
 */
public final class GhostMinePulse {
    private static final int SYNC_RANGE_CHUNKS = 6;

    private GhostMinePulse() {}

    public static void tick(ServerLevel sl) {
        if (sl == null) {
            return;
        }
        GhostMineSavedData data = GhostMineSavedData.get(sl);
        long now = sl.getGameTime();
        if (!data.byId.isEmpty() && (now % 2L) == 0L) {
            pulseLoaded(sl, data, now);
        }
        if ((now % 20L) == 0L) {
            expireOld(data, now);
            syncPlayers(sl, data);
        }
    }

    public static void onLogin(ServerPlayer sp) {
        if (sp == null || !(sp.level() instanceof ServerLevel sl)) {
            return;
        }
        GhostMineSavedData data = GhostMineSavedData.get(sl);
        syncTo(sp, nearby(data, sp.getX(), sp.getZ(), SYNC_RANGE_CHUNKS));
    }

    public static boolean plantGhost(ServerLevel sl, BlockPos pos, GhostMineKind kind, UUID owner) {
        if (sl == null || pos == null || kind == null) {
            return false;
        }
        GhostMineSavedData data = GhostMineSavedData.get(sl);
        if (data.byId.size() >= GhostMineSavedData.MAX) {
            GhostMine oldest = null;
            for (GhostMine x : data.byId.values()) {
                if (oldest == null || x.expireAt < oldest.expireAt) {
                    oldest = x;
                }
            }
            if (oldest != null) {
                data.remove(oldest.id);
            }
        }
        GhostMine m = new GhostMine();
        m.id = data.allocId();
        m.kind = kind;
        m.x = pos.getX() + 0.5;
        m.y = pos.getY();
        m.z = pos.getZ() + 0.5;
        m.yaw = sl.random.nextFloat() * 360.0F;
        m.expireAt = sl.getGameTime() + GhostMineServer.TTL_TICKS;
        m.armedAt = sl.getGameTime() + GhostMineServer.ARM_TICKS;
        m.owner = owner == null ? new UUID(0L, 0L) : owner;
        data.put(m, true);
        sl.sendParticles(ParticleTypes.CLOUD, m.x, m.y + 0.2, m.z, 4, 0.15, 0.05, 0.15, 0.01);
        syncNear(sl, m.x, m.z);
        return true;
    }

    public static final UUID AI_AIR_OWNER = new UUID(0x41494D494E453031L, 0x5241444152414444L);
    public static final int AI_MAX = 40;
    public static final long AI_TTL_TICKS = 20L * 60L * 5L;

    public static boolean plantAiAir(ServerLevel sl, BlockPos pos, GhostMineKind kind) {
        if (sl == null || pos == null || kind == null) {
            return false;
        }
        GhostMineSavedData data = GhostMineSavedData.get(sl);
        GhostMine oldest = null;
        int live = 0;
        for (GhostMine x : data.byId.values()) {
            if (x == null || !AI_AIR_OWNER.equals(x.owner)) {
                continue;
            }
            live++;
            if (oldest == null || x.expireAt < oldest.expireAt) {
                oldest = x;
            }
        }
        if (live >= AI_MAX && oldest != null) {
            data.remove(oldest.id);
        }
        if (data.byId.size() >= GhostMineSavedData.MAX) {
            GhostMine any = null;
            for (GhostMine x : data.byId.values()) {
                if (any == null || x.expireAt < any.expireAt) {
                    any = x;
                }
            }
            if (any != null) {
                data.remove(any.id);
            }
        }
        GhostMine m = new GhostMine();
        m.id = data.allocId();
        m.kind = kind;
        m.x = pos.getX() + 0.5;
        m.y = pos.getY();
        m.z = pos.getZ() + 0.5;
        m.yaw = sl.random.nextFloat() * 360.0F;
        m.expireAt = sl.getGameTime() + AI_TTL_TICKS;
        m.armedAt = sl.getGameTime() + GhostMineServer.ARM_TICKS;
        m.owner = AI_AIR_OWNER;
        data.put(m, true);
        sl.sendParticles(ParticleTypes.CLOUD, m.x, m.y + 0.2, m.z, 4, 0.15, 0.05, 0.15, 0.01);
        syncNear(sl, m.x, m.z);
        // #region agent log
        try {
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
                    "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"M1\",\"location\":\"GhostMinePulse.plantAiAir\",\"message\":\"plant\",\"data\":{\"x\":"
                            + pos.getX() + ",\"z\":" + pos.getZ() + ",\"live\":" + live
                            + "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
        return true;
    }

    public static void tryDetonateNearest(ServerPlayer sp) {
        if (sp == null || !(sp.level() instanceof ServerLevel sl)) {
            return;
        }
        GhostMineSavedData data = GhostMineSavedData.get(sl);
        GhostMine best = null;
        double bestD = 16.0;
        java.util.List<GhostMine> list = nearby(data, sp.getX(), sp.getZ(), 1);
        for (int i = 0; i < list.size(); i++) {
            GhostMine m = list.get(i);
            double d = sp.distanceToSqr(m.x, m.y, m.z);
            if (d < bestD) {
                bestD = d;
                best = m;
            }
        }
        if (best == null) {
            return;
        }
        data.remove(best.id);
        GhostMineBoom.detonate(sl, best);
        syncNear(sl, best.x, best.z);
    }

    private static void pulseLoaded(ServerLevel sl, GhostMineSavedData data, long now) {
        it.unimi.dsi.fastutil.ints.IntArrayList ids = new it.unimi.dsi.fastutil.ints.IntArrayList(data.byId.keySet());
        int n = ids.size();
        if (n <= 0) {
            return;
        }
        it.unimi.dsi.fastutil.ints.IntArrayList boom = new it.unimi.dsi.fastutil.ints.IntArrayList();
        int start = Math.floorMod(data.pulseCursor, n);
        int i = start;
        int checked = 0;
        int seen = 0;
        do {
            GhostMine m = data.byId.get(ids.getInt(i));
            i++;
            if (i >= n) {
                i = 0;
            }
            seen++;
            if (m == null || now < m.armedAt) {
                continue;
            }
            int cx = Mth.floor(m.x) >> 4;
            int cz = Mth.floor(m.z) >> 4;
            if (sl.getChunkSource().getChunkNow(cx, cz) == null) {
                continue;
            }
            checked++;
            if (BreadMineBoom.shouldTripAt(sl, m.x, m.y, m.z, m.kind)) {
                boom.add(m.id);
            }
        } while (seen < n && checked < 192);
        data.pulseCursor = i;
        for (int id : boom) {
            GhostMine m = data.byId.get(id);
            if (m == null) {
                continue;
            }
            data.remove(id);
            GhostMineBoom.detonate(sl, m);
            syncNear(sl, m.x, m.z);
        }
    }

    private static void expireOld(GhostMineSavedData data, long now) {
        it.unimi.dsi.fastutil.ints.IntArrayList dead = new it.unimi.dsi.fastutil.ints.IntArrayList();
        it.unimi.dsi.fastutil.ints.IntArrayList ids = new it.unimi.dsi.fastutil.ints.IntArrayList(data.byId.keySet());
        for (int i = 0; i < ids.size(); i++) {
            GhostMine m = data.byId.get(ids.getInt(i));
            if (m != null && now >= m.expireAt) {
                dead.add(m.id);
            }
        }
        for (int id : dead) {
            data.remove(id);
        }
    }

    private static void syncPlayers(ServerLevel sl, GhostMineSavedData data) {
        for (ServerPlayer p : sl.players()) {
            if (p == null || !p.isAlive()) {
                continue;
            }
            syncTo(p, nearby(data, p.getX(), p.getZ(), SYNC_RANGE_CHUNKS));
        }
    }

    /** Resend nearby players' ghost-mine list after another system removed mines (UR-77 line charge). */
    public static void syncAround(ServerLevel sl, double x, double z) {
        syncNear(sl, x, z);
    }

    private static void syncNear(ServerLevel sl, double x, double z) {
        GhostMineSavedData data = GhostMineSavedData.get(sl);
        java.util.List<GhostMine> list = nearby(data, x, z, SYNC_RANGE_CHUNKS);
        for (ServerPlayer p : sl.players()) {
            if (p == null) {
                continue;
            }
            if (Math.abs(p.getX() - x) > 112.0 || Math.abs(p.getZ() - z) > 112.0) {
                continue;
            }
            syncTo(p, list);
        }
    }

    private static void syncTo(ServerPlayer p, java.util.List<GhostMine> mines) {
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p), new GhostMineSyncPacket(mines));
    }

    private static java.util.List<GhostMine> nearby(GhostMineSavedData data, double x, double z, int chunkR) {
        java.util.ArrayList<GhostMine> out = new java.util.ArrayList<>();
        int cx = Mth.floor(x) >> 4;
        int cz = Mth.floor(z) >> 4;
        for (int dx = -chunkR; dx <= chunkR; dx++) {
            for (int dz = -chunkR; dz <= chunkR; dz++) {
                it.unimi.dsi.fastutil.ints.IntArrayList ids =
                        data.byChunk.get(net.minecraft.world.level.ChunkPos.asLong(cx + dx, cz + dz));
                if (ids == null) {
                    continue;
                }
                for (int i = 0; i < ids.size(); i++) {
                    GhostMine m = data.byId.get(ids.getInt(i));
                    if (m != null) {
                        out.add(m);
                    }
                    if (out.size() >= GhostMineSyncPacket.MAX) {
                        return out;
                    }
                }
            }
        }
        return out;
    }
}
