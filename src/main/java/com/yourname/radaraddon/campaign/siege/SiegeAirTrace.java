package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 (integration 11-09, user: "a8dfddbe 这个版本，我没看到任何直升机 AI 和飞机 AI 来帮忙"; the 11-08 log had five "director
 * gun-heli x1" orders and not one line after them): one line per step of a siege aircraft's life, so one log shows where it stuck.
 * Steps: ordered (CampaignCitySiege.fly), then once a second {@link #step}: became real / was torn down to virtual, changed task
 * (engage, back at its player, going home), gone (shot down, retired, removed); while it stays virtual, every {@link #WAIT_EVERY}
 * seconds why it is not real yet (its distance to the nearest player, the spawn rule's own reason). Pure: the caller hands in the
 * unit's state as plain values and logs what comes back. Top-level.
 */
public final class SiegeAirTrace {
    private SiegeAirTrace() {}

    /** A virtual aircraft says why it is still virtual this often (seconds). */
    public static final int WAIT_EVERY = 20;

    /**
     * The line to log for this second, or null. now: the unit as it is; s: as it was (updated). near: metres to the nearest player
     * (NaN none); spawnRange / minGap: the spawn rule's window (it becomes real between them); why: the unit's diagnostic and the
     * spawn rule's reason, possibly empty.
     */
    public static String step(SiegeAirState s, String rep, String task, boolean alive, double near, double spawnRange, double minGap, String why) {
        String line = null;
        if (!alive) {
            if (s.alive) line = "gone (" + (why == null || why.isEmpty() ? "dead or retired" : why) + ")";
            s.alive = false;
            return line;
        }
        if (!rep.equals(s.rep)) {
            if (rep.equals("LIVE")) line = "is real";
            else if (rep.equals("MATERIALIZING")) line = "hull being made";
            else if (rep.equals("VIRTUAL") && !s.rep.isEmpty()) line = "back to virtual" + reason(why);
            s.rep = rep;
            s.waited = 0;
        } else if (!task.equals(s.task)) {
            line = "task " + s.task + " -> " + task;
        } else if (rep.equals("VIRTUAL") && ++s.waited >= WAIT_EVERY) {
            s.waited = 0;
            line = "still virtual: " + where(near, spawnRange, minGap) + reason(why);
        }
        s.task = task;
        return line;
    }

    /** Where it stands against the spawn window: no player, too far, too close, or inside it (then something else holds it). */
    public static String where(double near, double spawnRange, double minGap) {
        if (Double.isNaN(near) || Double.isInfinite(near)) return "no player in the world";
        long m = Math.round(near);
        if (near > spawnRange) return m + " m from the nearest player (becomes real within " + Math.round(spawnRange) + ")";
        if (near < minGap) return m + " m from the nearest player (never made within " + Math.round(minGap) + ", holds outside)";
        return m + " m from the nearest player, inside the spawn window";
    }

    private static String reason(String why) {
        return why == null || why.isEmpty() ? "" : " - " + why;
    }
}
