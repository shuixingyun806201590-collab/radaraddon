package com.yourname.radaraddon.blueprint;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 库坞 15×8×4 线框粒子投影（边+角+底面网格），便于对准收纳区。
 */
public final class BayVolumeVisualizer {

    private BayVolumeVisualizer() {}

    public static void show(ServerLevel level, AABB box, boolean clear, ServerPlayer player) {
        Vector3f edge = clear
                ? new Vector3f(0.15f, 0.95f, 0.35f)
                : new Vector3f(1.0f, 0.25f, 0.15f);
        Vector3f corner = clear
                ? new Vector3f(0.4f, 1.0f, 1.0f)
                : new Vector3f(1.0f, 0.85f, 0.2f);
        Vector3f floor = clear
                ? new Vector3f(0.1f, 0.55f, 0.9f)
                : new Vector3f(0.7f, 0.2f, 0.15f);

        // 12 条棱
        edgeLine(level, box.minX, box.minY, box.minZ, box.maxX, box.minY, box.minZ, edge);
        edgeLine(level, box.minX, box.minY, box.maxZ, box.maxX, box.minY, box.maxZ, edge);
        edgeLine(level, box.minX, box.maxY, box.minZ, box.maxX, box.maxY, box.minZ, edge);
        edgeLine(level, box.minX, box.maxY, box.maxZ, box.maxX, box.maxY, box.maxZ, edge);

        edgeLine(level, box.minX, box.minY, box.minZ, box.minX, box.minY, box.maxZ, edge);
        edgeLine(level, box.maxX, box.minY, box.minZ, box.maxX, box.minY, box.maxZ, edge);
        edgeLine(level, box.minX, box.maxY, box.minZ, box.minX, box.maxY, box.maxZ, edge);
        edgeLine(level, box.maxX, box.maxY, box.minZ, box.maxX, box.maxY, box.maxZ, edge);

        edgeLine(level, box.minX, box.minY, box.minZ, box.minX, box.maxY, box.minZ, edge);
        edgeLine(level, box.maxX, box.minY, box.minZ, box.maxX, box.maxY, box.minZ, edge);
        edgeLine(level, box.minX, box.minY, box.maxZ, box.minX, box.maxY, box.maxZ, edge);
        edgeLine(level, box.maxX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ, edge);

        // 8 角加粗
        cornerBurst(level, box.minX, box.minY, box.minZ, corner);
        cornerBurst(level, box.maxX, box.minY, box.minZ, corner);
        cornerBurst(level, box.minX, box.minY, box.maxZ, corner);
        cornerBurst(level, box.maxX, box.minY, box.maxZ, corner);
        cornerBurst(level, box.minX, box.maxY, box.minZ, corner);
        cornerBurst(level, box.maxX, box.maxY, box.minZ, corner);
        cornerBurst(level, box.minX, box.maxY, box.maxZ, corner);
        cornerBurst(level, box.maxX, box.maxY, box.maxZ, corner);

        // 底面网格
        double step = 1.0;
        for (double x = box.minX; x <= box.maxX + 0.01; x += step) {
            edgeLine(level, x, box.minY + 0.05, box.minZ, x, box.minY + 0.05, box.maxZ, floor);
        }
        for (double z = box.minZ; z <= box.maxZ + 0.01; z += step) {
            edgeLine(level, box.minX, box.minY + 0.05, z, box.maxX, box.minY + 0.05, z, floor);
        }

        // 阻挡格高亮（仅扫描边框附近时太少；稀疏扫一遍内部）
        if (!clear) {
            Vector3f block = new Vector3f(1f, 0.1f, 0.1f);
            int minX = (int) Math.floor(box.minX);
            int minY = (int) Math.floor(box.minY);
            int minZ = (int) Math.floor(box.minZ);
            int maxX = (int) Math.ceil(box.maxX);
            int maxY = (int) Math.ceil(box.maxY);
            int maxZ = (int) Math.ceil(box.maxZ);
            for (int x = minX; x < maxX; x++) {
                for (int y = minY; y < maxY; y++) {
                    for (int z = minZ; z < maxZ; z++) {
                        var st = level.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
                        if (st.isAir() || st.canBeReplaced()) continue;
                        Vec3 c = Vec3.atCenterOf(new net.minecraft.core.BlockPos(x, y, z));
                        level.sendParticles(new DustParticleOptions(block, 1.2f),
                                c.x, c.y, c.z, 3, 0.2, 0.2, 0.2, 0);
                    }
                }
            }
        }

        if (player != null) {
            double sx = box.getXsize(), sy = box.getYsize(), sz = box.getZsize();
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(String.format(
                    clear ? "§a库坞范围 %.0f×%.0f×%.0f（绿线框=可放出）" : "§c库坞范围 %.0f×%.0f×%.0f（红线框=有阻挡，红点=障碍方块）",
                    sx, sy, sz)), false);
        }
    }

    private static void edgeLine(ServerLevel level, double x0, double y0, double z0,
                                 double x1, double y1, double z1, Vector3f color) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return;
        int n = Math.max(2, (int) Math.ceil(len / 0.35));
        DustParticleOptions dust = new DustParticleOptions(color, 1.0f);
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            level.sendParticles(dust, x0 + dx * t, y0 + dy * t, z0 + dz * t, 1, 0, 0, 0, 0);
        }
    }

    private static void cornerBurst(ServerLevel level, double x, double y, double z, Vector3f color) {
        level.sendParticles(new DustParticleOptions(color, 1.4f), x, y, z, 8, 0.08, 0.08, 0.08, 0);
    }
}
