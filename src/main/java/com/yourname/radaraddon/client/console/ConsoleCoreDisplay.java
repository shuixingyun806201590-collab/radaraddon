package com.yourname.radaraddon.client.console;

import net.minecraft.nbt.CompoundTag;

/**
 * 核心雷达机状态里只影响 CRT 画面的那几项（TK-007 §4.3 键 {@code Gain/Bright/Mti/AzM/RngM/IffU}），
 * 作为 CRT 显示参数未接线时的回退值（用户 D0 第 ③ 条；不变量 2 的唯一例外，只影响画面）。
 *
 * @param iffUntil IFF 询问显示截止（服务端 gameTime）
 * @param selected MARK 选中的目标船 ID（0 = 没选中；PPI 上画框）
 */
public record ConsoleCoreDisplay(float gain, float bright, boolean mti, float azMark, float rngMark, long iffUntil, long selected) {

    /** 从核心同步来的 {@code RadarSet} 复合标签读（缺键 = 0，与 {@code RadarSetState.load} 一致）。 */
    public static ConsoleCoreDisplay of(CompoundTag radarSet) {
        CompoundTag t = radarSet == null ? new CompoundTag() : radarSet;
        return new ConsoleCoreDisplay(t.getFloat("Gain"), t.getFloat("Bright"), t.getBoolean("Mti"),
                t.getFloat("AzM"), t.getFloat("RngM"), t.getLong("IffU"), t.getLong("Sel"));
    }

    /** 核心标线组：两项都是 0 视为"未设"（核心未接线的 IN 端口 = 0），不画。 */
    public boolean marksSet() {
        return azMark != 0f || rngMark > 0f;
    }
}
