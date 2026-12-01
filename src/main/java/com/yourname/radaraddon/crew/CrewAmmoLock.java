package com.yourname.radaraddon.crew;

/** Persistent ram latch. Ending/aborting a cycle or leaving a seat deliberately has no unlock operation. */
public final class CrewAmmoLock {
    private boolean locked;
    public boolean locked() { return locked; }
    public void ramStarted() { locked = true; }
    public void fired() { locked = false; }
    public void restore(boolean value) { locked = value; }
}
