package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;

/**
 * FC-4 天线部件的一个候选碟（顶层类：tick / 部件刷新路径用）。
 *
 * @param pos      碟坐标（所在维度坐标；船上为船坞坐标）
 * @param callsign 碟呼号（绑定按呼号走原 {@code AntennaBindOps.applyByCallsign}）
 * @param own      与火控同船（或同为地面且 96 格内）
 * @param dist     与火控的世界距离（m）
 */
public record ConsoleAntChoice(BlockPos pos, String callsign, boolean own, double dist) {}
