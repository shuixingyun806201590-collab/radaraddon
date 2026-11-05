package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 战术电台同步的唯一出口（PL-014 R1-1）：按网过滤、有界裁剪。顶层纯逻辑类，禁止塞进 Screen/BE/EventBus。
 * <p>
 * 线格式不变：每类最多 {@link #MAX_PER_LIST} 条，与 {@code RadioNetSyncPacket} 解码上限一致。
 * 超额时按优先级挑选，但输出保持原有顺序（收件箱/地图按原序显示）。
 */
public final class RadioNetView {

    /** 与旧版客户端解码上限一致；超过会让旧客户端错位，所以服务端永不超过。 */
    public static final int MAX_PER_LIST = 64;

    private RadioNetView() {}

    /** 同网站点：自身站优先，其余按与自身的距离由近到远。 */
    public static List<RadioStationSnap> stations(List<RadioStationSnap> all, @Nullable RadioStationSnap self, int iff) {
        if (iff <= 0 || all == null || all.isEmpty()) return List.of();
        List<RadioStationSnap> same = new ArrayList<>();
        for (RadioStationSnap s : all) {
            if (s != null && s.iff == iff) same.add(s);
        }
        if (same.size() <= MAX_PER_LIST) return same;
        List<RadioStationSnap> ranked = new ArrayList<>(same);
        ranked.sort(Comparator.comparingDouble(s -> stationRank(s, self)));
        return keepOriginalOrder(same, ranked.subList(0, MAX_PER_LIST));
    }

    private static double stationRank(RadioStationSnap s, @Nullable RadioStationSnap self) {
        if (self == null) return 0.0;
        if (self.pos != null && self.pos.equals(s.pos)) return -1.0;
        double dx = s.wx - self.wx;
        double dy = s.wy - self.wy;
        double dz = s.wz - self.wz;
        return dx * dx + dy * dy + dz * dz;
    }

    /** 同网标记：看的人自己的优先，其余最新优先。 */
    public static List<RadioMarkSnap> marks(List<RadioMarkSnap> all, int iff, @Nullable UUID viewer) {
        if (iff <= 0 || all == null || all.isEmpty()) return List.of();
        List<RadioMarkSnap> same = new ArrayList<>();
        for (RadioMarkSnap m : all) {
            if (m != null && m.iff == iff) same.add(m);
        }
        if (same.size() <= MAX_PER_LIST) return same;
        List<RadioMarkSnap> ranked = new ArrayList<>(same);
        ranked.sort(Comparator.<RadioMarkSnap>comparingInt(m -> viewer != null && viewer.equals(m.owner) ? 0 : 1)
                .thenComparing(Comparator.comparingLong((RadioMarkSnap m) -> m.createdTick).reversed()));
        return keepOriginalOrder(same, ranked.subList(0, MAX_PER_LIST));
    }

    /** 同网呼叫：发给本台/本台发出的优先，其余最新优先。 */
    public static List<RadioCallSnap> calls(List<RadioCallSnap> all, int iff, @Nullable BlockPos radio) {
        if (iff <= 0 || all == null || all.isEmpty()) return List.of();
        List<RadioCallSnap> same = new ArrayList<>();
        for (RadioCallSnap c : all) {
            if (c != null && c.iff == iff) same.add(c);
        }
        if (same.size() <= MAX_PER_LIST) return same;
        List<RadioCallSnap> ranked = new ArrayList<>(same);
        ranked.sort(Comparator.<RadioCallSnap>comparingInt(c -> involves(c, radio) ? 0 : 1)
                .thenComparing(Comparator.comparingLong((RadioCallSnap c) -> c.createdTick).reversed()));
        return keepOriginalOrder(same, ranked.subList(0, MAX_PER_LIST));
    }

    private static boolean involves(RadioCallSnap c, @Nullable BlockPos radio) {
        if (radio == null || BlockPos.ZERO.equals(radio)) return false;
        return radio.equals(c.toRadio) || radio.equals(c.fromRadio);
    }

    private static <T> List<T> keepOriginalOrder(List<T> original, List<T> chosen) {
        java.util.Set<T> pick = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        pick.addAll(chosen);
        List<T> out = new ArrayList<>(chosen.size());
        for (T t : original) {
            if (pick.contains(t)) out.add(t);
        }
        return out;
    }
}
