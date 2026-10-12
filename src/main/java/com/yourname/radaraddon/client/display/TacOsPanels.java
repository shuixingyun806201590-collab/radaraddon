package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.client.PeriscopeClientController;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * TAC-OS 文字/仪表面板（OP / LOCK / HYDRO / ALRT / CLK / POS / LOG）。
 */
public final class TacOsPanels {

    private TacOsPanels() {}

    public static void paintOp(PixelCanvas c, int x, int y, int x1, int y1, @Nullable BlockPos peri) {
        int maxY = y1;
        y = line(c, x + 2, y + 2, maxY, "OPT WALL", 0xFF6A8878);
        if (peri == null) {
            line(c, x + 2, y, maxY, "NO OPT", 0xFFFFAA44);
            return;
        }
        String name = PeriscopeClientController.resolveOperatorName(peri);
        boolean remote = PeriscopeClientController.isRemoteOperator(peri);
        boolean localActive = PeriscopeClientController.isActive
                && peri.equals(PeriscopeClientController.activePeriscopePos);
        if (name == null) {
            y = line(c, x + 2, y, maxY, "FREE", 0xFF3CFF9A);
        } else {
            y = line(c, x + 2, y, maxY, clip(name, 10), remote ? 0xFFFFAA44 : 0xFF3CFF9A);
            y = line(c, x + 2, y, maxY, remote ? "BUSY" : "OWN", remote ? 0xFFFF6644 : 0xFFB8FFE0);
        }
        if (localActive) {
            y = line(c, x + 2, y, maxY, "IN SCOPE", 0xFF66CCFF);
        }
        line(c, x + 2, y, maxY, "TAC LOCAL", 0xFF6A8878);
    }

    public static void paintLock(PixelCanvas c, int x, int y, int x1, int y1,
                                 @Nullable BlockPos tracking, @Nullable BlockPos sonar,
                                 @Nullable BlockPos airborne) {
        int maxY = y1;
        y = line(c, x + 2, y + 2, maxY, "FIRE CTL", 0xFF6A8878);

        var tr = SensorFeedCache.getTracking(tracking);
        if (tr != null && tr.lockedShipId != 0) {
            y = line(c, x + 2, y, maxY, "FCS #" + shortId(tr.lockedShipId), 0xFFFF6644);
            y = line(c, x + 2, y, maxY, String.format("R %.0f", tr.distance), 0xFFFFCC66);
            if (tr.guidanceMode != null && !tr.guidanceMode.isEmpty()) {
                y = line(c, x + 2, y, maxY, clip(tr.guidanceMode, 10), 0xFFB8FFE0);
            }
        } else {
            y = line(c, x + 2, y, maxY, "FCS NONE", 0xFF4A7060);
        }

        var sn = SensorFeedCache.getSonar(sonar);
        if (sn != null && sn.lockedShipId != 0) {
            y = line(c, x + 2, y, maxY, "SNR #" + shortId(sn.lockedShipId), 0xFF66CCFF);
        }

        var air = SensorFeedCache.getAirborne(airborne);
        if (air != null && air.primaryLockedId != 0) {
            y = line(c, x + 2, y, maxY, "AIR #" + shortId(air.primaryLockedId), 0xFF00E5FF);
        }

        PeriscopeCueOverlay.Cue cue = PeriscopeCueOverlay.find(sonar, null);
        if (cue != null) {
            line(c, x + 2, y, maxY, String.format("MARK %.0f", cue.dist), 0xFFFFCC66);
        }
    }

