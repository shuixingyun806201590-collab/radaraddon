package com.yourname.radaraddon.cannon.lance;

import java.util.ArrayList;
import java.util.List;

/** 光矛音画时序（客户端按收包的阶段变化触发）。纯 Java。 */
public final class LanceSoundPlan {
    public static final double VENT_MIN_HEAT = 0.5;
    public static final int OVERLOAD_PERIOD = 20;

    private LanceSoundPlan() {}

    /** 阶段从 before 变到 after 时要放的声音（heat = 变化时的热量）。 */
    public static List<LanceSoundCue> onTransition(LancePhase before, LancePhase after, double heat) {
        List<LanceSoundCue> out = new ArrayList<>(3);
        if (before == after) return out;
        if (after == LancePhase.CHARGING) out.add(LanceSoundCue.CHARGE);
        if (after.beam() && !before.beam()) {
            out.add(LanceSoundCue.FIRE_START);
            out.add(LanceSoundCue.FIRE_LOOP);
        }
        if (!after.beam() && before.beam() && after != LancePhase.DESTROYED) {
            out.add(LanceSoundCue.STOP);
            if (heat >= VENT_MIN_HEAT) out.add(LanceSoundCue.VENT);
        }
        if (before == LancePhase.COOLING && after == LancePhase.IDLE) out.add(LanceSoundCue.READY);
        return out;
    }

    /** 过载警报：进入过载起每秒一声。 */
    public static boolean overloadBeep(LancePhase phase, long ticksInOverload) {
        return phase == LancePhase.OVERLOAD && ticksInOverload >= 0 && ticksInOverload % OVERLOAD_PERIOD == 0;
    }

    /** 命中循环：出束且命中时开、否则关。 */
    public static boolean impactLoop(LancePhase phase, boolean hit) {
        return phase.beam() && hit;
    }
}
