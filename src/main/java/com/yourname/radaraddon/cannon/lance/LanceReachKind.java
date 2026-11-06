package com.yourname.radaraddon.cannon.lance;

/** 光束远端是什么：已加载地形 / 船 / 未加载地形挡住（不当通透）/ 射程内全空。顶层枚举，纯 Java。 */
public enum LanceReachKind {
    TERRAIN,
    SHIP,
    UNKNOWN_STOP,
    MISS
}
