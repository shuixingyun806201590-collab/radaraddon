package com.yourname.radaraddon.navalfc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 反炮兵本船状态。必须独立顶层类，禁止 {@code CounterBatteryOps$ShipState}。 */
public final class CounterBatteryShipState {
    public final List<CounterBatteryTrack> tracks = new ArrayList<>();
    public final Map<Long, CounterBatteryAcc> acc = new ConcurrentHashMap<>();
    public long lastGameTime = Long.MIN_VALUE;
}
