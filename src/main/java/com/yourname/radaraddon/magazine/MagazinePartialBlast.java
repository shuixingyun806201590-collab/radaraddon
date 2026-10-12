package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;

import java.util.List;

/**
 * 弹药库殉爆对周围方块：照搬 CBC 机炮 {@link CreateBigCannons#BLOCK_DAMAGE}，
 * 累加耐久裂纹，打满才碎，不走原版/HE 直接抹块。
 * <p>
 * 封闭舱室：六向短探，≥5 向碰到墙则把<strong>最大伤</strong>打在最弱的墙（含天花板）和地板上。
 */
public final class MagazinePartialBlast {

    private static final int[][] AXES = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private MagazinePartialBlast() {}

    public static BlockPos centroid(List<BlockPos> members, BlockPos fallback) {
        if (members == null || members.isEmpty()) return fallback;
        long x = 0, y = 0, z = 0;
        for (BlockPos p : members) {
            x += p.getX();
            y += p.getY();
            z += p.getZ();
        }
        int n = members.size();
        return BlockPos.containing(x / (double) n, y / (double) n, z / (double) n);
    }

    public static double radius(int volume, int ammoCount, List<BlockPos> members) {
        double ext = 0.5;
        if (members != null && !members.isEmpty()) {
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos p : members) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
                minZ = Math.min(minZ, p.getZ());
                maxX = Math.max(maxX, p.getX());
                maxY = Math.max(maxY, p.getY());
                maxZ = Math.max(maxZ, p.getZ());
            }
            double dx = maxX - minX + 1;
            double dy = maxY - minY + 1;
            double dz = maxZ - minZ + 1;
            ext = 0.5 * Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        double r = ext
                + MagazineConfig.COOKOFF_PARTIAL_RADIUS_BASE
                + Math.cbrt(Math.max(1, volume)) * MagazineConfig.COOKOFF_PARTIAL_RADIUS_CBRT
                + Math.min(3.0, ammoCount * 0.015);
        return Math.min(MagazineConfig.COOKOFF_PARTIAL_RADIUS_MAX, r);
    }

    public static int centerAdded(int volume, int ammoCount) {
        float added = MagazineConfig.COOKOFF_PARTIAL_ADDED_BASE
                + (float) (Math.cbrt(Math.max(1, volume)) * MagazineConfig.COOKOFF_PARTIAL_ADDED_CBRT)
                + ammoCount * 0.05f;
        return Math.max(4, Math.round(Math.min(MagazineConfig.COOKOFF_PARTIAL_ADDED_MAX, added)));
    }

    public static int pulses(boolean large, boolean tiny) {
        if (large) return 5;
        if (tiny) return 3;
        return 4;
    }

    public static int pulseGapTicks(boolean large, boolean tiny) {
        if (large) return 80;
        if (tiny) return 100;
        return 110;
    }

    /**
     * 立刻打一拍，再按药架连响节奏补拍（木板会慢慢裂开碎掉，装甲只留裂纹）。
     */
    public static void applyAndSchedule(ServerLevel level, BlockPos origin,
                                        int volume, int ammoCount, List<BlockPos> members,
                                        boolean large, boolean tiny) {
        if (level == null || origin == null) return;
        double radius = radius(volume, ammoCount, members);
        int added = centerAdded(volume, ammoCount);
        int n = pulses(large, tiny);
        int gap = pulseGapTicks(large, tiny);
        Enclosure enc = scanEnclosure(level, origin, radius, volume);
        pulse(level, origin, radius, added, enc);
        for (int i = 1; i < n; i++) {
            int delay = i * gap;
            MianbaosModernwarfareMod.queueServerWork(delay, () -> pulse(level, origin, radius, added, enc));
        }
        MagazineDiagLog.ok("COOKOFF",
                "partialBlast origin=" + origin
                        + " r=" + String.format("%.1f", radius)
                        + " added=" + added
                        + " pulses=" + n
                        + " gap=" + gap
                        + " enc=" + enc);
    }

    static void pulse(ServerLevel level, BlockPos origin, double radius, int centerAdded, Enclosure enc) {
        if (level == null || origin == null || radius <= 0 || centerAdded <= 0) return;
        try {
            if (CBCConfigs.SERVER.munitions.damageRestriction.get().explosiveInteraction()
                    == Level.ExplosionInteraction.NONE) {
                return;
            }
        } catch (Throwable ignored) {
            return;
        }
        int r = (int) Math.ceil(radius);
        int hit = 0;
        int focused = 0;
        try {
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (dist > radius) continue;
                        double t = 1.0 - dist / Math.max(0.001, radius);
                        if (t < 0.08) continue;
                        BlockPos pos = origin.offset(dx, dy, dz);
                        BlockState state = level.getBlockState(pos);
                        if (skip(state)) continue;
                        float hardness = state.getDestroySpeed(level, pos);
                        if (hardness < 0f) continue;
                        int added = Math.max(1, (int) Math.round(centerAdded * t * t));
                        if (enc != null && enc.enclosed && enc.onFocus(pos)) {
                            added = Math.max(added, centerAdded);
                            focused++;
                        }
                        CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos, added, state, level);
                        hit++;
                    }
                }
            }
        } catch (Throwable t) {
            MagazineDiagLog.anomaly("COOKOFF", "partialBlast pulse failed: " + t.getMessage());
            return;
        }
        MagazineDiagLog.info("COOKOFF", "partialPulse blocks=" + hit + " focused=" + focused + " origin=" + origin);
    }

    /**
     * 六向各走最多 ~12 格：O(几十) 次 getBlockState。≥5 向碰到实心即封闭。
     * 最弱墙 = 四壁+天花板里平均硬度最低的那面；地板另外永远吃最大伤。
     */
    static Enclosure scanEnclosure(ServerLevel level, BlockPos origin, double radius, int volume) {
        int probeMax = Math.min(MagazineConfig.COOKOFF_ENCLOSED_PROBE_MAX,
                Math.max(6, (int) Math.ceil(radius * 0.85)));
        int closed = 0;
        FaceHit floor = null;
        FaceHit weak = null;
        double weakStr = Double.POSITIVE_INFINITY;
        for (int[] axis : AXES) {
            int ax = axis[0], ay = axis[1], az = axis[2];
            FaceHit hit = probeAxis(level, origin, ax, ay, az, probeMax);
            if (hit == null) continue;
            closed++;
            if (ay < 0) {
                floor = hit;
                continue;
            }
            if (hit.strength < weakStr) {
                weakStr = hit.strength;
                weak = hit;
            }
        }
        boolean enclosed = closed >= MagazineConfig.COOKOFF_ENCLOSED_MIN_FACES;
        int patch = Math.min(5, 2 + (int) Math.cbrt(Math.max(1, volume)));
        Enclosure enc = new Enclosure(enclosed, weak, floor, patch);
        MagazineDiagLog.info("COOKOFF",
                "enclosure closed=" + closed + "/6 probe=" + probeMax
                        + " enclosed=" + enclosed
                        + " weak=" + (weak == null ? "-" : faceName(weak) + "@" + weak.hit + " str=" + String.format("%.1f", weak.strength))
                        + " floor=" + (floor == null ? "-" : floor.hit.toString()));
        return enc;
    }

    private static FaceHit probeAxis(ServerLevel level, BlockPos origin, int ax, int ay, int az, int max) {
        for (int i = 1; i <= max; i++) {
            BlockPos p = origin.offset(ax * i, ay * i, az * i);
            BlockState state = level.getBlockState(p);
            if (passThrough(state, level, p)) continue;
            double str = sampleFace(level, p, ax, ay, az);
            return new FaceHit(ax, ay, az, p.immutable(), str);
        }
        return null;
    }

    /** 3×3 面片平均硬度；空气算 0，所以带门/窗的墙更弱。 */
    private static double sampleFace(ServerLevel level, BlockPos hit, int ax, int ay, int az) {
        double sum = 0;
        int n = 0;
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                BlockPos p;
                if (ax != 0) p = hit.offset(0, a, b);
                else if (ay != 0) p = hit.offset(a, 0, b);
                else p = hit.offset(a, b, 0);
                BlockState s = level.getBlockState(p);
                n++;
                if (com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(s)
                        || s.is(RadarAddonMod.AMMO_MAGAZINE.get())) continue;
                float h = s.getDestroySpeed(level, p);
                if (h < 0f) sum += 1000.0;
                else sum += h;
            }
        }
        return n == 0 ? 1000.0 : sum / n;
    }

    private static boolean passThrough(BlockState state, ServerLevel level, BlockPos pos) {
        if (skip(state)) return true;
        if (!state.blocksMotion()) return true;
        float h = state.getDestroySpeed(level, pos);
        return h == 0f;
    }

    private static boolean skip(BlockState state) {
        return com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(state)
                || state.is(RadarAddonMod.AMMO_MAGAZINE.get());
    }

    private static String faceName(FaceHit h) {
        if (h.ax > 0) return "+X";
        if (h.ax < 0) return "-X";
        if (h.ay > 0) return "CEIL";
        if (h.ay < 0) return "FLOOR";
        if (h.az > 0) return "+Z";
        return "-Z";
    }

    record FaceHit(int ax, int ay, int az, BlockPos hit, double strength) {}

    record Enclosure(boolean enclosed, FaceHit weak, FaceHit floor, int patch) {
        boolean onFocus(BlockPos pos) {
            if (!enclosed) return false;
            return onPatch(pos, weak, patch) || onPatch(pos, floor, patch);
        }

        private static boolean onPatch(BlockPos pos, FaceHit face, int patch) {
            if (face == null || pos == null) return false;
            return planeMatch(pos, face.hit, face.ax, face.ay, face.az, patch)
                    || planeMatch(pos, face.hit.offset(face.ax, face.ay, face.az),
                    face.ax, face.ay, face.az, patch);
        }

        private static boolean planeMatch(BlockPos pos, BlockPos plane, int ax, int ay, int az, int patch) {
            if (ax != 0) {
                return pos.getX() == plane.getX()
                        && chebyshev(pos.getY() - plane.getY(), pos.getZ() - plane.getZ()) <= patch;
            }
            if (ay != 0) {
                return pos.getY() == plane.getY()
                        && chebyshev(pos.getX() - plane.getX(), pos.getZ() - plane.getZ()) <= patch;
            }
            return pos.getZ() == plane.getZ()
                    && chebyshev(pos.getX() - plane.getX(), pos.getY() - plane.getY()) <= patch;
        }

        private static int chebyshev(int a, int b) {
            return Math.max(Math.abs(a), Math.abs(b));
        }

        @Override
        public String toString() {
            if (!enclosed) return "open";
            return "closed weak=" + (weak == null ? "-" : faceName(weak))
                    + " floor=" + (floor != null)
                    + " patch=" + patch;
        }
    }
}
