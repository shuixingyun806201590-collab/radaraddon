package com.yourname.radaraddon.display;

import com.yourname.radaraddon.block.SensorDisplayBlock;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 将同朝向、同一平面上的显示器拼成矩形多块（最大 8×8）。
 * 支持竖直墙屏与水平平躺屏。Master = 面向屏幕时的左下角。
 * <p>
 * 平躺屏只要求 {@code facing} 一致；拼成时会把各格 {@code orientation} 统一到种子块，
 * 避免玩家转身放置导致 2×2 能拼、3×3 拼不上。
 */
public final class SensorDisplayAssembler {

    public static final int MAX_WIDTH = 8;
    public static final int MAX_HEIGHT = 8;

    private SensorDisplayAssembler() {}

    /** 从点击块出发，找最大填充矩形并写入 BE。 */
    public static boolean assemble(Level level, BlockPos clicked) {
        BlockState state = level.getBlockState(clicked);
        if (!(state.getBlock() instanceof SensorDisplayBlock)) return false;
        net.minecraft.world.level.block.Block panelType = state.getBlock();

        Direction facing = SensorDisplayLayout.facingOf(state);
        Direction orientation = SensorDisplayLayout.orientationOf(state);
        SensorDisplayLayout.Axes ax = SensorDisplayLayout.axes(facing, orientation);
        Direction right = ax.right();
        Direction up = ax.up();

        // 先向左下扩展找 master 候选（平躺只认 facing，不卡 orientation）
        BlockPos master = clicked;
        while (isPanel(level, master.relative(right.getOpposite()), facing, panelType)) {
            master = master.relative(right.getOpposite());
        }
        while (isPanel(level, master.relative(up.getOpposite()), facing, panelType)) {
            master = master.relative(up.getOpposite());
        }

        // 先沿 right 量出第一行连续长度，再沿 up 看有多少整行
        int width = 0;
        while (width < MAX_WIDTH && isPanel(level, master.relative(right, width), facing, panelType)) {
            width++;
        }
        if (width <= 0) return false;

        int height = 0;
        while (height < MAX_HEIGHT
                && rowClear(level, master.relative(up, height), right, width, facing, panelType)) {
            height++;
        }
        if (height <= 0) return false;

        // 以 master 格的 orientation 为准（竖屏恒为 NORTH）
        BlockState masterState = level.getBlockState(master);
        Direction unifyOrient = SensorDisplayLayout.orientationOf(masterState);
        if (facing.getAxis().isHorizontal()) {
            unifyOrient = Direction.NORTH;
        }

        for (int u = 0; u < width; u++) {
            for (int v = 0; v < height; v++) {
                BlockPos p = master.relative(right, u).relative(up, v);
                if (!isPanel(level, p, facing, panelType)) return false;
            }
        }

        for (int u = 0; u < width; u++) {
            for (int v = 0; v < height; v++) {
                BlockPos p = master.relative(right, u).relative(up, v);
                BlockEntity be = level.getBlockEntity(p);
                if (!(be instanceof SensorDisplayBlockEntity display)) continue;
                if (u == 0 && v == 0) {
                    display.setAsMaster(width, height, display.getSourcePos(), display.getMode());
                } else {
                    display.setAsSlave(master, u, v);
                }
                display.setChanged();
                BlockState st = level.getBlockState(p);
                boolean multi = width > 1 || height > 1;
                BlockState next = st;
                if (st.hasProperty(SensorDisplayBlock.ORIENTATION)) {
                    next = next.setValue(SensorDisplayBlock.ORIENTATION, unifyOrient);
                }
                if (st.hasProperty(SensorDisplayBlock.MULTIBLOCK)) {
                    next = next.setValue(SensorDisplayBlock.MULTIBLOCK, multi);
                }
                if (next != st) {
                    level.setBlock(p, next, 3);
                } else {
                    level.sendBlockUpdated(p, st, st, 3);
                }
            }
        }
        return true;
    }

    public static void disassemble(Level level, BlockPos any) {
        disassemble(level, any, null, null, null);
    }

    public static void disassemble(Level level, BlockPos any, Direction facingHint) {
        disassemble(level, any, facingHint, null, null);
    }

    /**
     * 拆开多块墙为独立单屏。
     *
     * @param skipSetBlock 正在被挖掉的格子：禁止对本格 {@code setBlock}
     */
    public static void disassemble(Level level, BlockPos any, Direction facingHint,
                                   @Nullable BlockPos skipSetBlock) {
        disassemble(level, any, facingHint, null, skipSetBlock);
    }

    public static void disassemble(Level level, BlockPos any, Direction facingHint,
                                   @Nullable Direction orientationHint,
                                   @Nullable BlockPos skipSetBlock) {
        Wall wall = resolveWall(level, any, facingHint, orientationHint);
        if (wall == null) return;

        SensorDisplayLayout.Axes ax = SensorDisplayLayout.axes(wall.facing, wall.orientation);
        Direction right = ax.right();
        Direction up = ax.up();
        for (int u = 0; u < wall.w; u++) {
            for (int v = 0; v < wall.h; v++) {
                BlockPos p = wall.masterPos.relative(right, u).relative(up, v);
                BlockEntity tbe = level.getBlockEntity(p);
                if (tbe instanceof SensorDisplayBlockEntity d) {
                    d.clearMultiblock();
                    d.setChanged();
                }
                if (skipSetBlock != null && skipSetBlock.equals(p)) continue;
                BlockState st = level.getBlockState(p);
                if (st.hasProperty(SensorDisplayBlock.MULTIBLOCK) && st.getValue(SensorDisplayBlock.MULTIBLOCK)) {
                    level.setBlock(p, st.setValue(SensorDisplayBlock.MULTIBLOCK, false), 3);
                } else if (!st.isAir() && tbe instanceof SensorDisplayBlockEntity) {
                    level.sendBlockUpdated(p, st, st, 3);
                }
            }
        }
    }