    public static void paintHydro(PixelCanvas c, int x, int y, int w, int h,
                                  @Nullable BlockPos sonar, @Nullable BlockPos peri) {
        int x1 = x + w;
        int y1 = y + h;
        var sn = SensorFeedCache.getSonar(sonar);
        if (sn == null || !sn.powered) {
            line(c, x + 2, y + 2, y1, "SONAR OFF", 0xFFFFAA44);
            return;
        }
        float hydro = wrap360(sn.hydroYaw);
        int yy = line(c, x + 2, y + 2, y1, String.format("HYD %.0f", hydro), 0xFFE0C060);
        yy = line(c, x + 2, yy, y1, sn.mode != null ? sn.mode.name() : "?", 0xFF6A8878);

        // 简易方位条：中心=船首/潜望朝向，竖线=水听器
        int barY = yy + 2;
        int barH = Math.min(28, y1 - barY - 18);
        if (barH > 10) {
            int mid = (x + x1) / 2;
            c.fill(x + 2, barY, x1 - 2, barY + barH, 0xFF102018);
            c.vLine(mid, barY, barY + barH - 1, 0xFF3CFF9A);
            float look = hydro;
            if (peri != null) {
                PeriscopeViewPose pose = PeriscopePoseHelper.resolve(
                        Minecraft.getInstance().level, peri);
                if (pose != null) look = wrap360(pose.yaw);
            }
            float d = wrapDelta(hydro - look);
            float half = (float) SonarBlockEntity.HYDROPHONE_HALF_ANGLE;
            int px0 = mid + (int) ((d - half) / 90f * (w / 2f - 4));
            int px1 = mid + (int) ((d + half) / 90f * (w / 2f - 4));
            px0 = Mth.clamp(px0, x + 3, x1 - 4);
            px1 = Mth.clamp(px1, x + 3, x1 - 4);
            if (px1 < px0) {
                int t = px0;
                px0 = px1;
                px1 = t;
            }
            c.fill(px0, barY + 2, px1, barY + barH - 2, 0x44FFE066);
            c.vLine(mid + (int) (d / 90f * (w / 2f - 4)), barY, barY + barH - 1, 0xFFFFE066);
            if (sn.contacts != null) {
                for (var ct : sn.contacts) {
                    if (!ct.inHydroBeam()) continue;
                    if (ct.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
                    float db = wrapDelta(wrap360(ct.bearingDeg()) - look);
                    int px = mid + (int) (db / 90f * (w / 2f - 4));
                    px = Mth.clamp(px, x + 3, x1 - 4);
                    c.vLine(px, barY + 4, barY + barH - 4, 0xFFFFCC66);
                }
            }
            yy = barY + barH + 2;
        }

        // 深度联锁一行
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            double tipY = tipY(peri, mc);
            if (mc.player != null) RadarSeaMask.seaLevelAt(mc.level, mc.player.getX(), mc.player.getZ());
            double depth = RadarSeaMask.seaLevel(mc.level) - tipY;
            boolean mask = RadarSeaMask.isSearchRadarFlooded(mc.level, tipY);
            String st = mask ? "RADAR MASK" : String.format("D %.0f", depth);
            line(c, x + 2, yy, y1, st, mask ? 0xFFFF6644 : 0xFF88AACC);
        }
    }

    public static void refreshAlertState(@Nullable TacOsAlertState st,
                                         @Nullable BlockPos peri, @Nullable BlockPos search,
                                         @Nullable BlockPos sonar, @Nullable BlockPos tracking,
                                         TacShipInstruments.Attitude att) {
        if (st == null) return;
        List<String> alerts = new ArrayList<>(6);
        List<Integer> cols = new ArrayList<>(6);
        List<Boolean> critical = new ArrayList<>(6);
        collectAlerts(alerts, cols, critical, peri, search, sonar, tracking, att);
        applyAlertEdges(st, alerts, cols, critical);
    }

