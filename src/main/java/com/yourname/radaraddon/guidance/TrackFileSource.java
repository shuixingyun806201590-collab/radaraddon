package com.yourname.radaraddon.guidance;

/**
 * 航迹来源。必须顶层 enum：{@code TrackFile$Source} 会在制导 tick 下 CNF。
 */
public enum TrackFileSource {
    TRACKING_RADAR, AIRBORNE_RADAR, LASER_POD, SONAR, AI_CONTROLLER, PLAYER_LOCK, VIRTUAL, AUTONOMOUS
}
