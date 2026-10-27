package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.catapult.CatapultLink;

/**
 * 某架飞机的前轮此刻在哪条弹射器的挂钩区里（还没挂上）。顶层 record。
 *
 * @param link     那条弹射器
 * @param gameTime 弹射器本体登记时的游戏刻
 */
public record CatapultZone(CatapultLink link, long gameTime) {
}
