package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNatoCatalog;
import com.yourname.radaraddon.radionet.RadioNatoType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * APP-6 兵牌：框形按归属，框内按功能表。顶层类，禁止塞进 Screen / EventBus。
 */
public final class RadioNatoSymbology {

    public static final int COL_HOSTILE = 0xFFE02020;
    public static final int COL_FRIEND = 0xFF3D8BFF;
    public static final int COL_UNKNOWN = 0xFFE8A830;
    public static final int COL_NEUTRAL = 0xFF3CFF6A;

    private RadioNatoSymbology() {}

    public static int color(byte affiliation) {
        return switch (affiliation) {
            case RadioMarkSnap.AFF_FRIEND -> COL_FRIEND;
            case RadioMarkSnap.AFF_UNKNOWN -> COL_UNKNOWN;
            case RadioMarkSnap.AFF_NEUTRAL -> COL_NEUTRAL;
            default -> COL_HOSTILE;
        };
    }

    public static byte functionFromPhrases(String csv) {
        if (csv == null || csv.isBlank()) return RadioMarkSnap.FN_UNKNOWN;
        byte last = RadioMarkSnap.FN_UNKNOWN;
        for (String part : csv.split(",")) {
            String id = part.trim();
            byte f = switch (id) {
                case "inf", "exp" -> RadioMarkSnap.FN_INF;
                case "arm" -> RadioMarkSnap.FN_ARMOR;
                case "arty" -> RadioMarkSnap.FN_ARTY;
                case "shp" -> RadioMarkSnap.FN_SHIP;
                case "bkr" -> RadioMarkSnap.FN_BUNKER;
                case "cnv" -> RadioMarkSnap.FN_CONVOY;
                case "cas", "airi" -> RadioMarkSnap.FN_AIR_FW;
                case "lzr" -> RadioMarkSnap.FN_LASER;
                default -> -1;
            };
            if (f >= 0) last = f;
        }
        return last;
    }

    public static void drawMark(GuiGraphics g, Font font, int cx, int cy, RadioMarkSnap m, int radius) {
        if (g == null || m == null) return;
        byte aff = m.affiliation;
        byte fn = m.function;
        if (aff == 0 && fn == 0 && m.source == RadioMarkSnap.SRC_WALKIE) {
            aff = RadioMarkSnap.AFF_HOSTILE;
        }
        if (m.source == RadioMarkSnap.SRC_LASER && fn == RadioMarkSnap.FN_UNKNOWN) {
            fn = RadioMarkSnap.FN_LASER;
            if (aff == RadioMarkSnap.AFF_HOSTILE) aff = RadioMarkSnap.AFF_UNKNOWN;
        }
        drawSymbol(g, font, cx, cy, aff, fn, m.code <= 0 ? "" : m.code < 10 ? "0" + m.code : Integer.toString(m.code),
                m.source == RadioMarkSnap.SRC_LASER && m.code > 0 ? "L" : null, radius);
    }

    public static void drawStation(GuiGraphics g, Font font, int cx, int cy, String label, int radius) {
        drawSymbol(g, font, cx, cy, RadioMarkSnap.AFF_FRIEND, RadioMarkSnap.FN_C2, label, null, radius);
    }

