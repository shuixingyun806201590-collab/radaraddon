package com.yourname.radaraddon.magazine;

import net.minecraft.core.BlockPos;

import java.util.List;

/** 装填时长。顶层类，给界面和服务端共用。 */
public final class MagazineFeedTime {

    private MagazineFeedTime() {}

    /** 0–100。100 最快，殉爆也最高。 */
    public static int clampEfficiency(int value) {
        return Math.max(0, Math.min(100, value));
    }

    public static int distance(List<BlockPos> members, BlockPos mount) {
        if (mount == null) return 8;
        int best = Integer.MAX_VALUE;
        if (members != null) {
            for (BlockPos p : members) {
                if (p == null) continue;
                int d = Math.abs(p.getX() - mount.getX())
                        + Math.abs(p.getY() - mount.getY())
                        + Math.abs(p.getZ() - mount.getZ());
                if (d < best) best = d;
            }
        }
        if (best == Integer.MAX_VALUE) return 8;
        return Math.max(1, best);
    }

    /**
     * 从深库到炮闩的一整轮，tick。
     * 体积 1、距离 2、大炮弹、效率 100、1 包药 = 80 tick（4 秒）。
     * 体积 27、距离 8、大炮弹、效率 50、1 包药 = 160 tick（8 秒）。
     */
    public static int cycleTicks(int shellSize, int distance, int volume, int powder, int efficiency) {
        int size = shellSize <= 1 ? 1 : shellSize <= 2 ? 2 : 4;
        int shell = size <= 1 ? 21 : size == 2 ? 51 : 72;
        int raw = shell
                + Math.max(1, distance) * 2
                + Math.max(0, volume - 1) * 4 / 13
                + Math.max(0, powder) * 4;
        double pace = 0.25 + 0.75 * (clampEfficiency(efficiency) / 100.0);
        return Math.max(8, (int) Math.round(raw / pace));
    }

    public static int hoistTicks(int cycle) {
        return Math.max(4, (int) Math.round(cycle * 0.70));
    }

    public static int ramTicks(int cycle) {
        return Math.max(2, cycle - hoistTicks(cycle));
    }

    public static float cookoffChance(float base, int efficiency) {
        float mul = 1f + 1.25f * (clampEfficiency(efficiency) / 100f);
        return Math.min(0.92f, base * mul);
    }

    public static String secondsText(int ticks) {
        return String.format("%.1f秒", ticks / 20.0);
    }
}
