package com.yourname.radaraddon.radar;

/**
 * 锁定后自动跟踪（AR-1，纯计算）：有锁就把扫描中心钉在目标（或外推位置）上；
 * 波束连续 {@link #LOST_LOCK_TICKS} 没照到目标才算“长时间脱锁”，交还玩家设的扫描空域。
 * 不是 tick/网络数据类型，但保持顶层类，别塞回方块实体。
 */
public final class AirborneScanCue {
    /** 长时间脱锁：4.5 s。 */
    public static final int LOST_LOCK_TICKS = 90;

    private long lockId;
    private long lastPaintTick;
    private boolean following;
    private float az;
    private float el;

    /**
     * @param painted 这一 tick 波束照到了锁定目标（新锁本身算一次）
     * @param hasPos  有位置可跟（真实位置或外推）
     * @return true = 这把锁丢了太久，调用方拆锁并回到玩家空域
     */
    public boolean tick(long now, long lockedId, boolean painted, boolean hasPos, float tgtAz, float tgtEl) {
        if (lockedId == 0L) {
            reset();
            return false;
        }
        if (lockedId != lockId) {
            lockId = lockedId;
            lastPaintTick = now;
        }
        if (painted) lastPaintTick = now;
        if (hasPos && !Float.isNaN(tgtAz) && !Float.isNaN(tgtEl)) {
            az = tgtAz;
            el = tgtEl;
            following = true;
        }
        if (now - lastPaintTick > LOST_LOCK_TICKS) {
            reset();
            return true;
        }
        return false;
    }

    public void reset() {
        lockId = 0L;
        following = false;
    }

    /** 跟踪开关关掉（MAN）：扫描回玩家空域，但脱锁计时照走。 */
    public void hold() {
        following = false;
    }

    public boolean following() {
        return following;
    }

    public float az() {
        return az;
    }

    public float el() {
        return el;
    }

    public long lockId() {
        return lockId;
    }

    public long lostTicks(long now) {
        return lockId == 0L ? 0L : Math.max(0L, now - lastPaintTick);
    }
}
