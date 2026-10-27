package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;

/** 甲板船在某个物理步的刚体快照（EM-1）。顶层类，不可变。 */
public record DeckSnapshot(WheelBodyState state, long nanos) {}
