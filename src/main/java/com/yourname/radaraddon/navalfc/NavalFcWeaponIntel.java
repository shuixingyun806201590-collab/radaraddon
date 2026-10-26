package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.compat.cbcms.CbcMsDualCannonProbe;
import com.yourname.radaraddon.firecontrol.MunitionProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import com.yourname.radaraddon.firecontrol.MunitionLoadout;

/**
 * 本舰远程武器弹药卡：种类 / 射程 / 激光 / 爆炸直径。
 * 必须顶层类，禁止挂到 Screen 或 tick 类上。
 */
public final class NavalFcWeaponIntel {

    public static final byte UNK = 0;
    public static final byte CBC = 1;
    public static final byte CBCMS = 2;
    public static final byte ROCKET = 3;
    public static final byte ORDNANCE = 4;
    public static final byte NAVAL = 5;

    private NavalFcWeaponIntel() {}

    public static void apply(NavalFcBankSol s, MunitionLoadout load) {
        if (s == null) return;
        if (load == null || MunitionProbe.isVacant(load)) {
            s.wpn = UNK;
            s.rangeM = 0;
            s.laser = false;
            s.blastM = 0;
            s.ready = Math.max(0, s.guns);
            return;
        }
        String lab = load.label() == null ? "" : load.label();
        String low = lab.toLowerCase();
        if (lab.contains("弹道导弹")) {
            s.wpn = ORDNANCE;
            s.rangeM = (float) com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.RANGE_M;
            s.laser = false;
            s.blastM = 16f;
            s.ready = Math.max(0, s.guns);
            return;
        }
        boolean rocket = load.lifetimeTicks() >= FarRocketOps.LIFE_TICKS - 8
                || lab.contains("火箭") || lab.contains("弹头") || lab.contains("制导")
                || low.contains("farrocket") || low.contains("rocket");
        boolean naval = !rocket && isNavalLoad(load);
        boolean cbcms = !rocket && !naval && (lab.startsWith("CBCMS") || low.contains("cbcms")
                || (Math.abs(load.gravity() - CbcMsDualCannonProbe.DEFAULT_GRAVITY) < 1e-4
                && load.lifetimeTicks() > 0 && load.lifetimeTicks() < 200));
        if (rocket) s.wpn = ROCKET;
        else if (naval) s.wpn = NAVAL;
        else if (cbcms) s.wpn = CBCMS;
        else if (load.fromCbc()) s.wpn = CBC;
        else s.wpn = UNK;
        s.laser = lab.contains("制导") || low.contains("guided") || lab.contains("激光")
                || low.contains("farrocketlaserguided");
        s.rangeM = envelopeM(load);
        if (naval) {
            // NG-E2/B4："shell" 里也有 he，AP/核曾被当成榴弹。
            s.blastM = (isHeName(low) || lab.contains("榴")) ? 16f : 8f;
        } else {
            s.blastM = rocket ? 12f : (cbcms ? 6f : 8f);
        }
        s.ready = Math.max(0, s.guns);
    }

    public static boolean isNavalLoad(MunitionLoadout load) {
        if (load == null || load.label() == null) return false;
        String lab = load.label();
        String low = lab.toLowerCase();
        return lab.startsWith("NAVAL") || low.contains("naval_") || lab.contains("巨炮");
    }

    public static float envelopeM(MunitionLoadout load) {
        if (load == null) return 0f;
        double v = Math.abs(load.charge());
        double g = Math.abs(load.gravity());
        if (g < 1e-5) g = 0.03;
        float cap = isNavalLoad(load) ? 24000f : 12000f;
        return (float) Mth.clamp(v * v / g, 40, cap);
    }

    public static String wpnName(byte wpn) {
        return enName(wpn, false);
    }

    public static String zhName(byte wpn, String shell, boolean laser) {
        String sh = shell == null ? "" : shell;
        if (wpn == ROCKET) {
            if (sh.contains("燃烧") || sh.contains("火")) return "燃烧火箭";
            if (sh.contains("集束") || sh.contains("子母")) return "集束火箭";
            if (laser || sh.contains("制导") || sh.contains("激光")) return "激光制导火箭";
            return "爆破火箭";
        }
        if (wpn == ORDNANCE) return "弹道导弹";
        if (wpn == NAVAL) {
            if (sh.isEmpty() || sh.contains("空")) return "巨炮（空膛）";
            if (isHeName(sh.toLowerCase(java.util.Locale.ROOT)) || sh.contains("榴")) return "巨炮榴弹";
            if (sh.contains("shot") || sh.contains("实心")) return "巨炮实心弹";
            return "巨炮穿甲";
        }
        if (wpn == CBCMS) return laser ? "小口径火炮（激光）" : "小口径火炮";
        if (wpn == CBC) return laser ? "机械动力火炮（激光）" : "机械动力火炮";
        return "空膛/未组装";
    }

    public static String enName(byte wpn, boolean laser) {
        String base = switch (wpn) {
            case CBC -> "CREATE BIG CANNON";
            case CBCMS -> "CBCMS SMALL CAL";
            case NAVAL -> "NAVAL GUN";
            case ROCKET -> "FAR ROCKET";
            case ORDNANCE -> "BALLISTIC";
            default -> "EMPTY";
        };
        return laser ? base + " / LST" : base;
    }

    public static boolean isCannon(byte wpn) {
        return wpn == CBC || wpn == CBCMS || wpn == NAVAL;
    }

    /** 射击计算机不再列/拧/打这些：CBC 火炮、CBCMS、巨炮。 */
    public static boolean hideFromCic(byte wpn) {
        return isCannon(wpn);
    }

    public static boolean cicAllowed(byte wpn) {
        return wpn == ROCKET || wpn == ORDNANCE;
    }

    public static boolean isOrdinance(byte wpn) {
        return wpn == ORDNANCE;
    }

    public static boolean ordinanceSelected(NavalFcBoard board) {
        return selectedWpn(board) == ORDNANCE;
    }

    /** 激光远火箭延迟开火会在抬炮后朝向翻面；弹道导弹同理。 */
    public static boolean skipMissionDelay(NavalFcBoard board) {
        if (ordinanceSelected(board)) {
            return true;
        }
        return selectedWpn(board) == ROCKET && selectedLaser(board);
    }

    public static boolean selectedLaser(NavalFcBoard board) {
        if (board == null || board.selectedBank == null || BlockPos.ZERO.equals(board.selectedBank)) {
            return false;
        }
        for (var v : board.banks) {
            if (board.selectedBank.equals(v.pos)) {
                return v.laser;
            }
        }
        return false;
    }

    public static byte selectedWpn(NavalFcBoard board) {
        if (board == null || board.selectedBank == null || BlockPos.ZERO.equals(board.selectedBank)) {
            return UNK;
        }
        for (var v : board.banks) {
            if (board.selectedBank.equals(v.pos)) return v.wpn;
        }
        return UNK;
    }

    public static String trajLabel(NavalFcBoard board) {
        boolean hi = board != null && board.highAngle;
        if (ordinanceSelected(board)) return hi ? "高空突防" : "低空突防";
        return hi ? "高抛" : "低伸";
    }

    /** he_shell / naval_he_shell / 带命名空间的 :he_ —— 不把 "shell" 里的 he 当成榴弹。 */
    static boolean isHeName(String low) {
        return low != null && (low.contains("_he_") || low.startsWith("he_") || low.contains(":he_") || low.contains(" he_")
                || low.equals("he") || low.endsWith("_he"));
    }
}
