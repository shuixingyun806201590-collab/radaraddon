package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** 面板 / 框架 / 核心共用的放置与拆除规则（TK-007 1.2/1.5）。 */
public final class ConsoleBlockRules {

    private ConsoleBlockRules() {}

    /** 放置前判定；拒绝时服务端在动作栏提示。客户端同样拒绝，免得出现幽灵方块。 */
    public static boolean mayPlace(BlockPlaceContext ctx, ConsoleNodeKind kind) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        ConsolePlaceVerdict v = ConsoleMembers.judge(pos, kind, ConsoleWorld.probe(level));
        if (v == ConsolePlaceVerdict.OK) return true;
        Player p = ctx.getPlayer();
        if (!level.isClientSide && p != null) {
            p.displayClientMessage(Component.translatable(v.langKey()), true);
        }
        return false;
    }

    public static void placed(Level level, BlockPos pos) {
        if (level.isClientSide || !VsPhysics.isLiveLevel(level)) return;
        ConsoleWorld.markCoresAround(level, pos, null);
    }

    public static void removed(Level level, BlockPos pos, @Nullable BlockPos knownCore) {
        if (level.isClientSide || !VsPhysics.isLiveLevel(level)) return;
        ConsoleWorld.markCoresAround(level, pos, knownCore);
    }
}
