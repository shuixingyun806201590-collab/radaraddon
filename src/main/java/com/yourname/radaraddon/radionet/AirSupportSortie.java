package com.yourname.radaraddon.radionet;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** 一架队友机的出勤记录（PL-014 R6）。只在内存（重启时 TAOV 收回所有 AI，退款靠 {@link AirSupportLedger}）。顶层类。 */
public final class AirSupportSortie {
    public static final int SPAWNING = 0, LOITER = 1, GONE = 2;

    public final long id;
    public final UUID owner;
    public final String ownerName;
    public final ResourceKey<Level> dim;
    public final int iff;
    /** 蓝图（AI_INFO 名，例 jh17）与 TAOV 键（default:jh17）。 */
    public final String blueprint, key, team;
    public final Vec3 anchor;
    public final int cost;
    public final long startTick, untilTick;
    public long shipId;
    public int state = SPAWNING;
    /** 最近一次呼叫打击的玩家（轮末回报也发给他）。 */
    public UUID lastCaller;
    /** 已打完至少一轮（重启退款用）。 */
    public boolean used;

    public AirSupportSortie(long id, UUID owner, String ownerName, ResourceKey<Level> dim, int iff, String blueprint, String key,
                            String team, Vec3 anchor, int cost, long startTick, long untilTick) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName == null ? "" : ownerName;
        this.dim = dim;
        this.iff = iff;
        this.blueprint = blueprint;
        this.key = key;
        this.team = team == null ? "" : team;
        this.anchor = anchor;
        this.cost = cost;
        this.startTick = startTick;
        this.untilTick = untilTick;
    }

    /** 按剩余时间比例的退款（向下取整）。 */
    public int proRata(long now) {
        long total = Math.max(1, untilTick - startTick);
        long left = Math.max(0, Math.min(total, untilTick - now));
        return (int) (cost * left / total);
    }

    /**
     * 下线退款（用户 11-05 采纳的改法）：剩余时间比例与剩余轮次比例取小，向下取整——先把呼叫/自主轮次用完再下线退不到券。
     */
    public int logoutRefund(long now, int passesLeft, int passesTotal) {
        int byTime = proRata(now);
        if (passesTotal <= 0) return byTime;
        int left = Math.max(0, Math.min(passesTotal, passesLeft));
        return Math.min(byTime, cost * left / passesTotal);
    }

    public String label() {
        return blueprint.toUpperCase(java.util.Locale.ROOT) + "-" + id;
    }
}
