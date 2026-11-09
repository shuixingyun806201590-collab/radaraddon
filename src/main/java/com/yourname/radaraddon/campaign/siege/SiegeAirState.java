package com.yourname.radaraddon.campaign.siege;

/** One siege aircraft as {@link SiegeAirTrace} last saw it: representation, task, alive, seconds virtual since its last wait line. Top-level (tick path). */
public final class SiegeAirState {
    public String rep = "", task = "";
    public boolean alive = true;
    public int waited;
}
