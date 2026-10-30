package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.client.display.CrtPhosphor;
import com.yourname.radaraddon.client.display.CrtView;
import com.yourname.radaraddon.client.display.PpiPalette;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/**
 * CRT 显示参数解析（PL-008 D4，TK-007 §6 + 用户 D0 第 ③ 条）：<b>接了线用线上的值，没接线回退核心同步状态</b>，
 * 核心状态也没有（尚未同步）→ 中性显示。只影响画面，不碰雷达机（不变量 2 的唯一例外）。
 * <pre>
 * 端口       接线            未接线 · 核心已同步                    未接线 · 核心未知
 * az_mark    线值            核心 AzM（标线组非全 0 才画）           不画
 * rng_mark   线值            核心 RngM（&gt; 0 才画）                  不画
 * bright     线值（部件 Bright） 核心 Bright                        部件 Bright（滚轮本地亮度，默认 0.8）
 * (gain)     —（CRT 无此端口）  核心 Gain                          1
 * mti        线值≠0          核心 Mti                               关（画杂波）
 * iff        线值≠0          核心 IffU &gt; 当前 gameTime（询问 2 s 内） 关
 * 亮度系数 = CrtPhosphor.level(bright × gain)，0.4..1（不会全黑）
 * </pre>
 */
public final class ConsoleCrtParams {

    public static final float DEFAULT_BRIGHT = 0.8f;

    private ConsoleCrtParams() {}

    /**
     * @param state  CRT 部件状态（客户端同步值）
     * @param wired  端口 → 接线值（没接线返回 null）
     * @param core   核心显示状态（null = 尚未同步）
     */
    public static CrtView resolve(@Nullable CompoundTag state, Function<String, Float> wired,
                                  @Nullable ConsoleCoreDisplay core, long gameTime, PpiPalette palette) {
        Float wAz = wired.apply("az_mark");
        Float wRng = wired.apply("rng_mark");
        Float wBright = wired.apply("bright");
        Float wMti = wired.apply("mti");
        Float wIff = wired.apply("iff");
        boolean coreMarks = core != null && core.marksSet();

        float az = wAz != null ? wrap360(wAz) : (coreMarks ? wrap360(core.azMark()) : Float.NaN);
        float rng;
        if (wRng != null) rng = clamp01(wRng);
        else rng = coreMarks && core.rngMark() > 0f ? clamp01(core.rngMark()) : Float.NaN;

        boolean mti = wMti != null ? wMti != 0f : core != null && core.mti();
        boolean iff = wIff != null ? wIff != 0f : core != null && core.iffUntil() > gameTime;

        float local = state != null && state.contains("Bright") ? clamp01(state.getFloat("Bright")) : DEFAULT_BRIGHT;
        float bright = wBright != null ? clamp01(wBright) : (core != null ? clamp01(core.bright()) : local);
        float gain = core != null ? clamp01(core.gain()) : 1f;
        return new CrtView(palette, az, rng, mti, iff, CrtPhosphor.level(bright * gain));
    }

    static float clamp01(float v) {
        if (!Float.isFinite(v)) return 0f;
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    static float wrap360(float a) {
        if (!Float.isFinite(a)) return Float.NaN;
        float r = a % 360f;
        return r < 0 ? r + 360f : r;
    }
}
