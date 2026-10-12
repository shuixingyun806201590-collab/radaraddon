package com.yourname.radaraddon.client.lesson;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** 没找到 TAOV nbt 时的船/机轮廓。必须顶层类。 */
public final class LessonHulls {

    private static List<LessonCell> shipCache;
    private static List<LessonCell> airCache;
    private static List<LessonCell> nbtShip;
    private static List<LessonCell> nbtAir;
    private static boolean nbtTried;

    private LessonHulls() {}

    public static List<LessonCell> hostileShip() {
        ensureNbt();
        if (nbtShip != null && !nbtShip.isEmpty()) return nbtShip;
        if (shipCache == null) shipCache = buildShip();
        return shipCache;
    }

    public static List<LessonCell> aircraft() {
        ensureNbt();
        if (nbtAir != null && !nbtAir.isEmpty()) return nbtAir;
        if (airCache == null) airCache = buildAir();
        return airCache;
    }

    public static boolean usedNbtShip() {
        ensureNbt();
        return nbtShip != null && !nbtShip.isEmpty();
    }

    public static boolean usedNbtAir() {
        ensureNbt();
        return nbtAir != null && !nbtAir.isEmpty();
    }

    private static void ensureNbt() {
        if (nbtTried) return;
        nbtTried = true;
        nbtShip = named("taov_core-goliah.nbt", 1800);
        if (nbtShip.isEmpty()) nbtShip = named("taov_core-midshipman_cainiao.nbt", 1800);
        nbtAir = named("taov_core-sparrow.nbt", 1200);
        if (nbtAir.isEmpty()) nbtAir = named("taov_core-swallow_t.nbt", 1200);
        if (nbtAir.isEmpty()) nbtAir = named("taov_core-flamingo.nbt", 1200);
    }

    /** AI 文件夹里的 VS 船体。空则退回轮廓。 */
    public static List<LessonCell> named(String fileName, int cap) {
        List<LessonCell> v = LessonTaovNbt.load(fileName, Math.max(200, cap));
        return v == null ? List.of() : v;
    }

    public static List<LessonCell> goliah() {
        List<LessonCell> v = named("taov_core-goliah.nbt", 1800);
        return v.isEmpty() ? hostileShip() : v;
    }

    public static List<LessonCell> sparrow() {
        List<LessonCell> v = named("taov_core-sparrow.nbt", 1200);
        return v.isEmpty() ? aircraft() : v;
    }

    public static List<LessonCell> midshipman() {
        List<LessonCell> v = named("taov_core-midshipman_cainiao.nbt", 1800);
        return v.isEmpty() ? hostileShip() : v;
    }

    public static List<LessonCell> prismarine() {
        List<LessonCell> v = named("taov_core-prismarine.nbt", 1800);
        return v.isEmpty() ? hostileShip() : v;
    }

    private static List<LessonCell> buildShip() {
        List<LessonCell> out = new ArrayList<>();
        BlockState hull = Blocks.GRAY_CONCRETE.defaultBlockState();
        BlockState deck = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState cabin = Blocks.CYAN_TERRACOTTA.defaultBlockState();
        BlockState dark = Blocks.GRAY_TERRACOTTA.defaultBlockState();
        for (int x = 0; x <= 16; x++) {
            int half = x < 3 ? 1 : (x > 13 ? 1 : 2);
            for (int z = -half; z <= half; z++) {
                out.add(new LessonCell(x, 0, z + 2, hull));
                if (x > 1 && x < 15) out.add(new LessonCell(x, 1, z + 2, deck));
            }
        }
        for (int x = 6; x <= 11; x++) {
            for (int z = 1; z <= 3; z++) {
                out.add(new LessonCell(x, 2, z, cabin));
            }
        }
        out.add(new LessonCell(9, 3, 2, dark));
        out.add(new LessonCell(9, 4, 2, Blocks.IRON_BARS.defaultBlockState()));
        return out;
    }

    private static List<LessonCell> buildAir() {
        List<LessonCell> out = new ArrayList<>();
        BlockState body = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState wing = Blocks.GRAY_CONCRETE.defaultBlockState();
        BlockState nose = Blocks.IRON_BLOCK.defaultBlockState();
        for (int x = 0; x <= 8; x++) {
            out.add(new LessonCell(x, 0, 2, body));
        }
        out.add(new LessonCell(8, 0, 2, nose));
        for (int z = 0; z <= 4; z++) {
            if (z == 2) continue;
            out.add(new LessonCell(4, 0, z, wing));
            out.add(new LessonCell(5, 0, z, wing));
        }
        out.add(new LessonCell(1, 1, 2, wing));
        out.add(new LessonCell(0, 1, 1, wing));
        out.add(new LessonCell(0, 1, 3, wing));
        return out;
    }

    public static List<LessonCell> lessonJet() {
        return buildAir();
    }

    public static List<LessonCell> tinyMissile() {
        List<LessonCell> out = new ArrayList<>();
        BlockState body = Blocks.ORANGE_TERRACOTTA.defaultBlockState();
        BlockState skin = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState nose = Blocks.IRON_BLOCK.defaultBlockState();
        out.add(new LessonCell(0, 0, 0, skin));
        out.add(new LessonCell(1, 0, 0, body));
        out.add(new LessonCell(2, 0, 0, body));
        out.add(new LessonCell(3, 0, 0, nose));
        out.add(new LessonCell(1, 0, 1, skin));
        out.add(new LessonCell(1, 0, -1, skin));
        return out;
    }
}
