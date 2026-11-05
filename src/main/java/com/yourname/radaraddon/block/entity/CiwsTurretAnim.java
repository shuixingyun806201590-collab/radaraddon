package com.yourname.radaraddon.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 近防炮炮塔动画：玩家 CIWS 与 AI CIWS 共用渲染。顶层接口，禁止做成内部类。
 */
public interface CiwsTurretAnim {
    Level getLevel();

    BlockPos getBlockPos();

    boolean isRemoved();

    BlockState getBlockState();

    float yawRad(float partial);

    float pitchRad(float partial);

    boolean firing();

    float fireAge(float partial);

    long clientTracerGameTime();

    void setClientTracerGameTime(long t);

    /** Client only: the fake rounds of the renderer (client.CiwsRounds), created on first fire. */
    com.yourname.radaraddon.aps.CiwsTracerBurst clientTracers();

    void setClientTracers(com.yourname.radaraddon.aps.CiwsTracerBurst burst);

    /** Client only: synced distance to the current target (update tag "TgtD"), 0 = none. */
    float clientTargetDist();
}
