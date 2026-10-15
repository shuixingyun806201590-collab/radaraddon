package com.yourname.radaraddon.vs2;

/** VS 全部船表里有没有某条船。查询失败与"没有"分开，失败一律按 {@link #UNKNOWN} 处理。 */
public enum ShipPresence {
    PRESENT,
    ABSENT,
    UNKNOWN
}
