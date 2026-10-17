package com.yourname.radaraddon.guidance.aam;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 诱饵云查询：箔条(CHAFF) / 热焰(FLARE) / 合一(BOTH)。
 * 干扰弹已无实体，走 {@link DecoyCloudIndex}。
 */
public final class CountermeasureCloud {

    public static final String NBT_CM_TYPE = "radaraddon_cm_type";
    public static final String NBT_SEDUCED = "radaraddon_cm_uuid";
    public static final String TYPE_FLARE = "FLARE";
    public static final String TYPE_CHAFF = "CHAFF";
    public static final String TYPE_BOTH = "BOTH";

    private CountermeasureCloud() {}

    public static void tagFlare(Entity e) {
        if (e != null) e.getPersistentData().putString(NBT_CM_TYPE, TYPE_FLARE);
    }

    public static void tagChaff(Entity e) {
        if (e != null) e.getPersistentData().putString(NBT_CM_TYPE, TYPE_CHAFF);
    }

    public static void tagBoth(Entity e) {
        if (e != null) e.getPersistentData().putString(NBT_CM_TYPE, TYPE_BOTH);
    }

    public static String typeOf(Entity e) {
        if (e == null) return TYPE_FLARE;
        String t = e.getPersistentData().getString(NBT_CM_TYPE);
        return t == null || t.isEmpty() ? TYPE_FLARE : t;
    }

    public static boolean matchesType(String have, @Nullable String want) {
        if (want == null || want.isEmpty()) return true;
        if (TYPE_BOTH.equals(have)) return true;
        return want.equals(have);
    }

    public static List<CountermeasureDecoy> query(ServerLevel level, Vec3 center, double radius, @Nullable String onlyType) {
        List<CountermeasureDecoy> out = new ArrayList<>();
        if (level == null || center == null) return out;
        for (DecoySim s : DecoyCloudIndex.query(level, center, radius, onlyType)) {
            if (s == null || !s.alive()) continue;
            out.add(new CountermeasureDecoy(s.pos(), s.type(), s.id()));
        }
        return out;
    }

    @Nullable
    public static CountermeasureDecoy nearest(ServerLevel level, Vec3 from, double radius, String type) {
        CountermeasureDecoy best = null;
        double bestD = radius * radius;
        for (CountermeasureDecoy d : query(level, from, radius, type)) {
            double dd = from.distanceToSqr(d.pos());
            if (dd < bestD) {
                bestD = dd;
                best = d;
            }
        }
        return best;
    }

    public static void commit(Entity missile, Entity decoy) {
        if (missile == null || decoy == null) {
            return;
        }
        commit(missile, decoy.getUUID());
    }

    public static void commit(Entity missile, UUID decoyId) {
        if (missile == null || decoyId == null) {
            return;
        }
        missile.getPersistentData().putUUID(NBT_SEDUCED, decoyId);
        // #region agent log
        if (missile.getPersistentData().getBoolean("ai_controlled")) {
            try {
                long now = System.currentTimeMillis();
                String line = "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"G2\",\"location\":\"CountermeasureCloud.commit\",\"message\":\"seduce\",\"data\":{\"id\":\""
                        + missile.getUUID() + "\",\"age\":" + missile.tickCount
                        + ",\"cm\":\"" + decoyId + "\"},\"timestamp\":" + now
                        + ",\"runId\":\"fox-guide\"}\n";
                if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.write(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
                        line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            } catch (Throwable ignored) {
            }
        }
        // #endregion
    }

    public static void clearCommit(Entity missile) {
        if (missile != null) {
            missile.getPersistentData().remove(NBT_SEDUCED);
        }
    }

    public static boolean isCommitted(Entity missile) {
        return missile != null && missile.getPersistentData().hasUUID(NBT_SEDUCED);
    }

    @Nullable
    public static DecoySim committedSim(ServerLevel level, Entity missile) {
        if (level == null || missile == null || !missile.getPersistentData().hasUUID(NBT_SEDUCED)) {
            return null;
        }
        return DecoyCloudIndex.get(level, missile.getPersistentData().getUUID(NBT_SEDUCED));
    }

    /**
     * 导弹视场内的诱饵：弹体附近 + 目标附近（飞机刚抛的诱饵往往还在目标周围）。
     */
    public static List<CountermeasureDecoy> inSeeker(ServerLevel level, Vec3 missilePos, Vec3 bore, Vec3 targetPos,
                                       double halfConeDeg, double range, @Nullable String type) {
        List<CountermeasureDecoy> out = new ArrayList<>();
        if (level == null || missilePos == null || bore == null || bore.lengthSqr() < 1.0E-12) {
            return out;
        }
        double r = Math.max(24.0, Math.min(range, 96.0));
        List<CountermeasureDecoy> raw = new ArrayList<>(query(level, missilePos, r, type));
        if (targetPos != null) {
            raw.addAll(query(level, targetPos, 72.0, type));
        }
        double rangeSq = range * range;
        for (CountermeasureDecoy d : raw) {
            if (d == null || d.pos() == null || d.id() == null) continue;
            Vec3 to = d.pos().subtract(missilePos);
            double distSq = to.lengthSqr();
            if (distSq < 1.0E-6 || distSq > rangeSq) continue;
            if (angleDeg(bore, to) > halfConeDeg) continue;
            boolean dup = false;
            for (CountermeasureDecoy have : out) {
                if (d.id().equals(have.id())) {
                    dup = true;
                    break;
                }
            }
            if (!dup) out.add(d);
        }
        return out;
    }

    /**
     * 面包 trail：已咬诱饵则继续追；否则按锥/距离/概率咬一发。
     */
    @Nullable
    public static Vec3 resolveTrailBait(ServerLevel sl, Entity missile, Vec3 from, Vec3 vel,
                                        double minDist, double maxDist, double halfConeDeg, double chance) {
        if (sl == null || missile == null || from == null) {
            return null;
        }
        DecoySim stuck = committedSim(sl, missile);
        if (stuck != null && stuck.alive()) {
            return stuck.pos();
        }
        if (isCommitted(missile)) {
            clearCommit(missile);
        }
        if (vel == null || vel.lengthSqr() < 1.0e-8) {
            return null;
        }
        DecoySim best = null;
        double bestD = maxDist * maxDist;
        for (DecoySim s : DecoyCloudIndex.query(sl, from, maxDist, TYPE_BOTH)) {
            if (s == null || !s.alive() || s.pos() == null) {
                continue;
            }
            Vec3 to = s.pos().subtract(from);
            double d2 = to.lengthSqr();
            if (d2 < minDist * minDist || d2 > bestD) {
                continue;
            }
            double dist = Math.sqrt(d2);
            double den = dist * vel.length();
            if (den < 1.0e-8) {
                continue;
            }
            double cos = Math.max(-1.0, Math.min(1.0, to.dot(vel) / den));
            double ang = Math.toDegrees(Math.acos(cos));
            if (ang > halfConeDeg) {
                continue;
            }
            best = s;
            bestD = d2;
        }
        if (best == null) {
            return null;
        }
        if (chance < 1.0 && sl.random.nextDouble() >= chance) {
            return null;
        }
        commit(missile, best.id());
        return best.pos();
    }

    private static double angleDeg(Vec3 a, Vec3 b) {
        if (a.lengthSqr() < 1.0E-12 || b.lengthSqr() < 1.0E-12) {
            return 180.0;
        }
        double c = Math.max(-1.0, Math.min(1.0, a.normalize().dot(b.normalize())));
        return Math.toDegrees(Math.acos(c));
    }
}
