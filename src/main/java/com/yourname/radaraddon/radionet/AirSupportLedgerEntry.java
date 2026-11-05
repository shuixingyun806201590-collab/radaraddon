package com.yourname.radaraddon.radionet;

import java.util.UUID;

/** {@link AirSupportLedger} 的一条已收款（顶层类，tick 里会读写）。 */
public final class AirSupportLedgerEntry {
    public final UUID owner;
    public final int cost;
    public boolean used;

    public AirSupportLedgerEntry(UUID owner, int cost, boolean used) {
        this.owner = owner;
        this.cost = cost;
        this.used = used;
    }
}
