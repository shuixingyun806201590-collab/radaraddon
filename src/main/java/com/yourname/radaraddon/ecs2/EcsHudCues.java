package com.yourname.radaraddon.ecs2;

import java.util.ArrayList;
import java.util.List;

/** Graded alert edges between two HUD pictures of the same console (pure; the client plays the sounds). */
public final class EcsHudCues {
    private EcsHudCues() {}

    /** @param terminalRepeat true when the terminal tone should sound again (caller throttles to ~2 s) */
    public static List<EcsHudCue> between(Ecs2Hud prev, Ecs2Hud cur, boolean terminalRepeat) {
        List<EcsHudCue> out = new ArrayList<>(2);
        if (cur == null) return out;
        int pa = prev == null ? 0 : prev.alert();
        if (cur.alert() >= 3 && (pa < 3 || terminalRepeat)) out.add(EcsHudCue.TERMINAL);
        else if (cur.alert() == 2 && pa < 2) out.add(EcsHudCue.INBOUND);
        if (cur.pending() > (prev == null ? 0 : prev.pending())) out.add(EcsHudCue.CONFIRM_PROMPT);
        if (prev != null && cur.hitSeq() > prev.hitSeq()) out.add(EcsHudCue.HIT);
        return out;
    }
}
