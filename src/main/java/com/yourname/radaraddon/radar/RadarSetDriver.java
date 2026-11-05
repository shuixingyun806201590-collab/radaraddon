package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.network.LockShipPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Map;

/**
 * 核心 IN 端口 → 雷达机 setter（PL-008 D3a 骨架 + D3b {@code set.mark}，TK-007 4.2 前面 0..15）。核心 serverTick 调用，
 * 只传本拍变了的端口；值：B/E = Boolean，N = Number。按 {@link #ORDER} 固定次序应用，与 Map 次序无关。
 * 旧搜索雷达不走这里（它的界面包仍直接调 BE setter）。
 */
public final class RadarSetDriver {

    /** IFF 询问显示时长（tick）。 */
    public static final int IFF_SHOW_TICKS = 40;

    public static final String[] ORDER = {
            "set.pwr", "set.tx", "set.range", "set.gain", "set.mti", "set.tws", "set.sector_ctr", "set.sector_w",
            "set.az_mark", "set.rng_mark", "set.iff_int", "set.mark", "set.send_fcr", "set.dlink", "set.bright",
            "set.freq"};

    private RadarSetDriver() {}

    public static void apply(Level level, BlockPos pos, RadarSetHost h, Map<String, ?> changed) {
        if (level == null || h == null || changed == null || changed.isEmpty()) return;
        RadarSetState s = h.radarSet();
        for (String id : ORDER) {
            if (!changed.containsKey(id)) continue;
            Object v = changed.get(id);
            switch (id) {
                case "set.pwr" -> h.setPowered(bool(v));
                case "set.tx" -> s.tx = bool(v);
                case "set.range" -> h.setSearchRadius(RadarSetState.rangeForStep((int) Math.round(num(v))));
                case "set.gain" -> s.gain = clamp01(num(v));
                case "set.mti" -> s.mti = bool(v);
                case "set.tws" -> h.setTws(bool(v));
                case "set.sector_ctr" -> h.setSectorCenter(wrap360(num(v)));
                case "set.sector_w" -> {
                    s.setSectorHalf((float) num(v));
                    RadarSetScan.drive(level, pos, s);
                }
                case "set.az_mark" -> s.azMark = wrap360(num(v));
                case "set.rng_mark" -> s.rngMark = clamp01(num(v));
                case "set.iff_int" -> {
                    if (bool(v)) s.iffUntil = level.getGameTime() + IFF_SHOW_TICKS;
                }
                case "set.mark" -> {
                    if (bool(v)) {
                        s.selected = h.markTarget();
                        if (s.selected != 0L) h.tell("console.radar.mark_ok", s.selected);
                        else h.tell("console.radar.mark_none");
                    }
                }
                case "set.send_fcr" -> {
                    if (bool(v)) {
                        if (s.selected == 0L) h.tell("console.radar.handoff_nomark");
                        else if (LockShipPacket.handOff(level, pos, s.selected, null)) h.tell("console.radar.handoff_ok", s.selected);
                        else h.tell("console.radar.handoff_fail");
                    }
                }
                case "set.dlink" -> {
                    s.dlink = bool(v);
                    if (level instanceof ServerLevel sl) RadarSetScan.publishLink(h, sl);
                }
                case "set.bright" -> s.bright = clamp01(num(v));
                default -> {
                    // set.freq：装饰，第一期无效（频段由馈源决定）。
                }
            }
        }
        h.setChanged();
    }

    private static boolean bool(Object v) {
        return v instanceof Boolean b && b;
    }

    private static double num(Object v) {
        return v instanceof Number n ? n.doubleValue() : 0.0;
    }

    private static float clamp01(double v) {
        if (Double.isNaN(v)) return 0f;
        return (float) Math.max(0.0, Math.min(1.0, v));
    }

    private static float wrap360(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return 0f;
        double w = v % 360.0;
        if (w < 0) w += 360.0;
        return (float) w;
    }
}
