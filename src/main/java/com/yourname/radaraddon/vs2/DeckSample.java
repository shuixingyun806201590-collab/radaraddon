package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelGround;

/** 主线程采到的"脚下是另一艘船的甲板"：甲板船 id + 该船船坞坐标里的地形条带（EM-1）。顶层类，不可变。 */
public record DeckSample(long deckId, WheelGround ground) {}
