package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;

import java.util.UUID;

/**
 * 背负电台（BP-1，用户 11-05：GPT 做的可背在背上的电台）在电台网里的站点键。电台网所有入口都按 {@link BlockPos} 认站点
 * （索引、呼叫收发方、客户端选中），背负电台没有方块，就给每个玩家一个固定的虚拟键：y 取 {@link #Y}，在任何维度的
 * 建筑高度之外（数据包允许的最低 -2032），不可能与真实方块重合；x/z 由玩家 UUID 定，换维度、重登都不变，发给他的呼叫不丢。
 * 纯规则，客户端（标签）与服务端共用。顶层类。
 */
public final class RadioWornKey {
    /** 在 BlockPos 打包范围内（-2048..2047），低于任何合法维度的最低建筑高度。 */
    public static final int Y = -2040;
    /** x/z 取值半径：±2^20，远小于 BlockPos 打包上限 ±2^25。 */
    public static final int SPAN = 1 << 20;

    private RadioWornKey() {}

    public static BlockPos of(UUID player) {
        long a = player.getMostSignificantBits(), b = player.getLeastSignificantBits();
        int x = (int) Math.floorMod(a ^ (a >>> 29), 2L * SPAN) - SPAN;
        int z = (int) Math.floorMod(b ^ (b >>> 31), 2L * SPAN) - SPAN;
        return new BlockPos(x, Y, z);
    }

    public static boolean isKey(BlockPos pos) {
        return pos != null && pos.getY() == Y;
    }

    /**
     * 别人右键点在背电台的人身上，点中的是不是背上的电台（BP-1，用户 11-05："其他玩家能对着该玩家背后的电台模型右键打开"）：
     * {@code lx/ly/lz} 是点中位置减去被点玩家脚底坐标，{@code bodyYawDeg} 是他的身体朝向；点在身体后半边、躯干高度（0.6..1.7 格）才算。
     */
    public static boolean onBack(float bodyYawDeg, double lx, double ly, double lz) {
        if (ly < 0.6 || ly > 1.7) return false;
        double a = Math.toRadians(bodyYawDeg);
        double fx = -Math.sin(a), fz = Math.cos(a); // Minecraft：yaw 0 朝 +Z（南），90 朝 -X（西）
        return lx * fx + lz * fz < 0;
    }
}
