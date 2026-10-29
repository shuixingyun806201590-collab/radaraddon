package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/**
 * {@link ConsoleBuildSite} 的真世界实现（PL-008 D6）：只读已加载区块；空气 / 可替换方块才算能放，
 * 有实体挡着也不放（不把玩家埋进方块）；面板/框架过 {@link ConsoleMembers#judge}（两核心 / 32 / 64），
 * 椅子过 {@link ConsoleSeats#placeCode}（正对已通电面板、≤ 4 席）。放置走 {@code setBlock}，方块自己的 onPlace 照常触发成员重算与席位登记。
 */
public final class ConsoleBuildWorld implements ConsoleBuildSite {

    private final ServerLevel sl;
    private final ConsoleCoreBlockEntity core;

    public ConsoleBuildWorld(ServerLevel sl, ConsoleCoreBlockEntity core) {
        this.sl = sl;
        this.core = core;
    }

    @Override
    public Slot slot(BlockPos pos, ConsoleBlueprint.Piece want) {
        if (sl.isOutsideBuildHeight(pos)) return Slot.BLOCKED;
        BlockState now = ConsoleWorld.stateIfLoaded(sl, pos);
        if (now == null) return Slot.UNLOADED;
        BlockState target = stateFor(want);
        if (target == null) return Slot.BLOCKED;
        if (now.equals(target)) return Slot.SAME;
        if (!now.canBeReplaced()) return Slot.BLOCKED;
        if (!sl.isUnobstructed(target, pos, CollisionContext.empty())) return Slot.BLOCKED;
        return Slot.FREE;
    }

    @Override
    public boolean place(BlockPos pos, ConsoleBlueprint.Piece want) {
        BlockState target = stateFor(want);
        if (target == null || slot(pos, want) != Slot.FREE) return false;
        if (want.kind() == ConsoleBlueprint.Kind.SEAT) {
            if (ConsoleSeats.placeCode(sl, pos, want.dir()) != ConsoleSeatRules.SIT_OK) return false;
        } else if (ConsoleMembers.judge(pos, want.kind().node(), ConsoleWorld.probe(sl)) != ConsolePlaceVerdict.OK) {
            return false;
        }
        return sl.setBlock(pos, target, Block.UPDATE_ALL);
    }

    @Override
    public void refreshMembers() {
        core.recomputeMembers(sl);
    }

    /** 图纸方块 → 方块状态（只认操作台自己的方块）。 */
    @Nullable
    public static BlockState stateFor(ConsoleBlueprint.Piece p) {
        if (p == null) return null;
        switch (p.kind()) {
            case WALL:
                return p.dir() == null ? null : ConsoleContent.PANEL_WALL.defaultBlockState().setValue(ConsolePanelBlock.FACING, p.dir());
            case SLANT:
                return p.dir() == null ? null : ConsoleContent.PANEL_SLANT.defaultBlockState().setValue(ConsolePanelBlock.FACING, p.dir());
            case DESK:
                return p.dir() == null ? null : ConsoleContent.PANEL_DESK.defaultBlockState().setValue(ConsoleDeskPanelBlock.ORIENTATION, p.dir());
            case FRAME:
                return ConsoleContent.FRAME.defaultBlockState();
            case SEAT:
                return p.dir() == null || ConsoleSeatContent.SEAT == null ? null
                        : ConsoleSeatContent.SEAT.defaultBlockState().setValue(ConsoleSeatBlock.FACING, p.dir());
            default:
                return null;
        }
    }
}