    public static void paintAlrt(PixelCanvas c, int x, int y, int x1, int y1,
                                 @Nullable BlockPos peri, @Nullable BlockPos search,
                                 @Nullable BlockPos sonar, @Nullable BlockPos tracking,
                                 TacShipInstruments.Attitude att,
                                 @Nullable TacOsAlertState st) {
        List<String> alerts = new ArrayList<>(6);
        List<Integer> cols = new ArrayList<>(6);
        List<Boolean> critical = new ArrayList<>(6);
        collectAlerts(alerts, cols, critical, peri, search, sonar, tracking, att);
        // 边沿状态由 refreshAlertState 统一更新；此处只读闪烁

        if (alerts.isEmpty()) {
            line(c, x + 2, y + 2, y1, "ALL CLEAR", 0xFF3CFF9A);
            return;
        }
        long now = System.currentTimeMillis();
        int yy = y + 2;
        int n = Math.min(alerts.size(), Math.max(1, (y1 - y - 4) / 8));
        for (int i = 0; i < n; i++) {
            String key = alerts.get(i).startsWith("DEPTH") ? "DEPTH" : alerts.get(i);
            boolean flash = false;
            if (st != null && critical.get(i)) {
                Long until = st.flashUntil.get(key);
                flash = until != null && now < until && (now / 350) % 2 == 0;
            }
            yy = line(c, x + 2, yy, y1, (flash ? "* " : "") + alerts.get(i), cols.get(i));
        }
    }

