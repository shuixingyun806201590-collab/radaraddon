package com.yourname.radaraddon.console;

import net.minecraft.nbt.CompoundTag;

/**
 * {@link ConsoleValuePacket} 的一条变化（网络字段类型 → 顶层类，AGENTS 防回归约束）。
 *
 * @param cell        部件左下格
 * @param type        部件类型（客户端校验与解码用）
 * @param state       只含该类型同步字段的状态
 * @param leaseEntity 当前租约持有者实体 id，0 = 无
 */
public record ConsoleValueEntry(int cell, ConsolePartType type, CompoundTag state, int leaseEntity) {}
