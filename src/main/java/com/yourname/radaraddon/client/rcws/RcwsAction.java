package com.yourname.radaraddon.client.rcws;

/** One entry of the bottom key row. Which ones a station lists: {@link RcwsScreenRules#keyRow}. */
public enum RcwsAction {
    SLEW("转炮"),
    FIRE("射击"),
    FOV("视场"),
    LOCK("锁定"),
    LASER("激光"),
    MISSILE("导弹"),
    PROX("近炸"),
    STAB("稳像"),
    THERMAL("热像"),
    /** Label depends on the mode: shows what pressing it switches to. */
    DISPLAY("精简显示");

    public final String label;

    RcwsAction(String label) {
        this.label = label;
    }
}