    private static void collectAlerts(List<String> alerts, List<Integer> cols, List<Boolean> critical,
                                      @Nullable BlockPos peri, @Nullable BlockPos search,
                                      @Nullable BlockPos sonar, @Nullable BlockPos tracking,
                                      TacShipInstruments.Attitude att) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            double tipY = tipY(peri, mc);
            if (mc.player != null) RadarSeaMask.seaLevelAt(mc.level, mc.player.getX(), mc.player.getZ());
            boolean mask = RadarSeaMask.isSearchRadarFlooded(mc.level, tipY);
            double depth = RadarSeaMask.seaLevel(mc.level) - tipY;
            if (mask) {
                alerts.add("RADAR MASK");
                cols.add(0xFFFF6644);
                critical.add(true);
            } else if (depth > RadarSeaMask.SEARCH_RADAR_MAX_DEPTH) {
                alerts.add("SONAR PRI");
                cols.add(0xFFFFAA44);
                critical.add(true);
            }
            if (depth > 5) {
                alerts.add(String.format("DEPTH %.0f", depth));
                cols.add(0xFF88AACC);
                critical.add(false);
            }
        }
        if (att != null && att.speedHoriz > 28) {
            alerts.add("OVERSPEED");
            cols.add(0xFFFFAA44);
            critical.add(true);
        }
        var tr = SensorFeedCache.getTracking(tracking);
        if (tracking != null && (tr == null || tr.lockedShipId == 0)) {
            alerts.add("NO FCS");
            cols.add(0xFF6A8878);
            critical.add(false);
        }
        var sn = SensorFeedCache.getSonar(sonar);
        if (sn != null && !sn.powered) {
            alerts.add("SONAR OFF");
            cols.add(0xFFFFAA44);
            critical.add(true);
        }
        var sf = SensorFeedCache.getSearch(search);
        if (sf != null && sf.jammed) {
            alerts.add("JAMMED");
            cols.add(0xFFFF6644);
            critical.add(true);
        }
        if (peri != null && PeriscopeClientController.isRemoteOperator(peri)) {
            alerts.add("OPT BUSY");
            cols.add(0xFFFFAA44);
            critical.add(true);
        }
    }

    private static void applyAlertEdges(TacOsAlertState st, List<String> alerts, List<Integer> cols,
                                        List<Boolean> critical) {
        long now = System.currentTimeMillis();
        java.util.HashSet<String> curKeys = new java.util.HashSet<>();
        for (String a : alerts) curKeys.add(a.startsWith("DEPTH") ? "DEPTH" : a);
        for (int i = 0; i < alerts.size(); i++) {
            String key = alerts.get(i).startsWith("DEPTH") ? "DEPTH" : alerts.get(i);
            if (critical.get(i) && !st.prevKeys.contains(key)) {
                st.flashUntil.put(key, now + 2200);
            }
        }
        st.prevKeys.clear();
        st.prevKeys.addAll(curKeys);
        st.flashUntil.entrySet().removeIf(e -> e.getValue() < now);

        st.topLine = "";
        st.topCol = 0xFF6A8878;
        int bestPri = 99;
        for (int i = 0; i < alerts.size(); i++) {
            if (!critical.get(i)) continue;
            int pri = alertPri(alerts.get(i));
            if (pri < bestPri) {
                bestPri = pri;
                st.topLine = alerts.get(i);
                st.topCol = cols.get(i);
            }
        }
    }

    private static int alertPri(String a) {
        if (a.startsWith("RADAR MASK")) return 0;
        if (a.startsWith("JAMMED")) return 1;
        if (a.startsWith("OPT BUSY")) return 2;
        if (a.startsWith("OVERSPEED")) return 3;
        if (a.startsWith("SONAR OFF")) return 4;
        if (a.startsWith("SONAR PRI")) return 5;
        return 9;
    }

    public static void paintClk(PixelCanvas c, int x, int y, int x1, int y1, long missionStartMs) {
        long now = System.currentTimeMillis();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int yy = line(c, x + 2, y + 2, y1,
                String.format("%02d:%02d:%02d",
                        cal.get(java.util.Calendar.HOUR_OF_DAY),
                        cal.get(java.util.Calendar.MINUTE),
                        cal.get(java.util.Calendar.SECOND)),
                0xFFB8FFE0);
        long el = Math.max(0, now - missionStartMs) / 1000;
        yy = line(c, x + 2, yy, y1, "MISSION", 0xFF6A8878);
        line(c, x + 2, yy, y1,
                String.format("%02d:%02d:%02d", el / 3600, (el / 60) % 60, el % 60),
                0xFF3CFF9A);
    }

    public static void paintPos(PixelCanvas c, int x, int y, int x1, int y1,
                                TacShipInstruments.Attitude att) {
        if (att == null) {
            line(c, x + 2, y + 2, y1, "NO FIX", 0xFFFFAA44);
            return;
        }
        int yy = line(c, x + 2, y + 2, y1,
                String.format("X %.0f", att.pos.x), 0xFFB8FFE0);
        yy = line(c, x + 2, yy, y1, String.format("Y %.0f", att.pos.y), 0xFFB8FFE0);
        yy = line(c, x + 2, yy, y1, String.format("Z %.0f", att.pos.z), 0xFFB8FFE0);
        yy = line(c, x + 2, yy, y1, String.format("CRS %.0f", att.yaw), 0xFFE0C060);
        yy = line(c, x + 2, yy, y1, String.format("SPD %.1f", att.speedHoriz), 0xFF88FFAA);
        line(c, x + 2, yy, y1, att.onShip ? "SHIP FIX" : "BODY FIX", 0xFF6A8878);
    }

    public static void paintRadio(PixelCanvas c, int x, int y, int x1, int y1,
                                 @Nullable com.yourname.radaraddon.display.TacOsPlaySnap play) {
        int maxY = y1;
        int pad = 2;
        int textW = Math.max(8, x1 - x - pad * 2);
        int yy = y + pad;
        int freq = com.yourname.radaraddon.client.radio.RadioClientState.freq;
        if (play != null && play.radioFreq > 0) freq = play.radioFreq;
        yy = radioLine(c, x + pad, yy, maxY, textW,
                String.format("CH %02d", freq),
                0xFFFFCC66);
        if (play != null && play.crtOpen) {
            String who = play.crtName == null || play.crtName.isEmpty() ? "OP" : asciiOnly(play.crtName);
            yy = radioLine(c, x + pad, yy, maxY, textW, "CRT " + who, 0xFFFFCC66);
        }
        yy = radioLine(c, x + pad, yy, maxY, textW,
                com.yourname.radaraddon.client.radio.RadioClientState.linked ? "LINK" : "STBY",
                com.yourname.radaraddon.client.radio.RadioClientState.linked ? 0xFF3CFF9A : 0xFF6A8878);
        var listeners = com.yourname.radaraddon.client.radio.RadioClientState.listeners();
        if (!listeners.isEmpty()) {
            StringBuilder sb = new StringBuilder("RX");
            int n = 0;
            for (var l : listeners) {
                if (n++ >= 3) {
                    sb.append("+");
                    break;
                }
                sb.append(' ').append(l.ptt ? "*" : "").append(asciiOnly(l.callsign));
            }
            yy = radioLine(c, x + pad, yy, maxY, textW, sb.toString(), 0xFF88AACC);
        }
        if (com.yourname.radaraddon.client.radio.RadioClientState.ptt) {
            yy = radioLine(c, x + pad, yy, maxY, textW, "PTT", 0xFFFF6644);
        }
        var log = com.yourname.radaraddon.client.radio.RadioClientState.forFreq(freq);
        if (log.isEmpty()) {
            radioLine(c, x + pad, yy, maxY, textW, "NO MSG", 0xFF4A7060);
            return;
        }
        int rowH = 9;
        int maxLines = Math.max(1, (maxY - yy - 2) / rowH);
        int start = Math.max(0, log.size() - maxLines);
        for (int i = start; i < log.size(); i++) {
            var e = log.get(i);
            String t = e.callsign + ":" + e.text;
            int col = e.urgent ? 0xFFFF5544 : 0xFFA8E0C0;
            yy = radioLine(c, x + pad, yy, maxY, textW, t, col);
        }
    }

    /** 优先 MC 字体（中文）；失败则 ASCII 点阵兜底，避免整窗空白。 */
    private static int radioLine(PixelCanvas c, int x, int y, int maxY, int maxW, String text, int col) {
        if (y > maxY - 9) return y;
        boolean ok = CanvasMcFont.draw(c, text, x, y, col, maxW);
        if (!ok) {
            PpiText.drawTiny(c, asciiOnly(text), x, y, col);
        }
        return y + 9;
    }

    private static String asciiOnly(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp >= 32 && cp < 127) sb.append((char) cp);
            else sb.append('#');
        }
        return sb.toString();
    }

    private static int mcLine(PixelCanvas c, int x, int y, int maxY, int maxW, String text, int col) {
        return radioLine(c, x, y, maxY, maxW, text, col);
    }

    public static void paintLog(PixelCanvas c, int x, int y, int x1, int y1, ArrayDeque<String> log) {
        int yy = y + 2;
        if (log == null || log.isEmpty()) {
            line(c, x + 2, yy, y1, "NO EVENTS", 0xFF4A7060);
            return;
        }
        String[] arr = log.toArray(new String[0]);
        int maxLines = Math.max(1, (y1 - y - 4) / 8);
        int start = Math.max(0, arr.length - maxLines);
        for (int i = start; i < arr.length; i++) {
            yy = line(c, x + 2, yy, y1, clip(arr[i], 14), 0xFFA8C8B8);
        }
    }

    public static void pushLog(ArrayDeque<String> log, String line) {
        if (log == null || line == null || line.isEmpty()) return;
        String clean = line.replaceAll("§.", "");
        if (clean.length() > 18) clean = clean.substring(0, 18);
        log.addLast(clean);
        while (log.size() > 12) log.removeFirst();
    }

    private static double tipY(@Nullable BlockPos peri, Minecraft mc) {
        if (PeriscopeClientController.isActive && peri != null
                && peri.equals(PeriscopeClientController.activePeriscopePos)) {
            return PeriscopeClientController.getTipPos().y;
        }
        if (peri != null && mc.level != null) {
            PeriscopeViewPose pose = PeriscopePoseHelper.resolve(mc.level, peri);
            if (pose != null && pose.tip != null) return pose.tip.y;
        }
        return mc.player != null ? mc.player.getY() : 64;
    }

    private static int line(PixelCanvas c, int x, int y, int maxY, String text, int col) {
        if (y > maxY - 7) return y;
        PpiText.drawTiny(c, text, x, y, col);
        return y + 8;
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static String shortId(long id) {
        long a = id == Long.MIN_VALUE ? 0 : Math.abs(id) % 10000;
        return Long.toString(a);
    }

    private static float wrap360(float a) {
        a %= 360f;
        if (a < 0) a += 360f;
        return a;
    }

    private static float wrapDelta(float d) {
        while (d > 180) d -= 360;
        while (d < -180) d += 360;
        return d;
    }
}
