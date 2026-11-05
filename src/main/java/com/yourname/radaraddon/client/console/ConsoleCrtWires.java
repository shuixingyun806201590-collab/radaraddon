package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleCableEnd;
import com.yourname.radaraddon.console.ConsoleCorePorts;
import com.yourname.radaraddon.console.ConsoleGraph;
import com.yourname.radaraddon.console.ConsolePart;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * CRT 输入端口的客户端解析（PL-008 D3b，替换 D4 的 V 桩；纯函数，不碰 Minecraft 客户端）：
 * <ul>
 *   <li>视频：CRT 状态 {@code Video}（服务端图写入并同步，拆线回 0）→ {@code {核心, PPI/A/B}}；0 → null（画"无视频"）。
 *       画什么由接上的核心视频端口决定，不由 CRT 种类决定。</li>
 *   <li>显示参数：客户端线缆表（包 3）里这个端口<b>有入线</b> → 用同步来的接线值（{@code AzMark/RngMark/Bright/Mti/Iff}）；
 *       没入线 → null，{@link ConsoleCrtParams} 回退核心显示状态（D0 ③）。</li>
 * </ul>
 */
public final class ConsoleCrtWires {

    private ConsoleCrtWires() {}

    @Nullable
    public static ConsoleVideoRef video(@Nullable ConsolePart part, @Nullable BlockPos corePos) {
        if (part == null || corePos == null || !part.type.isCrt()) return null;
        ConsoleVideoKind k = kindOf(part.state.getByte("Video"));
        return k == null ? null : new ConsoleVideoRef(corePos, k);
    }

    /** {@code Video} 值 → 种类（{@link ConsoleCorePorts#VIDEO_PPI} 1 / A 2 / B 3）；其余 null。 */
    @Nullable
    public static ConsoleVideoKind kindOf(int video) {
        switch (video) {
            case ConsoleCorePorts.VIDEO_PPI: return ConsoleVideoKind.PPI;
            case ConsoleCorePorts.VIDEO_A: return ConsoleVideoKind.A;
            case ConsoleCorePorts.VIDEO_B: return ConsoleVideoKind.B;
            case ConsoleCorePorts.VIDEO_E: return ConsoleVideoKind.E;
            case ConsoleCorePorts.VIDEO_FC: return ConsoleVideoKind.FC;
            default: return null;
        }
    }

    /** 显示参数端口接了线 → 接线值；没接（或核心线缆表未到）→ null。 */
    @Nullable
    public static Float wired(@Nullable ConsoleGraph graph, @Nullable BlockPos corePos, BlockPos panelPos,
                              @Nullable ConsolePart part, String port) {
        if (graph == null || corePos == null || panelPos == null || part == null || !part.type.isCrt()) return null;
        if (graph.inbound(ConsoleCableEnd.part(corePos, panelPos, part.cell, port)) == null) return null;
        return valueOf(part.state, port);
    }

    @Nullable
    static Float valueOf(CompoundTag s, String port) {
        switch (port) {
            case "az_mark": return s.getFloat("AzMark");
            case "rng_mark": return s.getFloat("RngMark");
            case "bright": return s.getFloat("Bright");
            case "mti": return s.getBoolean("Mti") ? 1f : 0f;
            case "iff": return s.getBoolean("Iff") ? 1f : 0f;
            default: return null;
        }
    }
}
