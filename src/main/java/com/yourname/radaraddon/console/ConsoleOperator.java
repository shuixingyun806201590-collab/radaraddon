package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.ShipBlockAccess;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 谁在操作这台操作台（10-30 用户：不要求坐着，站着看得清更好操作）：坐在本台席位上的人在前，
 * 其次核心 {@link #NEAR} 格内站着的人（船上按 {@link ShipBlockAccess#isPlayerNear} 换算）。
 * 发射的操作员身份、动作栏提示（MARK / TO FC / 锁定 / 发射拒绝）都按这个找人。
 */
public final class ConsoleOperator {

    public static final double NEAR = 8.0;

    private ConsoleOperator() {}

    /** 坐着的在前，再是台边站着的；没人 → 空。 */
    public static List<ServerPlayer> at(@Nullable ServerLevel sl, @Nullable BlockPos core) {
        List<ServerPlayer> out = new ArrayList<>();
        if (sl == null || core == null) return out;
        for (ServerPlayer p : sl.players()) if (ConsoleSeats.isSeatedAt(p, core)) out.add(p);
        for (ServerPlayer p : sl.players()) {
            if (!out.contains(p) && ShipBlockAccess.isPlayerNear(p, sl, core, NEAR)) out.add(p);
        }
        return out;
    }

    /** 第一个操作员（坐着的优先）；没人 → null。 */
    @Nullable
    public static ServerPlayer first(@Nullable ServerLevel sl, @Nullable BlockPos core) {
        List<ServerPlayer> l = at(sl, core);
        return l.isEmpty() ? null : l.get(0);
    }
}
