package com.yourname.radaraddon.cannon.lance;

/** {@link LanceCore#tick} 的一 tick 结果。顶层类，纯 Java。 */
public final class LanceStep {
    public LancePhase phase = LancePhase.IDLE;
    public LanceStage stage = LanceStage.NONE;
    public boolean beamOn;
    public boolean phaseChanged;
    public boolean stageChanged;
    public boolean chargeStarted;
    public boolean aborted;
    public boolean fired;
    public boolean stopped;
    public int stopStage;
    public boolean overloadStarted;
    public boolean exploded;
    public boolean cooled;
    public boolean noPower;
    public double heat;
}
