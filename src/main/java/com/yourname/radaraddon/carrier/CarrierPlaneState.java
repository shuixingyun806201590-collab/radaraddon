package com.yourname.radaraddon.carrier;

/** 幽灵机飞行阶段（与 CarrierGhostPlane.state 字节一致） */
public enum CarrierPlaneState {
    DECK((byte) 0),
    LAUNCH((byte) 1),
    /** 圆周盘旋 */
    CRUISE((byte) 2),
    /** 进场着舰整段 */
    RETURN((byte) 3),
    /** 跑道滑入机位 */
    RECOVER((byte) 4),
    APPROACH((byte) 5),
    /** 挂弹攻击：进近→俯冲→投弹→拉起 */
    ATTACK((byte) 6);

    public final byte id;

    CarrierPlaneState(byte id) {
        this.id = id;
    }

    public static CarrierPlaneState byId(byte id) {
        for (CarrierPlaneState s : values()) {
            if (s.id == id) return s;
        }
        return DECK;
    }
}
