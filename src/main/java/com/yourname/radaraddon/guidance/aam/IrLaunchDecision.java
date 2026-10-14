package com.yourname.radaraddon.guidance.aam;

/** 一次红外发射判定。顶层类，给网络线程和追踪用。 */
public final class IrLaunchDecision {

    public final int code;
    public final long targetId;
    public final long shotId;
    public final long cue;
    public final long request;
    public final String message;

    public IrLaunchDecision(int code, long targetId, long shotId, long cue, long request, String message) {
        this.code = code;
        this.targetId = targetId;
        this.shotId = shotId;
        this.cue = cue;
        this.request = request;
        this.message = message == null ? "" : message;
    }

    public boolean captured() {
        return code == IrCaptureRules.CAPTURED && targetId != 0L;
    }
}
