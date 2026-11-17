package com.yourname.radaraddon.crew;

/**
 * CREW-UI1 (card 1 / 3): what the crew command wheel offers, pure (offline-tested). Two layers: one crew member (the one under
 * the crosshair) and the whole crew. Items release-execute on letting go of the right button (as the radio's commo rose), except
 * the submenu / back (left click enters) and dismiss (left click confirms). Labels in Chinese like the radio wheel. Top-level.
 */
public final class CrewWheelModel {
    private CrewWheelModel() {}

    public static final int LAYER_ONE = 0, LAYER_ALL = 1;
    public static final int K_FOLLOW = 1, K_HOLD = 2, K_POINT = 3, K_OFF = 4, K_ALL = 5, K_DISMISS = 6,
            K_ALL_FOLLOW = 7, K_ALL_HOLD = 8, K_ALL_POINT = 9, K_ALL_OFF = 10, K_BACK = 11;

    /** The items of a layer, clockwise from the top. {@code seated}: the target sits in a vehicle; {@code target}: one is aimed at. */
    public static int[] items(int layer, boolean target, boolean seated) {
        if (layer == LAYER_ONE && target) {
            return seated ? new int[]{K_OFF, K_ALL, K_DISMISS}
                    : new int[]{K_FOLLOW, K_HOLD, K_POINT, K_ALL, K_DISMISS};
        }
        return target ? new int[]{K_ALL_FOLLOW, K_ALL_HOLD, K_ALL_POINT, K_ALL_OFF, K_BACK}
                : new int[]{K_ALL_FOLLOW, K_ALL_HOLD, K_ALL_POINT, K_ALL_OFF};
    }

    public static String label(int k) {
        return switch (k) {
            case K_FOLLOW -> "跟随我";
            case K_HOLD -> "原地待命";
            case K_POINT -> "指定位置 / 上车…";
            case K_OFF -> "下车";
            case K_ALL -> "全体…";
            case K_DISMISS -> "解散";
            case K_ALL_FOLLOW -> "全体跟随";
            case K_ALL_HOLD -> "全体待命";
            case K_ALL_POINT -> "全体指定位置 / 上车…";
            case K_ALL_OFF -> "全体下车";
            case K_BACK -> "返回";
            default -> "";
        };
    }

    /** Letting go of the right button over it runs it. */
    public static boolean releaseExecutes(int k) {
        return k == K_FOLLOW || k == K_HOLD || k == K_POINT || k == K_OFF
                || k == K_ALL_FOLLOW || k == K_ALL_HOLD || k == K_ALL_POINT || k == K_ALL_OFF;
    }

    /** Left click goes into another layer. */
    public static int enters(int k) {
        return k == K_ALL ? LAYER_ALL : k == K_BACK ? LAYER_ONE : -1;
    }

    /** "Point" items close the wheel and wait for a right click on the ground / a vehicle. */
    public static boolean arms(int k) {
        return k == K_POINT || k == K_ALL_POINT;
    }

    public static boolean forAll(int k) {
        return k == K_ALL_FOLLOW || k == K_ALL_HOLD || k == K_ALL_POINT || k == K_ALL_OFF;
    }

    /** The command an item sends; 0 = none (layer change). */
    public static byte op(int k) {
        return switch (k) {
            case K_FOLLOW, K_ALL_FOLLOW -> CrewCommandRules.OP_FOLLOW;
            case K_HOLD, K_ALL_HOLD -> CrewCommandRules.OP_HOLD;
            case K_POINT, K_ALL_POINT -> CrewCommandRules.OP_POINT;
            case K_OFF, K_ALL_OFF -> CrewCommandRules.OP_OFF;
            case K_DISMISS -> CrewCommandRules.OP_DISMISS;
            default -> 0;
        };
    }

    public static String title(int layer) {
        return layer == LAYER_ALL ? "车组 · 全体" : "车组指挥";
    }

    /** The centre's "doing what" line. */
    public static String status(byte order, boolean seated, boolean onRoute) {
        if (seated) return "在车上";
        if (onRoute) return "上下车中";
        return order == CrewCommandRules.ORDER_HOLD ? "原地待命" : order == CrewCommandRules.ORDER_GOTO ? "前往指定位置" : "跟随";
    }

    /** The hint under the centre label. */
    public static String hint(int k) {
        if (k <= 0) return "回中心松开取消";
        if (enters(k) >= 0) return "左键进入";
        if (k == K_DISMISS) return "左键确认解散";
        if (arms(k)) return "松开右键后：对准地面或车辆右键";
        return "松开右键执行";
    }
}
