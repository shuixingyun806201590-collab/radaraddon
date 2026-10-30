package com.yourname.radaraddon.console;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 操作权钩子（TK-007 §3.9）：第一期无所有权（创造），恒 true；核心保留 {@code Owner} 键位，第三期接队伍/IFF。
 * 入席（{@link ConsoleSeats#sit}）先问这里，拒绝 = {@code console.err.not_owner}（错误码 10 NOT_OWNER）。
 */
public final class ConsoleAccess {

    private ConsoleAccess() {}

    public static boolean mayOperate(@Nullable ServerPlayer player, @Nullable ConsoleCoreBlockEntity core) {
        return player != null && core != null;
    }
}
