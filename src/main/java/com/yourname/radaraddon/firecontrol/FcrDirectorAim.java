package com.yourname.radaraddon.firecontrol;

import net.minecraft.world.phys.Vec3;

/**
 * 火控视线指向（PL-008 FC-3）：操作台手动跟踪时，火控碟当前视线上、波门距离处的一点。顶层类（tick 路径数据）。
 *
 * @param point  世界坐标瞄准点
 * @param shipId 火控所在船（0 = 地面）
 * @param tick   写入时的 gameTime（过期即作废）
 */
public record FcrDirectorAim(Vec3 point, long shipId, long tick) {}
