package com.yourname.radaraddon.client.lesson;

/** PPI 上的假目标。必须顶层类。 */
public final class LessonContact {
    public final String actorId;
    public final String kind;
    public final String callsign;
    /** 同 IFF 码的友舰；绑定前 PPI 仍当未知 SURF。 */
    public final boolean ally;
    public boolean acquired;
    public boolean locked;
    public boolean iffFriend;
    public float brg;
    public float rng;
    public float glow;

    public LessonContact(String actorId, String kind, String callsign) {
        this(actorId, kind, callsign, false);
    }

    public LessonContact(String actorId, String kind, String callsign, boolean ally) {
        this.actorId = actorId == null ? "" : actorId;
        this.kind = kind == null ? "SURF" : kind;
        this.callsign = callsign == null ? "?" : callsign;
        this.ally = ally;
    }
}
