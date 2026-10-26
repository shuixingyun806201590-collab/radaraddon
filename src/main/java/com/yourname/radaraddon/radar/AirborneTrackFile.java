package com.yourname.radaraddon.radar;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 机载雷达航迹档（AR-1，纯计算）：只有波束照到才 {@link #paint} 刷新；两次照射之间按最后速度外推，
 * 超过 {@link #MEMORY_TICKS} 没再照到就删。外推只用最后测到的位置和速度，不读隐藏目标的新坐标。
 */
public final class AirborneTrackFile {
    /** 记忆最长保留 5 s（比最慢的一帧 3 s 长，正常扫描不会在两次照射之间丢点）。 */
    public static final int MEMORY_TICKS = 100;
    /** 外推最多 3 s，免得记忆点飞出很远。 */
    public static final int MAX_EXTRAP_TICKS = 60;

    private final Map<Long, AirborneTrackSlot> slots = new LinkedHashMap<>();

    public void paint(long id, double x, double y, double z, double vx, double vy, double vz,
                      long tick, boolean jammed, boolean friend) {
        slots.put(id, new AirborneTrackSlot(id, x, y, z, vx, vy, vz, tick, jammed, friend));
    }

    public AirborneTrackSlot get(long id) {
        return slots.get(id);
    }

    /** 距上次照射的 tick；没有这条航迹返回 -1。 */
    public int age(long id, long now) {
        AirborneTrackSlot s = slots.get(id);
        if (s == null) return -1;
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, now - s.tick));
    }

    /** 外推位置 {x,y,z}；没有这条航迹返回 null。 */
    public double[] extrapolate(long id, long now) {
        AirborneTrackSlot s = slots.get(id);
        return s == null ? null : extrapolate(s, now);
    }

    public static double[] extrapolate(AirborneTrackSlot s, long now) {
        double sec = Math.max(0L, Math.min(MAX_EXTRAP_TICKS, now - s.tick)) / 20.0;
        return new double[]{s.x + s.vx * sec, s.y + s.vy * sec, s.z + s.vz * sec};
    }

    public void prune(long now) {
        Iterator<AirborneTrackSlot> it = slots.values().iterator();
        while (it.hasNext()) {
            AirborneTrackSlot s = it.next();
            if (now - s.tick > MEMORY_TICKS || now < s.tick) it.remove();
        }
    }

    public void remove(long id) {
        slots.remove(id);
    }

    public void clear() {
        slots.clear();
    }

    public int size() {
        return slots.size();
    }

    public List<AirborneTrackSlot> slots() {
        return new ArrayList<>(slots.values());
    }
}
