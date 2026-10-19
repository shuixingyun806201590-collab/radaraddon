package com.yourname.radaraddon.client.hmd;

/**
 * 机载空空发射门槛。红外要服务端捕获回执；雷达弹只看本机雷达锁。
 * 挂架用 BlockPos.asLong()。独立顶层类，禁止内部类型。
 */
public final class AamFireGate {
    public static final int ACK_HOLD_TICKS = 8;

    private AamFireGate() {}

    /**
     * 同一会话、同一挂架，接受序号落在已发窗口内且不比已接受的更旧。
     * 不要求等于最新发出序号，否则正常延迟永远锁不上。
     */
    public static boolean ackAcceptable(int ackSession, int currentSession,
                                        long ackRack, long currentRack,
                                        int ackSeq, int issuedSeq, int acceptedSeq) {
        if (ackSession == 0 || ackSession != currentSession) return false;
        if (ackRack == 0L || ackRack != currentRack) return false;
        if (ackSeq <= 0 || ackSeq > issuedSeq) return false;
        return ackSeq >= acceptedSeq;
    }

    /**
     * IR-R2：挂架导引头可以锁任何热源（玩家/生物/干扰弹不是船），所以不再要求回执带船号或与客户端选的船一致；
     * 只认同一会话、同一挂架、新鲜的服务端 CAPTURED。serverShip/lockShip 保留参数仅为兼容。
     */
    public static boolean irCaptured(int serverCode, long serverShip, long lockShip,
                                     long serverTick, long now,
                                     long serverRack, long currentRack,
                                     int ackSession, int currentSession) {
        if (serverCode != com.yourname.radaraddon.guidance.aam.IrCaptureRules.CAPTURED) {
            return false;
        }
        if (ackSession == 0 || ackSession != currentSession) return false;
        if (serverRack == 0L || serverRack != currentRack) return false;
        if (serverTick == Long.MIN_VALUE || now - serverTick > ACK_HOLD_TICKS) return false;
        return true;
    }

    public static boolean isLocked(boolean warm, boolean irMode, long lockShip,
                                   int serverCode, long serverShip, long serverTick, long now,
                                   long serverRack, long currentRack,
                                   int ackSession, int currentSession) {
        if (!warm) return false;
        if (irMode) {
            return irCaptured(serverCode, serverShip, lockShip, serverTick, now,
                    serverRack, currentRack, ackSession, currentSession);
        }
        return lockShip != 0L;
    }

    public static long fireShipId(boolean irMode, boolean locked, long lockShip, long serverShip) {
        if (!locked) return 0L;
        return irMode ? serverShip : lockShip;
    }

    /** 空格边沿：未开圈=1，已锁可射=2，未锁关圈=3。 */
    public static int spaceAction(boolean warm, boolean locked) {
        if (!warm) return 1;
        return locked ? 2 : 3;
    }

    /**
     * 未锁时圈下方显示的原因。没有可用回执时区分“没收到”和“收到但被会话/序号规则丢弃”，
     * 否则显示服务端给的原因文本（如 "FOV 23.4>18.0"、"COLD H0<15000"、"DENY rack-far"）。
     */
    public static String reason(int serverCode, long serverTick, long rejectTick, long now, String detail) {
        boolean fresh = serverTick != Long.MIN_VALUE && now - serverTick <= ACK_HOLD_TICKS;
        if (!fresh) {
            boolean rejected = rejectTick != Long.MIN_VALUE && now - rejectTick <= ACK_HOLD_TICKS;
            return rejected ? "ACK REJ" : "NO ACK";
        }
        if (detail != null && !detail.isEmpty()) return detail;
        return com.yourname.radaraddon.guidance.aam.IrCaptureDetail.shortCode(serverCode);
    }

    public static int nextSeq(int current) {
        return current == Integer.MAX_VALUE ? 1 : current + 1;
    }
}