    public static void breakPanel(Level level, BlockPos broken, BlockState brokenState) {
        Direction facing = brokenState.hasProperty(SensorDisplayBlock.FACING)
                ? brokenState.getValue(SensorDisplayBlock.FACING) : null;
        Direction orientation = brokenState.hasProperty(SensorDisplayBlock.ORIENTATION)
                ? brokenState.getValue(SensorDisplayBlock.ORIENTATION) : null;
        disassemble(level, broken, facing, orientation, broken);
    }

    private record Wall(BlockPos masterPos, int w, int h, Direction facing, Direction orientation) {}

    @Nullable
    private static Wall resolveWall(Level level, BlockPos any, Direction facingHint,
                                    @Nullable Direction orientationHint) {
        BlockEntity be = level.getBlockEntity(any);
        if (be instanceof SensorDisplayBlockEntity display) {
            BlockPos masterPos = display.isMaster() ? display.getBlockPos() : display.getMasterPos();
            if (masterPos == null) {
                display.clearMultiblock();
                display.setChanged();
                return null;
            }
            BlockEntity mbe = level.getBlockEntity(masterPos);
            SensorDisplayBlockEntity master = mbe instanceof SensorDisplayBlockEntity m ? m : display;
            if (!(mbe instanceof SensorDisplayBlockEntity) && !display.isMaster()) {
                display.clearMultiblock();
                display.setChanged();
                return null;
            }
            int w = Math.max(1, master.getWidth());
            int h = Math.max(1, master.getHeight());
            Direction facing = facingHint;
            Direction orientation = orientationHint;
            BlockState masterState = level.getBlockState(masterPos);
            BlockState anyState = level.getBlockState(any);
            if (facing == null && masterState.hasProperty(SensorDisplayBlock.FACING)) {
                facing = masterState.getValue(SensorDisplayBlock.FACING);
            }
            if (facing == null && anyState.hasProperty(SensorDisplayBlock.FACING)) {
                facing = anyState.getValue(SensorDisplayBlock.FACING);
            }
            if (orientation == null && masterState.hasProperty(SensorDisplayBlock.ORIENTATION)) {
                orientation = masterState.getValue(SensorDisplayBlock.ORIENTATION);
            }
            if (orientation == null && anyState.hasProperty(SensorDisplayBlock.ORIENTATION)) {
                orientation = anyState.getValue(SensorDisplayBlock.ORIENTATION);
            }
            if (facing == null) {
                master.clearMultiblock();
                master.setChanged();
                if (display != master) {
                    display.clearMultiblock();
                    display.setChanged();
                }
                return null;
            }
            if (orientation == null) orientation = Direction.NORTH;
            return new Wall(masterPos, w, h, facing, orientation);
        }
        return resolveWallFromNeighbors(level, any, facingHint, orientationHint);
    }

    @Nullable
    private static Wall resolveWallFromNeighbors(Level level, BlockPos broken, Direction facingHint,
                                                 @Nullable Direction orientationHint) {
        if (facingHint == null) return null;
        Direction orientation = orientationHint != null ? orientationHint : Direction.NORTH;
        SensorDisplayLayout.Axes ax = SensorDisplayLayout.axes(facingHint, orientation);
        Direction right = ax.right();
        Direction up = ax.up();
        BlockPos[] probes = {
                broken.relative(right), broken.relative(right.getOpposite()),
                broken.relative(up), broken.relative(up.getOpposite())
        };
        for (BlockPos p : probes) {
            BlockEntity be = level.getBlockEntity(p);
            if (!(be instanceof SensorDisplayBlockEntity d)) continue;
            BlockPos masterPos = d.isMaster() ? d.getBlockPos() : d.getMasterPos();
            if (masterPos == null) continue;
            BlockEntity mbe = level.getBlockEntity(masterPos);
            if (!(mbe instanceof SensorDisplayBlockEntity master)) continue;
            int w = Math.max(1, master.getWidth());
            int h = Math.max(1, master.getHeight());
            if (w <= 1 && h <= 1 && !masterPos.equals(broken)) continue;
            boolean covers = false;
            for (int u = 0; u < w && !covers; u++) {
                for (int v = 0; v < h; v++) {
                    if (masterPos.relative(right, u).relative(up, v).equals(broken)) {
                        covers = true;
                        break;
                    }
                }
            }
            if (covers || masterPos.equals(broken)
                    || (d.getMasterPos() != null && d.getMasterPos().equals(masterPos))) {
                BlockState ms = level.getBlockState(masterPos);
                Direction o = ms.hasProperty(SensorDisplayBlock.ORIENTATION)
                        ? ms.getValue(SensorDisplayBlock.ORIENTATION) : orientation;
                return new Wall(masterPos, w, h, facingHint, o);
            }
        }
        return null;
    }

    private static boolean isPanel(Level level, BlockPos pos, Direction facing,
                                   net.minecraft.world.level.block.Block panelType) {
        BlockState s = level.getBlockState(pos);
        if (!s.is(panelType)) return false;
        if (!s.hasProperty(SensorDisplayBlock.FACING)) return false;
        return s.getValue(SensorDisplayBlock.FACING) == facing;
    }

    /** 从 base 起沿 right 连续 {@code width} 格是否都是同 facing 屏 */
    private static boolean rowClear(Level level, BlockPos base, Direction right, int width,
                                    Direction facing, net.minecraft.world.level.block.Block panelType) {
        for (int u = 0; u < width; u++) {
            if (!isPanel(level, base.relative(right, u), facing, panelType)) return false;
        }
        return true;
    }
}