    public static void drawOwnship(GuiGraphics g, int cx, int cy, float yawDeg) {
        int col = COL_NEUTRAL;
        int glow = 0xAA3CFF6A;
        double rad = Math.toRadians(yawDeg);
        double fx = -Math.sin(rad);
        double fy = Math.cos(rad);
        double px = -fy;
        double py = fx;
        int tipX = cx + (int) (fx * 26);
        int tipY = cy + (int) (fy * 26);
        int lX = cx - (int) (fx * 10) + (int) (px * 14);
        int lY = cy - (int) (fy * 10) + (int) (py * 14);
        int rX = cx - (int) (fx * 10) - (int) (px * 14);
        int rY = cy - (int) (fy * 10) - (int) (py * 14);
        RadioCopChrome.thickLine(g, tipX, tipY, lX, lY, 3, glow);
        RadioCopChrome.thickLine(g, tipX, tipY, rX, rY, 3, glow);
        RadioCopChrome.thickLine(g, tipX, tipY, lX, lY, 2, col);
        RadioCopChrome.thickLine(g, tipX, tipY, rX, rY, 2, col);
        RadioCopChrome.thickLine(g, lX, lY, rX, rY, 1, 0xCC1A8038);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, col);
    }

    public static void drawLegend(GuiGraphics g, Font font, int x, int y) {
        int px = x;
        drawSymbol(g, font, px + 6, y + 6, RadioMarkSnap.AFF_HOSTILE, RadioMarkSnap.FN_INF, "", null, 5);
        g.drawString(font, "敌", px + 14, y + 2, 0xFFECEFF1, false);
        px += 32;
        drawSymbol(g, font, px + 6, y + 6, RadioMarkSnap.AFF_FRIEND, RadioMarkSnap.FN_C2, "", null, 5);
        g.drawString(font, "友", px + 14, y + 2, 0xFFECEFF1, false);
        px += 28;
        drawSymbol(g, font, px + 6, y + 6, RadioMarkSnap.AFF_NEUTRAL, RadioMarkSnap.FN_INF, "", null, 5);
        g.drawString(font, "中", px + 14, y + 2, 0xFFECEFF1, false);
        px += 28;
        drawSymbol(g, font, px + 6, y + 6, RadioMarkSnap.AFF_UNKNOWN, RadioMarkSnap.FN_LASER, "", null, 5);
        g.drawString(font, "未知", px + 14, y + 2, 0xFFECEFF1, false);
    }

    public static void drawSymbol(GuiGraphics g, Font font, int cx, int cy, byte affiliation, byte function,
                                   String tag, String extra) {
        drawSymbol(g, font, cx, cy, affiliation, function, tag, extra, 18);
    }

    public static void drawSymbol(GuiGraphics g, Font font, int cx, int cy, byte affiliation, byte function,
                                   String tag, String extra, int r) {
        int col = color(affiliation);
        boolean gunship = affiliation == RadioMarkSnap.AFF_FRIEND && function == RadioMarkSnap.FN_RW_A;
        if (gunship) friendlyAirFrame(g, cx, cy, r, col);
        else drawFrame(g, cx, cy, affiliation, r);
        RadioNatoGlyph glyph = new RadioNatoGlyph(g, cx, cy, affiliation, r, gunship);
        if (gunship && r >= 9) {
            int s = Math.max(5, r * 2 / 3);
            rotary(glyph, cx, cy + r * 2 / 5, s, col, Math.max(2, s / 2));
            glyph.letters(font, cy - r / 3, "A", col);
        } else drawFunction(glyph, font, cx, cy, function, col, r);
        if (font == null) return;
        if (validLabel(tag)) g.drawString(font, tag, cx + r + 3, cy - 4, 0xFFECEFF1, false);
        if (validLabel(extra)) g.drawString(font, extra, cx + r + 3, cy + 6, 0xFF98A2AA, false);
    }

    public static String displayLabel(String value) {
        return validLabel(value) ? value : "";
    }

    private static boolean validLabel(String value) {
        return value != null && !value.isBlank() && !value.contains("??") && value.indexOf('\uFFFD') < 0;
    }

    static void drawFrame(GuiGraphics g, int cx, int cy, byte aff, int r) {
        int col = color(aff), dark = 0xF0101316;
        if (aff == RadioMarkSnap.AFF_FRIEND || aff == RadioMarkSnap.AFF_NEUTRAL) {
            int h = aff == RadioMarkSnap.AFF_FRIEND ? 3 * r / 4 : r;
            g.fill(cx - r - 1, cy - h - 1, cx + r + 2, cy + h + 2, dark);
            g.renderOutline(cx - r, cy - h, 2 * r + 1, 2 * h + 1, col);
            return;
        }
        // All three layers follow the same contour, including the dark one-pixel backing.
        for (int y = -r - 1; y <= r + 1; y++) {
            int d = Math.abs(y);
            int outer = span(aff, r + 1, d);
            g.fill(cx - outer, cy + y, cx + outer + 1, cy + y + 1, dark);
            if (d > r) continue;
            int edge = span(aff, r, d);
            int inside = Math.min(edge - 1, span(aff, r, d + 1));
            g.fill(cx - edge, cy + y, cx - inside, cy + y + 1, col);
            if (edge > 0) g.fill(cx + Math.max(1, inside + 1), cy + y, cx + edge + 1, cy + y + 1, col);
        }
    }

    private static int span(byte aff, int r, int d) {
        if (d > r) return -1;
        if (aff != RadioMarkSnap.AFF_UNKNOWN) return r - d;
        // Union of the four round lobes of the unknown affiliation.
        int offset = r / 2, radius = r - offset;
        int vertical = (int)Math.round(Math.sqrt(radius * radius - (d - offset) * (d - offset)));
        if (d > radius) return vertical;
        return Math.max(vertical, offset + (int)Math.round(Math.sqrt(radius * radius - d * d)));
    }

    // The friendly air frame is open at the bottom. Keep the map out of the glyph.
    private static void friendlyAirFrame(GuiGraphics g, int cx, int cy, int r, int col) {
        int last = -1;
        for (int row = 0; row <= r; row++) {
            double dy = Math.max(0, r - row - 0.5);
            int span = (int)Math.round(Math.sqrt(r * r - dy * dy));
            int y = cy - r + row;
            int edge = Math.min(span, last + 1);
            if (edge > 0) g.fill(cx - edge + 1, y, cx + edge, y + 1, 0xF0050810);
            g.fill(cx - span, y, cx - edge + 1, y + 1, col);
            g.fill(cx + Math.max(1, edge), y, cx + span + 1, y + 1, col);
            last = span;
        }
        g.fill(cx - r + 1, cy + 1, cx + r, cy + r, 0xF0050810);
        g.fill(cx - r, cy + 1, cx - r + 1, cy + r, col);
        g.fill(cx + r, cy + 1, cx + r + 1, cy + r, col);
    }

    private static void drawFunction(RadioNatoGlyph g, Font font, int cx, int cy, byte fn, int col, int r) {
        int code = fn & 0xFF;
        int s = Math.max(2, r / 2);
        switch (code) {
            case RadioMarkSnap.FN_INF & 0xFF -> crossed(g, cx, cy, s, col);
            case RadioMarkSnap.FN_INF_L & 0xFF -> {
                crossed(g, cx, cy, s, col);
                g.letters(font, cy + s - 1, "L", col);
            }
            case RadioMarkSnap.FN_INF_MOT & 0xFF -> {
                crossed(g, cx, cy, s, col);
                motor(g, cx, cy, s, col);
            }
            case RadioMarkSnap.FN_INF_MTN & 0xFF -> {
                crossed(g, cx, cy, s, col);
                mountain(g, cx, cy + s - 1, col);
            }
            case RadioMarkSnap.FN_INF_ABN & 0xFF -> {
                crossed(g, cx, cy, s, col);
                waves(g, cx, cy + s, s, col);
            }
            case RadioMarkSnap.FN_INF_AASLT & 0xFF -> {
                crossed(g, cx, cy, s, col);
                airV(g, cx, cy - s + 1, s, col);
            }
            case RadioMarkSnap.FN_INF_MECH & 0xFF -> {
                crossed(g, cx, cy, s, col);
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
            }
            case RadioMarkSnap.FN_INF_NAV & 0xFF -> {
                crossed(g, cx, cy, s, col);
                anchor(g, cx, cy, s, col);
            }
            case RadioMarkSnap.FN_INF_IFV & 0xFF -> {
                crossed(g, cx, cy, s, col);
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                gun(g, cx, cy, s, col);
            }
            case RadioMarkSnap.FN_INF_ARC & 0xFF -> {
                crossed(g, cx, cy, s, col);
                ski(g, cx, cy + s - 1, s, col);
            }
            case RadioMarkSnap.FN_AT & 0xFF -> antiArmor(g, cx, cy, s, col);
            case RadioMarkSnap.FN_ARMOR & 0xFF -> oval(g, cx, cy, s, Math.max(2, s / 2), col);
            case RadioMarkSnap.FN_ARMOR_AMPH & 0xFF -> {
                oval(g, cx, cy - 1, s, Math.max(2, s / 2), col);
                waves(g, cx, cy + s, s, col);
            }
            case RadioMarkSnap.FN_ARMOR_AMPH_REC & 0xFF -> {
                oval(g, cx, cy - 2, s, Math.max(2, s / 2), col);
                waves(g, cx, cy + s - 2, s, col);
                wrench(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_TRACK_REC & 0xFF -> {
                oval(g, cx, cy - 1, s, Math.max(2, s / 2), col);
                wrench(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_WHEEL_ARM & 0xFF -> {
                oval(g, cx, cy - 2, s, Math.max(2, s / 2), col);
                wheels(g, cx, cy + s / 2 + 1, s, col);
            }
            case RadioMarkSnap.FN_WHEEL_ARM_REC & 0xFF -> {
                oval(g, cx, cy - 3, s, Math.max(2, s / 2), col);
                wheels(g, cx, cy + 2, s, col);
                wrench(g, cx, cy + s / 2 + 2, s, col);
            }
            case RadioMarkSnap.FN_WHEEL_ARM_AMPH & 0xFF -> {
                oval(g, cx, cy - 3, s, Math.max(2, s / 2), col);
                wheels(g, cx, cy + 1, s, col);
                waves(g, cx, cy + s, s, col);
            }
            case RadioMarkSnap.FN_WHEEL_ARM_AMPH_REC & 0xFF -> {
                oval(g, cx, cy - 4, s, Math.max(2, s / 2), col);
                wheels(g, cx, cy, s, col);
                waves(g, cx, cy + s - 1, s, col);
                wrench(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_AD & 0xFF -> dome(g, cx, cy, s, col);
            case RadioMarkSnap.FN_AD_GUN & 0xFF -> {
                dome(g, cx, cy, s, col);
                line(g, cx, cy - s, cx, cy + s / 3, col);
            }
            case RadioMarkSnap.FN_AD_MSL & 0xFF -> {
                dome(g, cx, cy, s, col);
                mslArc(g, cx, cy, s, col);
            }
            case RadioMarkSnap.FN_HIMAD & 0xFF -> {
                dome(g, cx, cy - 2, s, col);
                mslArc(g, cx, cy - 2, s, col);
                line(g, cx - 2, cy + 3, cx + 2, cy + 3, col);
            }
            case RadioMarkSnap.FN_AD_COMP & 0xFF -> {
                dome(g, cx, cy, s, col);
                mslArc(g, cx, cy, s, col);
                line(g, cx, cy - s, cx, cy, col);
            }
            case RadioMarkSnap.FN_AD_TGT & 0xFF -> {
                dome(g, cx, cy, s, col);
                lightning(g, cx, cy - s / 3, s, col);
            }
            case RadioMarkSnap.FN_TMD & 0xFF -> {
                dome(g, cx, cy - 2, s, col);
                mslArc(g, cx, cy - 2, s, col);
                line(g, cx - 2, cy + 3, cx, cy + 5, col);
                line(g, cx + 2, cy + 3, cx, cy + 5, col);
            }
            case RadioMarkSnap.FN_AIR & 0xFF, RadioMarkSnap.FN_AIR_RW & 0xFF -> rotary(g, cx, cy, s, col);
            case RadioMarkSnap.FN_AIR_FW & 0xFF -> propeller(g, cx, cy, s, col);
            case RadioMarkSnap.FN_FW_U & 0xFF -> {
                propeller(g, cx, cy, s, col);
                g.letters(font, cy - s + 1, "U", col);
            }
            case RadioMarkSnap.FN_FW_A & 0xFF -> {
                propeller(g, cx, cy, s, col);
                g.letters(font, cy - s + 1, "A", col);
            }
            case RadioMarkSnap.FN_FW_R & 0xFF -> {
                propeller(g, cx, cy, s, col);
                g.letters(font, cy - s + 1, "R", col);
            }
            case RadioMarkSnap.FN_RW_A & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s + 1, "A", col);
            }
            case RadioMarkSnap.FN_RW_R & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s + 1, "R", col);
            }
            case RadioMarkSnap.FN_RW_CAV & 0xFF -> rotary(g, cx, cy, s, col);
            case RadioMarkSnap.FN_RW_ASW & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s, "ASW", col);
            }
            case RadioMarkSnap.FN_RW_U & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s + 1, "U", col);
            }
            case RadioMarkSnap.FN_RW_UL & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s, "UL", col);
            }
            case RadioMarkSnap.FN_RW_UM & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s, "UM", col);
            }
            case RadioMarkSnap.FN_RW_UH & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s, "UH", col);
            }
            case RadioMarkSnap.FN_RW_C2 & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s, "C2", col);
            }
            case RadioMarkSnap.FN_RW_MED & 0xFF -> {
                rotary(g, cx, cy, s, col);
                medCross(g, cx, cy - s, s / 2, col);
            }
            case RadioMarkSnap.FN_RW_MCM & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s, "MCM", col);
            }
            case RadioMarkSnap.FN_RW_SAR & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy - s, "SAR", col);
            }
            case RadioMarkSnap.FN_RW_COMP & 0xFF -> rotaryCross(g, cx, cy, s, col);
            case RadioMarkSnap.FN_VSTOL & 0xFF -> {
                propeller(g, cx, cy, s, col);
                g.letters(font, cy, "VT", col);
            }
            case RadioMarkSnap.FN_UAV & 0xFF -> uavV(g, cx, cy, s, col);
            case RadioMarkSnap.FN_UAV_FW & 0xFF -> {
                propeller(g, cx, cy, s, col);
                uavV(g, cx, cy, Math.max(3, s / 2), col);
            }
            case RadioMarkSnap.FN_UAV_RW & 0xFF -> {
                rotary(g, cx, cy, s, col);
                uavV(g, cx, cy, Math.max(3, s / 2), col);
            }
            case RadioMarkSnap.FN_ENGR & 0xFF -> bridge(g, cx, cy, s, col);
            case RadioMarkSnap.FN_ENGR_BR & 0xFF -> {
                bridge(g, cx, cy, s, col);
                g.fill(cx - s, cy - s / 2, cx + s + 1, cy - s / 2 + 1, col);
            }
            case RadioMarkSnap.FN_ENGR_CBT & 0xFF -> {
                bridge(g, cx, cy, s, col);
                g.letters(font, cy - s, "CBT", col);
            }
            case RadioMarkSnap.FN_ENGR_CONST & 0xFF -> {
                bridge(g, cx, cy, s, col);
                g.letters(font, cy - s, "CST", col);
            }
            case RadioMarkSnap.FN_ENGR_DIV & 0xFF -> {
                bridge(g, cx, cy, s, col);
                g.fill(cx - 2, cy - s, cx + 3, cy - s / 3, col);
            }
            case RadioMarkSnap.FN_ENGR_DRL & 0xFF -> {
                bridge(g, cx, cy, s, col);
                line(g, cx - s / 2, cy - s, cx + s / 2, cy - s / 3, col);
                line(g, cx + s / 2, cy - s, cx - s / 2, cy - s / 3, col);
            }
            case RadioMarkSnap.FN_ENGR_NAV & 0xFF -> {
                bridge(g, cx, cy, s, col);
                anchor(g, cx, cy - s / 2, Math.max(3, s / 2), col);
            }
            case RadioMarkSnap.FN_ENGR_TOPO & 0xFF -> {
                bridge(g, cx, cy, s, col);
                mountain(g, cx, cy - s / 2, col);
            }
            case RadioMarkSnap.FN_ARTY & 0xFF -> g.fill(cx - 2, cy - 2, cx + 3, cy + 3, col);
            case RadioMarkSnap.FN_ARTY_SP & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                g.fill(cx - 2, cy - 2, cx + 3, cy + 3, col);
            }
            case RadioMarkSnap.FN_ARTY_AMPH & 0xFF -> {
                waves(g, cx, cy, s, col);
                g.fill(cx - 2, cy - 2, cx + 3, cy + 3, col);
            }
            case RadioMarkSnap.FN_RKT & 0xFF -> caret(g, cx, cy, s, col, false);
            case RadioMarkSnap.FN_RKT_SP & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                caret(g, cx, cy, s / 2, col, false);
            }
            case RadioMarkSnap.FN_RKT_TRK & 0xFF -> {
                caret(g, cx, cy - 2, s, col, false);
                wheels(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_RKT_TOW & 0xFF -> {
                caret(g, cx, cy - 2, s, col, false);
                tow(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_MRL & 0xFF -> caret(g, cx, cy, s, col, true);
            case RadioMarkSnap.FN_MRL_SP & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                caret(g, cx, cy, s / 2, col, true);
            }
            case RadioMarkSnap.FN_MRL_TRK & 0xFF -> {
                caret(g, cx, cy - 2, s, col, true);
                wheels(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_MRL_TOW & 0xFF -> {
                caret(g, cx, cy - 2, s, col, true);
                tow(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_SURVEY & 0xFF -> survey(g, cx, cy, s, col);
            case RadioMarkSnap.FN_MET & 0xFF -> g.letters(font, cy, "MET", col);
            case RadioMarkSnap.FN_TA & 0xFF -> {
                g.fill(cx - 2, cy - 2, cx + 3, cy + 3, col);
                g.letters(font, cy + s - 1, "TA", col);
            }
            case RadioMarkSnap.FN_SOUND & 0xFF -> {
                g.fill(cx - s, cy, cx + s + 1, cy + 2, col);
                g.letters(font, cy - s / 2, "S", col);
            }
            case RadioMarkSnap.FN_OPT & 0xFF -> g.letters(font, cy, "OPT", col);
            case RadioMarkSnap.FN_RADAR_TA & 0xFF -> lightning(g, cx, cy, s, col);
            case RadioMarkSnap.FN_FIST & 0xFF -> {
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
            }
            case RadioMarkSnap.FN_FIST_TRK & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
            }
            case RadioMarkSnap.FN_ANGLICO & 0xFF -> {
                rotary(g, cx, cy, s, col);
                anchor(g, cx, cy - s / 2, Math.max(3, s / 2), col);
            }
            case RadioMarkSnap.FN_MORTAR & 0xFF -> mortar(g, cx, cy, s, col);
            case RadioMarkSnap.FN_MORTAR_SP & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                mortar(g, cx, cy, s / 2, col);
            }
            case RadioMarkSnap.FN_MORTAR_TOW & 0xFF -> {
                mortar(g, cx, cy - 2, s, col);
                tow(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_MORTAR_AMPH & 0xFF -> {
                mortar(g, cx, cy - 2, s, col);
                waves(g, cx, cy + s, s, col);
            }
            case RadioMarkSnap.FN_CAV & 0xFF -> line(g, cx - s, cy + s, cx + s, cy - s, col);
            case RadioMarkSnap.FN_CAV_ARM & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
            }
            case RadioMarkSnap.FN_CAV_AMPH & 0xFF -> {
                waves(g, cx, cy, s, col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
            }
            case RadioMarkSnap.FN_CAV_D & 0xFF -> {
                waves(g, cx, cy, s, col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                g.letters(font, cy - s / 2, "D", col);
            }
            case RadioMarkSnap.FN_CAV_F & 0xFF -> {
                waves(g, cx, cy, s, col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                g.letters(font, cy - s / 2, "F", col);
            }
            case RadioMarkSnap.FN_CAV_WHEEL & 0xFF -> {
                oval(g, cx, cy - 2, s, Math.max(2, s / 2), col);
                wheels(g, cx, cy + s / 2, s, col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
            }
            case RadioMarkSnap.FN_LAR & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                g.letters(font, cy + s - 1, "L", col);
            }
            case RadioMarkSnap.FN_LRS & 0xFF -> g.letters(font, cy, "LRS", col);
            case RadioMarkSnap.FN_SSM & 0xFF -> ssm(g, cx, cy, s, col);
            case RadioMarkSnap.FN_SSM_T & 0xFF -> {
                ssm(g, cx, cy, s, col);
                g.letters(font, cy + s - 1, "T", col);
            }
            case RadioMarkSnap.FN_SSM_S & 0xFF -> {
                ssm(g, cx, cy, s, col);
                g.letters(font, cy + s - 1, "S", col);
            }
            case RadioMarkSnap.FN_SEC & 0xFF -> g.letters(font, cy, "SEC", col);
            case RadioMarkSnap.FN_SEC_RIV & 0xFF -> {
                g.letters(font, cy - 2, "SEC", col);
                waves(g, cx, cy + s, s, col);
            }
            case RadioMarkSnap.FN_SEC_RR & 0xFF -> {
                g.letters(font, cy - 2, "SEC", col);
                tow(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_SEC_AV & 0xFF -> {
                rotary(g, cx, cy, s, col);
                g.letters(font, cy, "SEC", col);
            }
            case RadioMarkSnap.FN_NBC & 0xFF -> retorts(g, cx, cy, s, col);
            case RadioMarkSnap.FN_NBC_D & 0xFF -> {
                retorts(g, cx, cy, s, col);
                g.letters(font, cy - s, "D", col);
            }
            case RadioMarkSnap.FN_CHEM & 0xFF -> {
                retorts(g, cx, cy, s, col);
                g.letters(font, cy - s, "C", col);
            }
            case RadioMarkSnap.FN_CHEM_SD & 0xFF -> {
                retorts(g, cx, cy, s, col);
                g.letters(font, cy - s, "SD", col);
            }
            case RadioMarkSnap.FN_CHEM_S & 0xFF -> {
                retorts(g, cx, cy, s, col);
                g.letters(font, cy - s, "S", col);
            }
            case RadioMarkSnap.FN_CHEM_R & 0xFF -> {
                retorts(g, cx, cy, s, col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                g.letters(font, cy - s, "C", col);
            }
            case RadioMarkSnap.FN_CHEM_RW & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                wheels(g, cx, cy + s / 2, s, col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                g.letters(font, cy - s, "C", col);
            }
            case RadioMarkSnap.FN_NUC & 0xFF -> {
                retorts(g, cx, cy, s, col);
                g.letters(font, cy - s, "N", col);
            }
            case RadioMarkSnap.FN_BIO & 0xFF -> {
                retorts(g, cx, cy, s, col);
                g.letters(font, cy - s, "B", col);
            }
            case RadioMarkSnap.FN_BIO_MOT & 0xFF -> {
                retorts(g, cx, cy, s, col);
                motor(g, cx, cy, s, col);
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                g.letters(font, cy - s, "B", col);
            }
            case RadioMarkSnap.FN_MI & 0xFF -> g.letters(font, cy, "MI", col);
            case RadioMarkSnap.FN_MI_AE & 0xFF -> {
                uavV(g, cx, cy - 2, s, col);
                g.letters(font, cy + s - 1, "MI", col);
            }
            case RadioMarkSnap.FN_MI_SIG & 0xFF -> {
                lightning(g, cx, cy - 2, s, col);
                g.letters(font, cy + s - 1, "MI", col);
            }
            case RadioMarkSnap.FN_CI & 0xFF -> g.letters(font, cy, "CI", col);
            case RadioMarkSnap.FN_MI_GSR & 0xFF -> {
                lightning(g, cx, cy - 2, s, col);
                g.letters(font, cy + s - 1, "MI", col);
            }
            case RadioMarkSnap.FN_MI_SNS & 0xFF -> {
                g.fill(cx - s, cy + s / 3, cx + s + 1, cy + s / 3 + 2, col);
                g.letters(font, cy, "MI", col);
            }
            case RadioMarkSnap.FN_MI_SCM & 0xFF -> g.letters(font, cy, "SCM", col);
            case RadioMarkSnap.FN_MI_GSM & 0xFF -> g.letters(font, cy, "GSM", col);
            case RadioMarkSnap.FN_MI_MET & 0xFF -> g.letters(font, cy, "MET", col);
            case RadioMarkSnap.FN_MI_OPS & 0xFF -> g.letters(font, cy, "OPS", col);
            case RadioMarkSnap.FN_MI_TE & 0xFF -> g.letters(font, cy, "TE", col);
            case RadioMarkSnap.FN_JIC & 0xFF -> g.letters(font, cy, "JIC", col);
            case RadioMarkSnap.FN_EW & 0xFF -> g.letters(font, cy, "EW", col);
            case RadioMarkSnap.FN_EW_WHEEL & 0xFF -> {
                oval(g, cx, cy, s, Math.max(2, s / 2), col);
                wheels(g, cx, cy + s / 2, s, col);
                g.letters(font, cy - 2, "EW", col);
            }
            case RadioMarkSnap.FN_EW_DF & 0xFF -> {
                g.letters(font, cy + 2, "EW", col);
                line(g, cx, cy - s, cx - s / 2, cy, col);
                line(g, cx, cy - s, cx + s / 2, cy, col);
            }
            case RadioMarkSnap.FN_EW_INT & 0xFF -> {
                g.letters(font, cy - 2, "EW", col);
                airV(g, cx, cy + s / 2, s, col);
            }
            case RadioMarkSnap.FN_EW_JAM & 0xFF -> {
                waves(g, cx, cy - s / 2, s, col);
                g.letters(font, cy + s / 3, "EW", col);
            }
            case RadioMarkSnap.FN_EW_THE & 0xFF, RadioMarkSnap.FN_EW_CORPS & 0xFF -> {
                g.letters(font, cy, "EW", col);
                line(g, cx - s, cy - s / 2, cx - s / 2, cy, col);
                line(g, cx - s, cy + s / 2, cx - s / 2, cy, col);
            }
            case RadioMarkSnap.FN_SIG & 0xFF -> {
                line(g, cx - s, cy + s, cx + s, cy - s, col);
                lightning(g, cx, cy, s, col);
            }
            case RadioMarkSnap.FN_MED & 0xFF -> medCross(g, cx, cy, s, col);
            case RadioMarkSnap.FN_SUPPLY & 0xFF -> g.fill(cx - s, cy, cx + s + 1, cy + 2, col);
            case RadioMarkSnap.FN_TRANS & 0xFF -> transWheel(g, cx, cy, s, col);
            case RadioMarkSnap.FN_MAINT & 0xFF -> wrench(g, cx, cy, s, col);
            case RadioMarkSnap.FN_SHIP & 0xFF -> {
                g.fill(cx - s, cy + s / 2, cx + s + 1, cy + s / 2 + 2, col);
                line(g, cx - s + 1, cy + s / 2, cx, cy - s / 2, col);
                line(g, cx + s - 1, cy + s / 2, cx, cy - s / 2, col);
            }
            case RadioMarkSnap.FN_BUNKER & 0xFF -> {
                square(g, cx, cy + 1, Math.max(3, s - 1), col);
                line(g, cx - s, cy, cx, cy - s, col);
                line(g, cx + s, cy, cx, cy - s, col);
            }
            case RadioMarkSnap.FN_CONVOY & 0xFF -> {
                g.fill(cx - s, cy - 2, cx - 1, cy + 3, col);
                g.fill(cx + 1, cy - 2, cx + s, cy + 3, col);
            }
            case RadioMarkSnap.FN_C2 & 0xFF -> {
                line(g, cx - s, cy + s / 2, cx - s / 3, cy - s, col);
                line(g, cx - s / 3, cy - s, cx + s / 3, cy + s / 2, col);
                line(g, cx + s / 3, cy + s / 2, cx + s, cy - s / 2, col);
            }
            case RadioMarkSnap.FN_LASER & 0xFF -> {
                g.fill(cx, cy - s, cx + 2, cy + s, col);
                g.fill(cx - s / 2, cy, cx + s / 2 + 2, cy + 2, col);
            }
            default -> {
                RadioNatoType t = RadioNatoCatalog.byFn(fn);
                if (t != null) g.letters(font, cy, t.zh.length() <= 2 ? t.zh : "·", col);
            }
        }
    }

    private static void crossed(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        line(g, cx - s, cy - s, cx + s, cy + s, col);
        line(g, cx + s, cy - s, cx - s, cy + s, col);
    }

    private static void antiArmor(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        line(g, cx - s, cy - s / 2, cx, cy + s, col);
        line(g, cx + s, cy - s / 2, cx, cy + s, col);
    }

    private static void dome(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        int rr = Math.max(3, s);
        int base = cy + s / 3;
        for (int i = 0; i <= rr; i++) {
            int span = (int) Math.round(Math.sqrt(Math.max(0, rr * rr - i * i)) * 0.9);
            g.fill(cx - span, base - i, cx - span + 1, base - i + 1, col);
            g.fill(cx + span, base - i, cx + span + 1, base - i + 1, col);
        }
        g.fill(cx - rr, base, cx + rr + 1, base + 1, col);
    }

    private static void mslArc(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        int top = cy - s + 1;
        line(g, cx - s / 3, cy, cx - s / 3, top + 2, col);
        line(g, cx + s / 3, cy, cx + s / 3, top + 2, col);
        g.fill(cx - s / 3, top, cx + s / 3 + 1, top + 2, col);
    }

    private static void rotary(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        rotary(g, cx, cy, s, col, 0);
    }

    private static void rotary(RadioNatoGlyph g, int cx, int cy, int s, int col, int closedHeight) {
        int h = closedHeight > 0 ? closedHeight : s / 3;
        for (int side = -1; side <= 1; side += 2) {
            int x = cx + side * s;
            line(g, x, cy - h, cx, cy, col);
            line(g, x, cy + h, cx, cy, col);
            if (closedHeight > 0) g.fill(x, cy - h, x + 1, cy + h + 1, col);
        }
        if (closedHeight > 0) g.fill(cx - 1, cy, cx + 2, cy + 1, col);
        else g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
    }

    private static void rotaryCross(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        rotary(g, cx, cy, s, col);
        line(g, cx, cy - s, cx, cy + s, col);
        line(g, cx - s, cy, cx + s, cy, col);
    }

    private static void propeller(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        oval(g, cx - s / 2, cy, Math.max(3, s / 2), Math.max(2, s / 3), col);
        oval(g, cx + s / 2, cy, Math.max(3, s / 2), Math.max(2, s / 3), col);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
    }

    private static void uavV(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        line(g, cx - s, cy - s / 2, cx, cy + s / 2, col);
        line(g, cx + s, cy - s / 2, cx, cy + s / 2, col);
    }

    private static void airV(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        line(g, cx - s / 2, cy + s / 3, cx, cy - s / 3, col);
        line(g, cx + s / 2, cy + s / 3, cx, cy - s / 3, col);
    }

    private static void waves(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        for (int i = -2; i <= 2; i++) {
            int x = cx + i * Math.max(2, s / 3);
            int y = cy + ((i & 1) == 0 ? 0 : 2);
            g.fill(x - 1, y, x + 2, y + 2, col);
        }
    }

    private static void wheels(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        for (int i = -1; i <= 1; i++) {
            int x = cx + i * Math.max(3, s / 2);
            g.fill(x - 1, cy, x + 2, cy + 3, col);
        }
    }

    private static void tow(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx - s, cy, cx + s + 1, cy + 2, col);
        g.fill(cx - s, cy - 1, cx - s + 2, cy + 3, col);
        g.fill(cx + s - 1, cy - 1, cx + s + 1, cy + 3, col);
    }

    private static void wrench(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx - s, cy, cx + s + 1, cy + 2, col);
        g.fill(cx - s, cy - 2, cx - s + 2, cy + 4, col);
        g.fill(cx + s - 1, cy - 2, cx + s + 1, cy + 4, col);
    }

    private static void anchor(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx, cy - s, cx + 2, cy + s / 2, col);
        g.fill(cx - 2, cy - s, cx + 4, cy - s + 2, col);
        line(g, cx - s / 2, cy + s / 3, cx, cy + s / 2, col);
        line(g, cx + s / 2, cy + s / 3, cx, cy + s / 2, col);
    }

    private static void lightning(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        line(g, cx, cy - s, cx + s / 3, cy, col);
        line(g, cx + s / 3, cy, cx - s / 3, cy, col);
        line(g, cx - s / 3, cy, cx, cy + s, col);
    }

    private static void mountain(RadioNatoGlyph g, int cx, int cy, int col) {
        line(g, cx - 4, cy + 3, cx, cy - 4, col);
        line(g, cx + 4, cy + 3, cx, cy - 4, col);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
    }

    private static void motor(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx, cy - s, cx + 2, cy + s, col);
    }

    private static void gun(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx, cy - s, cx + 2, cy + s, col);
    }

    private static void ski(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx - s / 2, cy, cx + s / 2 + 1, cy + 2, col);
    }

    private static void bridge(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx - s, cy + s / 3, cx + s + 1, cy + s / 3 + 2, col);
        g.fill(cx - s, cy - s / 3, cx - s + 2, cy + s / 3 + 2, col);
        g.fill(cx + s - 1, cy - s / 3, cx + s + 1, cy + s / 3 + 2, col);
    }

    private static void caret(RadioNatoGlyph g, int cx, int cy, int s, int col, boolean dual) {
        line(g, cx - s / 2, cy + s / 3, cx, cy - s / 2, col);
        line(g, cx + s / 2, cy + s / 3, cx, cy - s / 2, col);
        if (dual) {
            line(g, cx - s / 2, cy + s / 2, cx, cy - s / 6, col);
            line(g, cx + s / 2, cy + s / 2, cx, cy - s / 6, col);
        }
    }

    private static void survey(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        line(g, cx, cy + s, cx, cy - s, col);
        line(g, cx, cy - s, cx + s / 2, cy - s / 4, col);
        line(g, cx, cy - s / 4, cx + s / 2, cy + s / 4, col);
    }

    private static void mortar(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        oval(g, cx, cy + s / 3, Math.max(2, s / 3), Math.max(2, s / 4), col);
        line(g, cx, cy + s / 3, cx, cy - s, col);
        g.fill(cx - 1, cy - s, cx + 2, cy - s + 3, col);
    }

    private static void ssm(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx - s / 3, cy - s, cx - s / 3 + 2, cy + s, col);
        g.fill(cx + s / 3, cy - s, cx + s / 3 + 2, cy + s, col);
        g.fill(cx - s / 3, cy - s, cx + s / 3 + 2, cy - s + 2, col);
    }

    private static void retorts(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        line(g, cx - s / 2, cy - s, cx + s / 2, cy + s, col);
        line(g, cx + s / 2, cy - s, cx - s / 2, cy + s, col);
        g.fill(cx - s / 2 - 1, cy - s, cx - s / 2 + 2, cy - s + 3, col);
        g.fill(cx + s / 2 - 1, cy - s, cx + s / 2 + 2, cy - s + 3, col);
    }

    private static void medCross(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        g.fill(cx - 1, cy - s, cx + 2, cy + s + 1, col);
        g.fill(cx - s, cy - 1, cx + s + 1, cy + 2, col);
        g.fill(cx - s, cy - s, cx + s + 1, cy - s + 1, col);
        g.fill(cx - s, cy + s, cx + s + 1, cy + s + 1, col);
        g.fill(cx - s, cy - s, cx - s + 1, cy + s + 1, col);
        g.fill(cx + s, cy - s, cx + s + 1, cy + s + 1, col);
    }

    private static void transWheel(RadioNatoGlyph g, int cx, int cy, int s, int col) {
        oval(g, cx, cy, s, s, col);
        line(g, cx - s, cy, cx + s, cy, col);
        line(g, cx, cy - s, cx, cy + s, col);
        line(g, cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2, col);
        line(g, cx + s / 2, cy - s / 2, cx - s / 2, cy + s / 2, col);
    }

    private static void square(RadioNatoGlyph g, int cx, int cy, int r, int col) {
        frame(g, cx - r, cy - r, cx + r + 1, cy + r + 1, col);
    }

    private static void oval(RadioNatoGlyph g, int cx, int cy, int rx, int ry, int col) {
        if (rx < 1) rx = 1;
        if (ry < 1) ry = 1;
        for (int i = -rx; i <= rx; i++) {
            int t = (int) Math.round(ry * Math.sqrt(Math.max(0, 1.0 - (i * i) / (double) (rx * rx))));
            g.fill(cx + i, cy - t, cx + i + 1, cy - t + 1, col);
            g.fill(cx + i, cy + t, cx + i + 1, cy + t + 1, col);
        }
    }

    private static void frame(RadioNatoGlyph g, int x0, int y0, int x1, int y1, int col) {
        g.fill(x0, y0, x1, y0 + 1, col);
        g.fill(x0, y1 - 1, x1, y1, col);
        g.fill(x0, y0, x0 + 1, y1, col);
        g.fill(x1 - 1, y0, x1, y1, col);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0xAA050810);
    }

    private static void line(RadioNatoGlyph g, int x0, int y0, int x1, int y1, int col) {
        int dx = x1 - x0, dy = y1 - y0;
        int n = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        for (int i = 0; i <= n; i++) {
            int x = x0 + dx * i / n;
            int y = y0 + dy * i / n;
            g.fill(x, y, x + 1, y + 1, col);
        }
    }
}
