package com.yourname.radaraddon.guidance.ir;

/** 一个挂架/单兵导引头的发射前状态（顶层类）。 */
public final class IrRackSeekerState {
    public final IrSeekerState seeker=new IrSeekerState();
    /** 连续锁住同一热源的观测次数；≥ IrRackSeeker.CAPTURE_OBS 才算捕获。 */
    public int goodObs;public String goodKey="";
    public long lastObsTick=Long.MIN_VALUE,lastScanTick=Long.MIN_VALUE;
    public IrRackView last;
}
