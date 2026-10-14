package com.yourname.radaraddon.eo.net;

public enum EoAction { BEGIN, AIM, TRACK, UNTRACK, LASER, CHANNEL, RECENTER, ACQUIRE_WEAPON, FIRE, EXIT, CONFIG, ENTER, DESIGNATE_GPS,
    /**
     * Line of sight in world terms: yaw/pitch are the camera's world angles and {@code point}, when present, the
     * ground/hull point the operator's stabilised sight holds. Independent of how the carrier moves between the
     * client's frame and the server's tick. {@code mode} bit 0: the operator is slewing right now.
     */
    AIM_WORLD }
