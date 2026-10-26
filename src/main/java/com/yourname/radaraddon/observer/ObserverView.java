package com.yourname.radaraddon.observer;

/** Stable ordering for the observer's camera preset keys 1–9; WEAPON (9) follows a munition, not the vehicle. */
public enum ObserverView {
    CHASE, WING_LEFT, WING_RIGHT, FRONT, SIDE_LEFT, SIDE_RIGHT, TOP, ORBIT, WEAPON
}
