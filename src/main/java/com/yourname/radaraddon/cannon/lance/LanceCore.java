package com.yourname.radaraddon.cannon.lance;

/**
 * 光矛状态机（LANCE-1）。纯 Java，每服务端 tick 调一次 {@link #tick}。
 * <pre>
 * IDLE --扳机--> CHARGING(3.5 s，耗电；松扳机或断电 1 s 放弃) --> FIRING(红→黄→白，按住才继续；松开或断电即停)
 *   FIRING --到淡蓝--> OVERLOAD(不能停、不看电，5 s) --> DESTROYED(自爆)
 *   FIRING --停--> COOLING(冷却 = max(2 s, 已开火 tick × 阶段系数)，期间不能开火) --> IDLE
 * </pre>
 */
public final class LanceCore {

    /** 能量口：一次取够 amount 才返回 true（不够不取）。 */
    public interface Energy {
        boolean take(long amount);
    }

    private LancePhase phase = LancePhase.IDLE;
    private int chargeTicks;
    private int fireTicks;
    private int overloadTicks;
    private int coolLeft;
    private int coolTotal;
    private double heatAtStop;
    private int noPowerTicks;
    private boolean latchNoPower;
    private int stageIndex;
    private int lastRadiators = 1;

    public LancePhase phase() { return phase; }
    public int chargeTicks() { return chargeTicks; }
    public int fireTicks() { return fireTicks; }
    public int overloadTicks() { return overloadTicks; }
    public int coolLeft() { return coolLeft; }
    public int coolTotal() { return coolTotal; }
    public LanceStage stage() { return phase.beam() ? LanceStage.of(stageIndex) : LanceStage.NONE; }

    /** 0..1：开火时按到过载的进度升，冷却时线性褪。散热片红热、白烟强度用。 */
    public double heat() {
        switch (phase) {
            case FIRING:
            case OVERLOAD:
            case DESTROYED: {
                int over = Math.max(1, LanceTuning.overloadStart(lastRadiators));
                return Math.min(1.0, fireTicks / (double) over);
            }
            case COOLING:
                return coolTotal <= 0 ? 0.0 : heatAtStop * coolLeft / (double) coolTotal;
            default:
                return 0.0;
        }
    }

    public LanceStep tick(boolean trigger, int radiators, Energy energy) {
        lastRadiators = Math.max(1, radiators);
        LanceStep out = new LanceStep();
        LancePhase before = phase;
        int stageBefore = phase.beam() ? stageIndex : 0;
        if (!trigger) latchNoPower = false;
        switch (phase) {
            case IDLE:
                if (trigger && !latchNoPower) {
                    phase = LancePhase.CHARGING;
                    chargeTicks = 0;
                    noPowerTicks = 0;
                    out.chargeStarted = true;
                    chargeStep(trigger, energy, out);
                }
                break;
            case CHARGING:
                chargeStep(trigger, energy, out);
                break;
            case FIRING:
                fireStep(trigger, energy, out);
                break;
            case OVERLOAD:
                // 不能停火、不看电：仍尝试抽电（照常耗电），抽不到也继续。
                energy.take(LanceTuning.fireFePerTick(4));
                overloadTicks++;
                fireTicks++;
                if (overloadTicks >= LanceTuning.OVERLOAD_TICKS) {
                    phase = LancePhase.DESTROYED;
                    out.exploded = true;
                }
                break;
            case COOLING:
                if (--coolLeft <= 0) {
                    coolLeft = 0;
                    phase = LancePhase.IDLE;
                    out.cooled = true;
                }
                break;
            case DESTROYED:
            default:
                break;
        }
        out.phase = phase;
        out.stage = stage();
        out.beamOn = phase.beam();
        out.phaseChanged = before != phase;
        out.stageChanged = out.beamOn && stageIndex != stageBefore;
        out.heat = heat();
        return out;
    }

    private void chargeStep(boolean trigger, Energy energy, LanceStep out) {
        if (!trigger) {
            abortCharge(out);
            return;
        }
        if (energy.take(LanceTuning.chargeFePerTick())) {
            chargeTicks++;
            noPowerTicks = 0;
        } else if (++noPowerTicks >= LanceTuning.NO_POWER_ABORT_TICKS) {
            out.noPower = true;
            latchNoPower = true;
            abortCharge(out);
            return;
        }
        if (chargeTicks >= LanceTuning.CHARGE_TICKS) {
            phase = LancePhase.FIRING;
            fireTicks = 0;
            overloadTicks = 0;
            stageIndex = 1;
            out.fired = true;
        }
    }

    private void abortCharge(LanceStep out) {
        phase = LancePhase.IDLE;
        chargeTicks = 0;
        noPowerTicks = 0;
        out.aborted = true;
    }

    private void fireStep(boolean trigger, Energy energy, LanceStep out) {
        stageIndex = LanceTuning.stageAt(fireTicks, lastRadiators);
        if (stageIndex >= 4) {
            phase = LancePhase.OVERLOAD;
            overloadTicks = 0;
            out.overloadStarted = true;
            energy.take(LanceTuning.fireFePerTick(4));
            fireTicks++;
            overloadTicks++;
            return;
        }
        if (!trigger) {
            stop(out);
            return;
        }
        if (!energy.take(LanceTuning.fireFePerTick(stageIndex))) {
            out.noPower = true;
            latchNoPower = true;
            stop(out);
            return;
        }
        fireTicks++;
    }

    /**
     * 11-06 (user: "只需要把光矛的火炮底座取消装载 然后又装载就能跳过冷却"): the cooling this lance owes if it were taken apart now -
     * what is left while cooling, what stopping would cost while firing or charging-free firing; 0 when idle or charging.
     */
    public int pendingCool() {
        switch (phase) {
            case COOLING: return Math.max(0, coolLeft);
            case FIRING: return LanceTuning.coolTicks(fireTicks, stageIndex);
            default: return 0;
        }
    }

    public int pendingCoolTotal() {
        return phase == LancePhase.FIRING ? LanceTuning.coolTicks(fireTicks, stageIndex) : coolTotal;
    }

    /** A reassembled lance picks up the cooling its mount still owes (only from idle; never shortens a cooling under way). */
    public void resumeCooling(int left, int total, double heat) {
        if (left <= 0 || phase != LancePhase.IDLE) return;
        phase = LancePhase.COOLING;
        coolLeft = left;
        coolTotal = Math.max(total, left);
        heatAtStop = Math.max(0.0, Math.min(1.0, heat));
    }

    private void stop(LanceStep out) {
        heatAtStop = heat();
        coolTotal = LanceTuning.coolTicks(fireTicks, stageIndex);
        coolLeft = coolTotal;
        phase = LancePhase.COOLING;
        out.stopped = true;
        out.stopStage = stageIndex;
    }
}
