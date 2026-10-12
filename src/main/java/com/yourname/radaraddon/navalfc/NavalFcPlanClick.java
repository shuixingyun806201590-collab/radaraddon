package com.yourname.radaraddon.navalfc;

/**
 * 射击计算机 PG 计划栏点击结果。必须顶层类，禁止做成 painter 内部类。
 */
public final class NavalFcPlanClick {
    public static final byte NONE = 0;
    public static final byte SELECT = 1;
    public static final byte QTY = 2;
    public static final byte INTERVAL = 3;
    public static final byte DELAY = 4;
    public static final byte CREEP = 5;
    public static final byte CANCEL = 6;
    public static final byte TOOL_NEW = 7;
    public static final byte TOOL_GO = 8;
    public static final byte TOOL_PAU = 9;
    public static final byte TOOL_DEL = 10;
    public static final byte TOOL_AUTO = 11;
    public static final byte BANK = 12;
    public static final byte PYLON = 13;
    public static final byte SALVO = 14;
    public static final byte RIPPLE = 15;
    public static final byte STAGGER = 16;
    public static final byte PYLON_ALL = 17;
    public static final byte BOX = 18;
    /** 弹道导弹：点选低空/高空突防（delta 0=低空，1=高空）。 */
    public static final byte TRAJ = 19;

    public byte kind;
    public byte missionId;
    public int delta;
    /** true：delta 是绝对值（滑块），不是加减。 */
    public boolean abs;

    /** 开 GUI 时先解析本类，避免 mouseClicked 才 ClassNotFound。 */
    public static void warm() {
        of(NONE, (byte) 0, 0);
    }

    public static NavalFcPlanClick of(byte kind, byte missionId, int delta) {
        NavalFcPlanClick c = new NavalFcPlanClick();
        c.kind = kind;
        c.missionId = missionId;
        c.delta = delta;
        return c;
    }

    public static NavalFcPlanClick slide(byte kind, byte missionId, int value) {
        NavalFcPlanClick c = of(kind, missionId, value);
        c.abs = true;
        return c;
    }
}
