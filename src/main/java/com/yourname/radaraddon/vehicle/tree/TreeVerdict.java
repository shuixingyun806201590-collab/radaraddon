package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 {@link TreeFell#decide} 的结论（顶层 record，纯 Java）。
 *
 * @param fell      推倒
 * @param cost      推倒要的能量 J
 * @param energy    车给的动能 J（车重夹到档次上限）
 * @param remaining 推倒后剩的朝树速度 m/s（没推倒 = 原速度）
 * @param reason    fell / too_slow / not_enough_energy / too_thick / shape_*（日志用）
 */
public record TreeVerdict(boolean fell, double cost, double energy, double remaining, String reason) {}
