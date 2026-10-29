package com.yourname.radaraddon.console;

import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;

/**
 * 操作台读世界：只读已加载区块（{@code getChunkNow}），不生成区块、不新建 BE。
 * 船坞坐标与世界坐标同样按方块坐标读（VS 船坞块就是普通已加载区块）。
 */
public final class ConsoleWorld {

    private ConsoleWorld() {}

    public static ConsoleNodeKind kindOf(Block block) {
        if (block instanceof ConsoleCoreBlock) return ConsoleNodeKind.CORE;
        if (block instanceof ConsolePanelBlock) return ConsoleNodeKind.PANEL;
        if (block instanceof ConsoleFrameBlock) return ConsoleNodeKind.FRAME;
        return ConsoleNodeKind.NONE;
    }

    public static Function<BlockPos, ConsoleNodeKind> probe(Level level) {
        return p -> {
            ChunkAccess now = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (!(now instanceof LevelChunk chunk)) return ConsoleNodeKind.UNLOADED;
            if (level.isOutsideBuildHeight(p)) return ConsoleNodeKind.NONE;
            return kindOf(chunk.getBlockState(p).getBlock());
        };
    }

    @Nullable
    public static BlockState stateIfLoaded(Level level, BlockPos p) {
        ChunkAccess now = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        return now instanceof LevelChunk chunk ? chunk.getBlockState(p) : null;
    }

    /** 已加载且是席位椅 → 它的朝向；否则 null（D6 布局快照记椅子用）。 */
    @Nullable
    public static Direction seatFacing(Level level, BlockPos p) {
        BlockState s = stateIfLoaded(level, p);
        return s != null && s.getBlock() instanceof ConsoleSeatBlock ? s.getValue(ConsoleSeatBlock.FACING) : null;
    }

    @Nullable
    public static ConsoleCoreBlockEntity core(Level level, @Nullable BlockPos pos) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        return be instanceof ConsoleCoreBlockEntity c && !c.isRemoved() ? c : null;
    }

    @Nullable
    public static ConsolePanelBlockEntity panel(Level level, @Nullable BlockPos pos) {
        BlockEntity be = ExistingBlockEntities.get(level, pos);
        return be instanceof ConsolePanelBlockEntity p && !p.isRemoved() ? p : null;
    }

    /**
     * 某格操作台方块放下/拆掉后，让与它连通的核心下一 tick 重算。
     * 拆框架没有 BE 可查，只能从六个邻居各量一次（访问上限保护）。
     */
    public static void markCoresAround(Level level, BlockPos pos, @Nullable BlockPos knownCore) {
        if (level == null || level.isClientSide || pos == null) return;
        Set<BlockPos> cores = new LinkedHashSet<>();
        if (knownCore != null) cores.add(knownCore);
        Function<BlockPos, ConsoleNodeKind> probe = probe(level);
        if (probe.apply(pos) != ConsoleNodeKind.NONE) {
            cores.addAll(ConsoleMembers.measure(pos, probe, ConsoleMembers.MEASURE_CAP).cores());
        }
        for (var d : net.minecraft.core.Direction.values()) {
            BlockPos n = pos.relative(d);
            ConsoleNodeKind k = probe.apply(n);
            if (k == ConsoleNodeKind.NONE || k == ConsoleNodeKind.UNLOADED) continue;
            cores.addAll(ConsoleMembers.measure(n, probe, ConsoleMembers.MEASURE_CAP).cores());
        }
        for (BlockPos c : cores) {
            ConsoleCoreBlockEntity core = core(level, c);
            if (core != null) core.markMembersDirty();
        }
    }
}
