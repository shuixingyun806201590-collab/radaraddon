package com.yourname.radaraddon.client.rcws;

/**
 * Which of the three remote weapon stations the screen shows. Pure (no Minecraft types) so the
 * per-station table can be tested; the screen derives it from the block entity.
 */
public enum RcwsStationKind {
    /** MG station: gun only. No lock, laser, proximity, missiles or IFF. */
    MG("RCWS-MG", "机枪 7.62", 2),
    /** Heavy cannon station: cannon + 8 anti-tank missiles + lock + laser + proximity + IFF. */
    HEAVY("RCWS-H", "机炮 30mm HE", 10),
    /** Light cannon pod: the heavy cannon without missiles; entered from the radar seat. */
    POD("POD-C", "机炮 30mm HE", 10);

    /** Short type code in the title bar. */
    public final String code;
    /** Gun name in the ammo block header. */
    public final String gunName;
    /** Server fire interval in ticks (RcwsStationBlockEntity MG_INTERVAL / CANNON_INTERVAL). */
    public final int intervalTicks;

    RcwsStationKind(String code, String gunName, int intervalTicks) {
        this.code = code;
        this.gunName = gunName;
        this.intervalTicks = intervalTicks;
    }

    public static RcwsStationKind of(boolean heavy, boolean pod) {
        if (pod) return POD;
        return heavy ? HEAVY : MG;
    }

    /** Lock, laser, proximity and IFF: the cannon stations. */
    public boolean canLock() {
        return this != MG;
    }

    /** Anti-tank missiles: the heavy station only. */
    public boolean hasMissiles() {
        return this == HEAVY;
    }
}
