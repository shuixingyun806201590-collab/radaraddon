package com.yourname.radaraddon.display;

import net.minecraft.world.level.Level;

/** ShipSensorScan 的线程内单 tick 缓存；独立顶层类规避 Outer$Inner 加载问题。 */
final class ShipSensorScanMemo {
    Level level;
    long gameTime;
    long key;
    ShipSensorScanResult result;
}
