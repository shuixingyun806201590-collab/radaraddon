package com.yourname.radaraddon.guidance.ir;

import net.minecraft.world.phys.Vec3;

/**
 * 发射前导引头一拍的结果（顶层类：网络线程与 HUD 回执共用）。
 * code 沿用 IrCaptureRules（CAPTURED/WARMUP/NONE/COLD/FRIEND/DENIED/LOST）；signal 0..1 给 HUD 嗡嗡声。
 */
public final class IrRackView {
    public final int code;public final String detail;public final Vec3 axis;public final boolean locked;public final double signal;public final IrCue cue;public final long tick;
    public IrRackView(int code,String detail,Vec3 axis,boolean locked,double signal,IrCue cue,long tick){
        this.code=code;this.detail=detail==null?"":detail;this.axis=axis;this.locked=locked;this.signal=Math.max(0,Math.min(1,signal));this.cue=cue;this.tick=tick;
    }
    public boolean captured(){return code==com.yourname.radaraddon.guidance.aam.IrCaptureRules.CAPTURED&&cue!=null;}
}
