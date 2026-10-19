package com.yourname.radaraddon.guidance.aam;

/**
 * 一次红外发射判定。顶层类，给网络线程和追踪用。
 * IR-R2：捕获的可以是任意热源，{@link #irCue} 带给导弹当初始指向；{@link #targetId} 只在捕获的是 VS 船时非 0。
 */
public final class IrLaunchDecision {
    public final int code;
    public final long targetId;
    public final long shotId;
    public final long cue;
    public final long request;
    public final String message;
    public final com.yourname.radaraddon.guidance.ir.IrCue irCue;

    public IrLaunchDecision(int code, long targetId, long shotId, long cue, long request, String message) {
        this(code, targetId, shotId, cue, request, message, null);
    }

    public IrLaunchDecision(int code, long targetId, long shotId, long cue, long request, String message,
                            com.yourname.radaraddon.guidance.ir.IrCue irCue) {
        this.code = code;
        this.targetId = targetId;
        this.shotId = shotId;
        this.cue = cue;
        this.request = request;
        this.message = message == null ? "" : message;
        this.irCue = irCue;
    }

    public boolean captured() {
        return code == IrCaptureRules.CAPTURED && (targetId != 0L || irCue != null);
    }
}
