package com.yourname.radaraddon.client.lesson;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * GAL-2 思索场景的搭台工具：海 / 地面 / 甲板、按注册名放方块（缺模组时退回铁块）、索引区间、时间轴拍子。
 * 只用原版与本模组已有方块，不加美术资源。必须顶层类。
 */
public final class LessonStage {

    private LessonStage() {}

    public static void sea(LessonSpec s) {
        BlockState a = Blocks.DARK_PRISMARINE.defaultBlockState();
        BlockState b = Blocks.PRISMARINE.defaultBlockState();
        BlockState rim = Blocks.CYAN_TERRACOTTA.defaultBlockState();
        for (int x = 0; x <= 24; x++) {
            for (int z = 0; z <= 24; z++) {
                BlockState st = ((x + z) & 1) == 0 ? a : b;
                if (x == 0 || z == 0 || x == 24 || z == 24) st = rim;
                s.add(new LessonCell(x, 0, z, st).tagged("sea", false));
            }
        }
    }

    /** 陆地：草与小路，角色 deck（有演员时也照画）。 */
    public static int ground(LessonSpec s) {
        int first = s.cells.size();
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState path = Blocks.DIRT_PATH.defaultBlockState();
        for (int x = 0; x <= 24; x++) {
            for (int z = 0; z <= 24; z++) {
                boolean road = z >= 10 && z <= 14;
                s.add(new LessonCell(x, 0, z, road ? path : grass).tagged("deck", false));
            }
        }
        return first;
    }

    /** 矩形甲板 [x0,x1]×[z0,z1]，边缘用去皮原木。返回第一格索引。 */
    public static int deck(LessonSpec s, int x0, int z0, int x1, int z1, int y, BlockState inner, BlockState rim) {
        int first = s.cells.size();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                boolean edge = x == x0 || z == z0 || x == x1 || z == z1;
                s.add(new LessonCell(x, y, z, edge ? rim : inner).tagged("deck", false));
            }
        }
        return first;
    }

    public static int deck(LessonSpec s, int x0, int z0, int x1, int z1, int y) {
        return deck(s, x0, z0, x1, z1, y, Blocks.SPRUCE_PLANKS.defaultBlockState(),
                Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
    }

    public static int add(LessonSpec s, int x, int y, int z, String id, Direction dir, String role) {
        int i = s.cells.size();
        s.add(new LessonCell(x, y, z, facing(id, dir)).tagged(role, false));
        return i;
    }

    public static int put(LessonSpec s, int x, int y, int z, BlockState st, String role) {
        int i = s.cells.size();
        s.add(new LessonCell(x, y, z, st).tagged(role, false));
        return i;
    }

    public static BlockState facing(String id, Direction dir) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) {
            if (id.endsWith("shaft")) return Blocks.IRON_BARS.defaultBlockState();
            return Blocks.IRON_BLOCK.defaultBlockState();
        }
        BlockState st = block.defaultBlockState();
        if (dir != null && st.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && dir.getAxis().isHorizontal()) {
            st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
        }
        if (dir != null && st.hasProperty(BlockStateProperties.FACING)) {
            st = st.setValue(BlockStateProperties.FACING, dir);
        }
        if (dir != null && st.hasProperty(BlockStateProperties.AXIS)) {
            st = st.setValue(BlockStateProperties.AXIS, dir.getAxis());
        }
        return st;
    }

    public static int[] range(int a, int bInclusive) {
        if (a < 0 || bInclusive < a) return new int[0];
        int[] out = new int[bInclusive - a + 1];
        for (int i = 0; i < out.length; i++) out[i] = a + i;
        return out;
    }

    public static int[] upTo(LessonSpec s, int a) {
        return range(a, s.cells.size() - 1);
    }

    public static int[] one(int i) {
        return i < 0 ? new int[0] : new int[]{i};
    }

    /** 时间轴一拍：at、字幕、显出哪些格、特效、特效格、描边格、镜头。 */
    public static LessonCue beat(int at, String text, int[] reveal, String fx, int fxCell, int outline,
                                 float yaw, float pitch) {
        return new LessonCue(at, text, reveal, fx, fxCell, -1, outline, yaw, pitch);
    }

    /** 小飞机外形：机身沿 +X，原版方块。 */
    public static List<LessonCell> jet() {
        return LessonHulls.lessonJet();
    }

    /** 小坦克外形（演员用）：车体、炮塔、炮管，两侧本模组履带块。 */
    public static List<LessonCell> tank() {
        List<LessonCell> out = new ArrayList<>();
        BlockState hull = Blocks.GREEN_TERRACOTTA.defaultBlockState();
        BlockState top = Blocks.MOSS_BLOCK.defaultBlockState();
        BlockState gun = Blocks.IRON_BARS.defaultBlockState();
        for (int x = 0; x <= 5; x++) {
            out.add(new LessonCell(x, 0, 0, facing("radaraddon:track_light", Direction.EAST)));
            out.add(new LessonCell(x, 0, 4, facing("radaraddon:track_light", Direction.EAST)));
            for (int z = 1; z <= 3; z++) out.add(new LessonCell(x, 0, z, hull));
        }
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) out.add(new LessonCell(x, 1, z, top));
        }
        for (int x = 4; x <= 7; x++) out.add(new LessonCell(x, 1, 2, gun));
        return out;
    }
}
