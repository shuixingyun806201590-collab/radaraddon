package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 碾压判定（{@code TrackCrushPlan}，纯 Java）安排的一棵要推倒的树：主线程 {@code TrackCrushService} 照着交
 * {@link TreeFellService#start}。顶层 record，纯 Java，不可变。
 *
 * @param shape 认出的整棵树
 * @param dirX  倒向（单位水平向量）
 * @param dirZ  同上
 * @param push  初角速度 rad/s（{@link TreeFell#omega0}）
 * @param u     推树时的朝树速度 m/s
 * @param cost  推倒耗的能量 J（{@link TreeFell#cost}）
 * @param giant 巨型履带推的
 */
public record TreeFall(TreeShape shape, double dirX, double dirZ, double push, double u, double cost, boolean giant) {}
