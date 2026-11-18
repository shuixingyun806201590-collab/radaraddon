package com.yourname.radaraddon.crew.client;

/**
 * SCOPE-M1 (card 3.5, review M4): the held-edge readers of the M1 sight's keys, one instance per user (the crew sight, the lone
 * modern scope) - a press is the tick the key goes down; LCtrl held at that moment turns E into the lead dump and T into the
 * polarity switch. Pure (the key states are passed in). Top-level.
 */
public final class ScopeM1Keys {
    public static final int NONE = 0, LASE = 1, DUMP = 2, THERMAL = 3, POLARITY = 4, LAST_RETURN = 5;

    private boolean laseWas, thermalWas, lastWas;

    /** One tick: the action pressed this tick, at most one per key (lase key first), in a bit set {@code 1 << action}. */
    public int step(boolean laseDown, boolean thermalDown, boolean lastDown, boolean ctrl) {
        int out = 0;
        if (laseDown && !laseWas) out |= 1 << (ctrl ? DUMP : LASE);
        if (thermalDown && !thermalWas) out |= 1 << (ctrl ? POLARITY : THERMAL);
        if (lastDown && !lastWas) out |= 1 << LAST_RETURN;
        laseWas = laseDown;
        thermalWas = thermalDown;
        lastWas = lastDown;
        return out;
    }

    /** The sight closed: a key still held does not press on reopening until released. */
    public void reset(boolean laseDown, boolean thermalDown, boolean lastDown) {
        laseWas = laseDown;
        thermalWas = thermalDown;
        lastWas = lastDown;
    }

    public static boolean has(int set, int action) {
        return (set & (1 << action)) != 0;
    }
}
