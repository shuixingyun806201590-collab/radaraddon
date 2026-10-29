package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;

/**
 * {@link ConsoleBuild} 改世界的窄口（PL-008 D6）：只管"这一格能不能放 / 放一块"。生产实现 {@link ConsoleBuildWorld}
 * （真方块、放置判定、不覆盖），回归测试用假世界。部件、线缆、成员重算走核心与面板 BE 本身，不经这里。
 */
public interface ConsoleBuildSite {

    enum Slot {
        /** 空气 / 可替换（草、雪层、水…）且没有实体挡着 */
        FREE,
        /** 已经是要放的那种方块（同朝向）：直接沿用 */
        SAME,
        /** 有别的方块（或实体挡着、超出建筑高度）：不覆盖 */
        BLOCKED,
        /** 区块没加载 */
        UNLOADED
    }

    /** 绝对坐标 {@code pos} 对于要放的 {@code want} 是什么情况。 */
    Slot slot(BlockPos pos, ConsoleBlueprint.Piece want);

    /** 放一块（面板/框架过 {@link ConsoleMembers#judge}，椅子过席位放置判定）；被拒或失败 → false。 */
    boolean place(BlockPos pos, ConsoleBlueprint.Piece want);

    /** 放完方块后让核心立即重算成员（面板拿到 CorePos，才能放部件、接线、登记椅子）。 */
    void refreshMembers();
}
