package com.yourname.radaraddon.client.rcws;

import java.util.Locale;

/** Pure text for the RCWS screen (UI-002 section 3), kept free of Minecraft so it can be tested. */
public final class RcwsText {
    private RcwsText() {}

    /** Three-digit bearing, 0..359 ("047"). */
    public static String bearing(float deg) {
        if (!Float.isFinite(deg)) return "---";
        return String.format(Locale.ROOT, "%03d", Math.floorMod(Math.round(deg), 360));
    }

    /** Minecraft pitch is positive downwards; the display shows elevation (up positive). */
    public static float elevation(float mcPitch) {
        float e = -mcPitch;
        return e == 0.0F ? 0.0F : e;
    }

    public static String relativeLine(float yaw) {
        return "相对船头 " + bearing(yaw) + "°";
    }

    public static String elevationLine(float mcPitch) {
        return String.format(Locale.ROOT, "俯仰 %+.1f°", elevation(mcPitch));
    }

    /** Signed elevation-scale label ("+60", "0", "-20"). */
    public static String scaleLabel(int elevationDeg) {
        return elevationDeg > 0 ? "+" + elevationDeg : Integer.toString(elevationDeg);
    }

    /** "LRF 1 840 m"; thousands grouped with a space; "LRF ----" when nothing is ranged. */
    public static String lrf(int metres) {
        if (metres < 0) return "LRF ----";
        return "LRF " + grouped(metres) + " m";
    }

    static String grouped(int n) {
        String s = Integer.toString(Math.abs(n));
        StringBuilder b = new StringBuilder();
        int lead = s.length() % 3;
        if (lead > 0) b.append(s, 0, lead);
        for (int i = lead; i < s.length(); i += 3) {
            if (b.length() > 0) b.append(' ');
            b.append(s, i, i + 3);
        }
        return n < 0 ? "-" + b : b.toString();
    }

    public static String channel(boolean thermal, boolean blackHot) {
        if (!thermal) return "TV";
        return blackHot ? "BHOT" : "WHOT";
    }

    /** "NFOV 4.0°". */
    public static String fov(int step) {
        return String.format(Locale.ROOT, "%s %.1f°", RcwsFeel.fovName(step), RcwsFeel.fovDeg(step));
    }

    /** Ticks as seconds, "0.5 s". */
    public static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.1f s", Math.max(0, ticks) / 20.0F);
    }

    public static String reload(int ticks) {
        return "装填 " + seconds(ticks);
    }

    /** Right of the big ammo number: "无弹", the time to the next round, or "就绪". */
    public static String gunReady(int ammo, int waitTicks) {
        if (ammo <= 0) return "无弹";
        return waitTicks > 0 ? seconds(waitTicks) : "就绪";
    }

    /** Lower-right feed status: NO AMMO, the reload time, or RDY. */
    public static String gunStatus(int ammo, int waitTicks) {
        if (ammo <= 0) return "NO AMMO";
        if (waitTicks > 0) return seconds(waitTicks);
        return "RDY";
    }

    public static String ofCap(int cap) {
        return "/ " + Math.max(0, cap);
    }

    public static String count(int have, int cap) {
        return Math.max(0, have) + " / " + Math.max(0, cap);
    }

    /** "TRK 船 · 14 kn": the locked ship's name (or 船) and its speed. */
    public static String track(String shipName, double speedMps) {
        String name = shipName == null || shipName.isBlank() ? "船" : shipName;
        double kn = Double.isFinite(speedMps) ? Math.abs(speedMps) * 1.943844 : 0.0;
        return String.format(Locale.ROOT, "TRK %s · %.0f kn", name, kn);
    }

    public static String noSolution(boolean outOfRange) {
        return outOfRange ? "超射程" : "无解";
    }

    /** Title-bar subtitle after the block name: type code, own ship, and for the pod how it is entered. */
    public static String subtitle(RcwsStationKind kind, String ownShip) {
        StringBuilder b = new StringBuilder(kind == null ? "" : kind.code);
        if (ownShip != null && !ownShip.isBlank()) b.append(" · 本船 ").append(ownShip);
        if (kind == RcwsStationKind.POD) b.append(" · 从雷达座进入");
        return b.toString();
    }

    /** Mode-cell label: action plus its state word ("锁定 船", "激光 照射", "近炸 关", "热像 黑热"). */
    public static String mode(RcwsAction action, boolean on, boolean blackHot) {
        if (action == null) return "";
        String state;
        switch (action) {
            case LOCK -> state = on ? "船" : "关";
            case LASER -> state = on ? "照射" : "关";
            case PROX -> state = on ? "开" : "关";
            case THERMAL -> state = on ? (blackHot ? "黑热" : "白热") : "关";
            default -> state = on ? "开" : "关";
        }
        return action.label + " " + state;
    }

    /** Four IFF cells: typed digits while editing, otherwise the set code, "-" for empty. */
    public static char[] iffCells(String typed, int code, boolean editing) {
        char[] out = {'-', '-', '-', '-'};
        String src;
        if (editing) src = typed == null ? "" : typed;
        else src = code > 0 ? String.format(Locale.ROOT, "%04d", Math.floorMod(code, 10000)) : "";
        for (int i = 0; i < 4 && i < src.length(); i++) {
            char c = src.charAt(i);
            out[i] = c >= '0' && c <= '9' ? c : '-';
        }
        return out;
    }

    /** IFF text field to a code; blank or junk is 0 (no code). */
    public static int parseIff(String text) {
        if (text == null) return 0;
        String t = text.trim();
        if (t.isEmpty() || t.length() > 4) return 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c < '0' || c > '9') return 0;
        }
        return Integer.parseInt(t);
    }

    public static String sens(float sens) {
        return String.format(Locale.ROOT, "%.2f", RcwsFeel.sanitizeSens(sens));
    }

    /** The slew keycap: "WASD" for single-character bindings, otherwise "up/left/down/right". */
    public static String slewCap(String up, String left, String down, String right) {
        String[] k = {up, left, down, right};
        boolean single = true;
        for (String s : k) {
            if (s == null || s.length() != 1) single = false;
        }
        if (single) return up + left + down + right;
        StringBuilder b = new StringBuilder();
        for (String s : k) {
            if (b.length() > 0) b.append('/');
            b.append(s == null || s.isEmpty() ? "?" : s);
        }
        return b.toString();
    }
}
