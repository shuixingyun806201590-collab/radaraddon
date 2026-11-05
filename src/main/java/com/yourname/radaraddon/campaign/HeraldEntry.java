package com.yourname.radaraddon.campaign;

import java.util.UUID;

/** CZ-3: one stronghold aircraft CampaignHerald is following (top-level: tick-path data; transient, not saved). */
final class HeraldEntry {
    final UUID unit;
    final int site,what;
    /** A "集结" line without a bearing went out for it (its own, or its formation's). */
    final boolean staged;
    final long since;
    boolean announced;
    int rerolls;
    long stuck,lastAt;

    HeraldEntry(UUID unit,int site,int what,boolean staged,long now){this.unit=unit;this.site=site;this.what=what;this.staged=staged;this.since=now;this.lastAt=now;}
}
