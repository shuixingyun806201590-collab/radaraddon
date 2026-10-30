package com.yourname.radaraddon.console;

/**
 * FC-4 天线部件的常量：名牌窗里的结果码（部件 NBT {@code Msg}，字节）。1..7 = 原 {@code AntennaBindOps.Result.id}；20 起为操作台自己的。
 * 转选择钮即清零，名牌窗回到显示所选碟呼号。
 */
public final class ConsoleAntMsg {

    public static final int NONE = 0, OK = 1, DENY_IFF = 2, DENY_RANGE = 3, BUSY = 4, LOST = 5, NOT_FOUND = 6;
    public static final int NO_FCR = 20, NOT_SEATED = 21;
    /** 候选碟上限（选择钮档数）与按钮值（PRESS 的 value） */
    public static final int MAX_CHOICES = 8;
    public static final int BTN_SHR = 1, BTN_EXC = 2, BTN_CLR = 3;

    private ConsoleAntMsg() {}

    /** 名牌窗短字（像素字，≤ 6 字符）；NONE / 未知 → 空串。 */
    public static String text(int code) {
        return switch (code) {
            case OK -> "OK";
            case DENY_IFF -> "IFF";
            case DENY_RANGE -> "RANGE";
            case BUSY -> "BUSY";
            case LOST -> "LOST";
            case NOT_FOUND -> "NONE";
            case NO_FCR -> "NO FCR";
            case NOT_SEATED -> "SEAT";
            default -> "";
        };
    }
}
