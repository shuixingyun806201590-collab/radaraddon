package com.yourname.radaraddon.client.rcws;

import java.util.ArrayList;
import java.util.List;

/**
 * Edge detector for the RCWS tones, mirroring the pod (EoTgpCues): a lock or a new target plays the
 * lock tone; a lock that drops without the operator asking plays the lost tone; laser on/off click.
 * The first observation only primes (opening the screen on a live lock is silent). Pure.
 */
public final class RcwsCueLogic {
    public enum Cue { LOCK, LOST, LASER_ON, LASER_OFF }

    /** A lock that drops within this many ticks of the operator's own F/click is an unlock, not a loss. */
    public static final int USER_WINDOW_TICKS = 30;

    private boolean primed;
    private long lastLock;
    private boolean lastLaser;
    private int sinceUser = Integer.MAX_VALUE;

    public void reset() {
        primed = false;
        lastLock = 0L;
        lastLaser = false;
        sinceUser = Integer.MAX_VALUE;
    }

    /** The operator pressed lock (F or the mode cell): a drop right after it is deliberate. */
    public void userLock() {
        sinceUser = 0;
    }

    /** One client tick. {@code lockShip} is 0 when nothing is locked. */
    public List<Cue> tick(long lockShip, boolean lasing) {
        List<Cue> out = new ArrayList<>(2);
        long lock = Math.max(0L, lockShip);
        if (!primed) {
            primed = true;
        } else {
            if (lock > 0L && lock != lastLock) out.add(Cue.LOCK);
            if (lock == 0L && lastLock > 0L && sinceUser > USER_WINDOW_TICKS) out.add(Cue.LOST);
            if (lasing && !lastLaser) out.add(Cue.LASER_ON);
            if (!lasing && lastLaser) out.add(Cue.LASER_OFF);
        }
        lastLock = lock;
        lastLaser = lasing;
        if (sinceUser != Integer.MAX_VALUE) sinceUser++;
        return out;
    }
}
