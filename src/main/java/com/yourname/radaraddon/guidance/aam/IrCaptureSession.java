package com.yourname.radaraddon.guidance.aam;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端红外捕获会话。只有连续有效观测才累加热机；换目标、换挂架、断拍或几何失败都清零。
 * 发射请求只读取，不在这里加预热。
 */
public final class IrCaptureSession {
    private static final ConcurrentHashMap<IrCaptureKey, IrCaptureSession> LIVE = new ConcurrentHashMap<>();

    public long player;
    public long rack;
    public long candidate;
    public long seenToken;
    public int goodTicks;
    public long establishedTick;
    public long lastTick = Long.MIN_VALUE;

    public static long playerKey(UUID id) {
        if (id == null) return 0L;
        long key = id.getMostSignificantBits() ^ id.getLeastSignificantBits();
        return key == 0L ? 1L : key;
    }

    public static IrCaptureSession get(long player, long rack) {
        return LIVE.computeIfAbsent(new IrCaptureKey(player, rack), k -> new IrCaptureSession());
    }

    public static IrCaptureSession find(long player, long rack) {
        return LIVE.get(new IrCaptureKey(player, rack));
    }

    public static void clear() {
        LIVE.clear();
    }

    /** 上一拍或这一拍仍有效则年龄为 0 或 1。断拍才过期，连续握住不会因为建立时刻而过期。 */
    public int age(long now) {
        if (lastTick == Long.MIN_VALUE || now - lastTick > 1L) return IrCaptureRules.MAX_CUE_AGE + 1;
        long age = now - lastTick;
        return age < 0L ? IrCaptureRules.MAX_CUE_AGE + 1 : (int) age;
    }

    /** 同一游戏刻的再次成功不重复计数；同一刻失败仍清零。 */
    public void touch(long playerId, long rackId, long candidateId, long epoch, long gameTime, boolean geometryOk) {
        boolean changed = candidate != candidateId || rack != rackId || player != playerId || seenToken != epoch;
        if (changed) {
            player = playerId;
            rack = rackId;
            candidate = candidateId;
            seenToken = epoch;
            goodTicks = 0;
            establishedTick = gameTime;
            lastTick = Long.MIN_VALUE;
        }
        if (lastTick == gameTime) {
            if (!geometryOk) {
                goodTicks = 0;
                establishedTick = gameTime;
            }
            return;
        }
        if (lastTick != Long.MIN_VALUE && gameTime > lastTick + 1L) {
            goodTicks = 0;
            establishedTick = gameTime;
        }
        lastTick = gameTime;
        if (!geometryOk) {
            goodTicks = 0;
            establishedTick = gameTime;
            return;
        }
        if (goodTicks < IrCaptureRules.WARMUP_TICKS) goodTicks++;
    }

    public static int judge(IrCaptureSession session, long now, long freshEpoch, long own, long cue, long request,
                             boolean permitted, boolean rackOnShip, boolean present, double angleDeg, double halfCone,
                             double range, double maxRange, double heat, double coldGate, boolean occluded, boolean friend) {
        int warm = 0;
        int age = 0;
        long seen = freshEpoch;
        if (session != null && session.candidate != 0L) {
            warm = session.goodTicks;
            age = session.age(now);
            seen = session.seenToken;
        }
        return IrCaptureRules.decide(own, cue, request, permitted, rackOnShip, true, present, freshEpoch, seen, age,
                warm, angleDeg, halfCone, range, maxRange, heat, coldGate, occluded, friend);
    }
}
