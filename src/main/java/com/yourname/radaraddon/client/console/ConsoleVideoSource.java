package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsolePart;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * CRT 输入端口的客户端解析口（PL-008 D4）。接线系统（D2b）合入后把 {@link #resolver} 换成按线缆表解析的实现：
 * <ul>
 *   <li>{@link Resolver#video}：CRT 的 {@code video}（IN:V）接到哪台核心的哪个视频端口；没接 → null（画"无视频"）</li>
 *   <li>{@link Resolver#wired}：CRT 的显示参数端口（{@code az_mark/rng_mark/bright/mti/iff}）接了线时的当前值；
 *       没接 → null，{@link ConsoleCrtParams} 回退读核心同步状态（用户 D0 第 ③ 条，只影响画面）</li>
 * </ul>
 * 默认是桩（{@link #STUB}：面板有核心就返回 {@code {corePos, 部件本色}}，显示参数一律"未接线"）；
 * D3b 起客户端初始化装 {@link ConsoleWireResolver}（按 CRT 同步状态 + 客户端线缆表解析）。
 */
public final class ConsoleVideoSource {

    public interface Resolver {
        /** @param corePos 面板所属核心（客户端同步值，可空） */
        @Nullable
        ConsoleVideoRef video(BlockPos panelPos, ConsolePart part, @Nullable BlockPos corePos);

        /** 显示参数端口接线时的值；没接线返回 null。 */
        @Nullable
        Float wired(BlockPos panelPos, ConsolePart part, String port);
    }

    /** V 端口桩：返回 {@code {corePos, PPI/A/B}}（按 CRT 部件种类）。 */
    public static final Resolver STUB = new Resolver() {
        @Override
        public ConsoleVideoRef video(BlockPos panelPos, ConsolePart part, @Nullable BlockPos corePos) {
            ConsoleVideoKind k = part == null ? null : ConsoleVideoKind.nativeOf(part.type.id);
            return corePos == null || k == null ? null : new ConsoleVideoRef(corePos, k);
        }

        @Override
        public Float wired(BlockPos panelPos, ConsolePart part, String port) {
            return null;
        }
    };

    private static volatile Resolver resolver = STUB;

    private ConsoleVideoSource() {}

    public static Resolver resolver() {
        return resolver;
    }

    /** D2b 接线合入时调用一次（客户端初始化）；传 null 回到桩。 */
    public static void setResolver(@Nullable Resolver r) {
        resolver = r == null ? STUB : r;
    }
}
