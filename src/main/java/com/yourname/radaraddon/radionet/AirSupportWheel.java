package com.yourname.radaraddon.radionet;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 对讲机径向轮盘里的队友机项（PL-014 R6；用户 11-05：队友机要在"呼叫支援 → 场外支援种类"里，与迫击炮/火炮/火箭/导弹/航弹并列）。
 * 纯规则，客户端轮盘与离线测试共用：召唤点取准星落点（{@link #AIM_RANGE} 内没打到就在玩家头顶），
 * "队友机打击"列本网标记，敌对在前、近的在前。服务端仍走 {@code AirSupportOps.summon / strike}（radionet 既有 op 3 / 4）。顶层类。
 */
public final class AirSupportWheel {
    /** 准星取召唤点的射线长度（格）；服务端另限召唤点离玩家 2100 格内。 */
    public static final double AIM_RANGE = 2048.0;
    /** 轮盘每页列几个标记（再加"下一组""返回"）。 */
    public static final int MARKS_PER_PAGE = 6;

    private AirSupportWheel() {}

    /** 召唤点：准星打到的点；没打到（看天、太远）就在玩家所在位置上空。 */
    public static Vec3 summonPoint(@Nullable Vec3 hit, Vec3 player) {
        if (hit != null && Double.isFinite(hit.x) && Double.isFinite(hit.y) && Double.isFinite(hit.z)) return hit;
        return player;
    }

    /** 本网标记，敌对 → 未知 → 中立 → 友军，同类按离玩家水平距离从近到远。 */
    public static List<RadioMarkSnap> order(List<RadioMarkSnap> marks, int iff, double px, double pz) {
        List<RadioMarkSnap> out = new ArrayList<>();
        if (marks == null || iff <= 0) return out;
        for (RadioMarkSnap m : marks) if (m != null && m.iff == iff && m.code > 0) out.add(m);
        out.sort(Comparator.comparingInt((RadioMarkSnap m) -> rank(m.affiliation))
                .thenComparingDouble(m -> Math.hypot(m.x - px, m.z - pz)));
        return out;
    }

    static int rank(byte aff) {
        return switch (aff) {
            case RadioMarkSnap.AFF_HOSTILE -> 0;
            case RadioMarkSnap.AFF_UNKNOWN -> 1;
            case RadioMarkSnap.AFF_NEUTRAL -> 2;
            default -> 3;
        };
    }

    public static String affZh(byte aff) {
        return switch (aff) {
            case RadioMarkSnap.AFF_HOSTILE -> "敌";
            case RadioMarkSnap.AFF_FRIEND -> "友";
            case RadioMarkSnap.AFF_NEUTRAL -> "中立";
            default -> "未知";
        };
    }

    /** 例："标记 07 敌 · 820m"。 */
    public static String label(RadioMarkSnap m, double px, double pz) {
        return String.format(Locale.ROOT, "标记 %02d %s · %dm", m.code, affZh(m.affiliation), Math.round(Math.hypot(m.x - px, m.z - pz)));
    }

    /** 第 {@code page} 页（循环）的标记。 */
    public static List<RadioMarkSnap> page(List<RadioMarkSnap> ordered, int page) {
        if (ordered.isEmpty()) return ordered;
        int pages = (ordered.size() + MARKS_PER_PAGE - 1) / MARKS_PER_PAGE;
        int start = Math.floorMod(page, pages) * MARKS_PER_PAGE;
        return ordered.subList(start, Math.min(ordered.size(), start + MARKS_PER_PAGE));
    }
}
