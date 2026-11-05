package com.yourname.radaraddon.client.vsr;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vsr.ShipChunkStats;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * VSR-1 client diagnosis ({@code /radar_client ship_probe [radius]}): for up to {@link #MAX_SHIPS} nearby ships,
 * per VS active chunk whether the client holds it (a), Embeddium's state of each non-empty section (ready /
 * pending / empty mesh / missing), client chunks with blocks that VS does not list as active or that lie outside
 * the claim (c), and chunks outside the client's frozen ship AABB (b, only matters for the vanilla renderer).
 * Prints a verdict per ship; full detail goes to latest.log. Read-only.
 */
public final class ShipRenderProbeClient {
    static final int MAX_SHIPS = 3;
    static final int DETAIL_PER_SHIP = 6;
    /** Ring of chunks around the active set searched for client chunks VS would not draw. */
    static final int RING = 2;

    private ShipRenderProbeClient() {}

    public static List<String> probe(double radius) {
        List<String> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !VsPhysics.isLiveLevel(level)) {
            out.add("[VSR] 不在世界里");
            return out;
        }
        Vec3 p = mc.player.position();
        List<Object> near = new ArrayList<>();
        for (Object ship : VsPhysics.allShips(level)) {
            if (VsPhysics.knownElsewhere(level, ship)) continue;
            AABB box = worldBox(ship);
            if (box != null && ShipRenderHealPlan.withinRadius(p.x, p.y, p.z, box.minX, box.minY, box.minZ,
                    box.maxX, box.maxY, box.maxZ, radius)) near.add(ship);
        }
        near.sort(Comparator.comparingDouble(s -> {
            AABB b = worldBox(s);
            return ShipRenderHealPlan.distSqToBox(p.x, p.y, p.z, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
        }));
        if (near.isEmpty()) out.add("[VSR] 半径 " + (int) radius + " 内没有船");
        boolean embeddium = EmbeddiumSectionProbe.available();
        for (int i = 0; i < Math.min(MAX_SHIPS, near.size()); i++) probeShip(level, near.get(i), embeddium, out);
        if (near.size() > MAX_SHIPS) out.add("[VSR] 另有 " + (near.size() - MAX_SHIPS) + " 艘未列出，缩小半径");
        return out;
    }

    private static AABB worldBox(Object ship) {
        AABB box = VsPhysics.worldBounds(ship);
        if (box != null) return box;
        Vec3 c = VsPhysics.worldPos(ship);
        return c == null ? null : new AABB(c, c);
    }

    private static void probeShip(ClientLevel level, Object ship, boolean embeddium, List<String> out) {
        long id = VsPhysics.shipId(ship);
        long[] active = VsPhysics.activeChunks(ship);
        Set<Long> activeSet = new HashSet<>();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long key : active) {
            activeSet.add(key);
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            minX = Math.min(minX, cx); maxX = Math.max(maxX, cx); minZ = Math.min(minZ, cz); maxZ = Math.max(maxZ, cz);
        }
        AABB yard = VsPhysics.localBounds(ship);
        int present = 0, missing = 0, nonEmpty = 0, outsideClaim = 0, outsideAabb = 0, notActive = 0;
        int[] states = new int[6];
        List<String> detail = new ArrayList<>();
        for (long key : active) {
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            if (!VsPhysics.inChunkClaim(ship, cx, cz)) outsideClaim++;
            LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
            if (chunk == null) {
                missing++;
                detail.add("  chunk " + cx + "," + cz + " 客户端没有数据");
                continue;
            }
            present++;
            int[] stats = ShipChunkStats.of(chunk);
            if (stats[0] == 0) continue;
            nonEmpty++;
            if (yard != null && !chunkInBox(cx, cz, yard)) outsideAabb++;
            StringBuilder bad = new StringBuilder();
            for (int sy = level.getMinSection(); sy < level.getMaxSection(); sy++) {
                LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                if (section == null || section.hasOnlyAir()) continue;
                int st = embeddium ? EmbeddiumSectionProbe.state(level, cx, sy, cz) : EmbeddiumSectionProbe.UNKNOWN;
                states[Math.max(0, Math.min(states.length - 1, st))]++;
                if (st != EmbeddiumSectionProbe.OK && st != EmbeddiumSectionProbe.UNKNOWN) {
                    bad.append(" y").append(sy).append('=').append(stateName(st));
                }
            }
            detail.add("  chunk " + cx + "," + cz + " sections=" + stats[0] + " blocks=" + stats[1]
                    + (yard != null && !chunkInBox(cx, cz, yard) ? " 超出客户端AABB" : "") + bad);
        }
        if (!activeSet.isEmpty()) {
            for (int cx = minX - RING; cx <= maxX + RING; cx++) {
                for (int cz = minZ - RING; cz <= maxZ + RING; cz++) {
                    if (activeSet.contains(ChunkPos.asLong(cx, cz))) continue;
                    LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                    if (chunk == null || ShipChunkStats.of(chunk)[0] == 0) continue;
                    notActive++;
                    detail.add("  chunk " + cx + "," + cz + " 有方块但不在VS活动区块表（VS不画）");
                }
            }
        }
        out.add("[VSR] ship " + id + " " + VsPhysics.shipName(ship) + " active=" + active.length + " 客户端有=" + present
                + " 缺=" + missing + " 非空=" + nonEmpty + (embeddium
                ? " 段:正常" + states[EmbeddiumSectionProbe.OK] + "/排队" + states[EmbeddiumSectionProbe.PENDING]
                + "/空网格" + states[EmbeddiumSectionProbe.EMPTY_MESH] + "/缺段" + states[EmbeddiumSectionProbe.MISSING]
                + "/未就绪" + states[EmbeddiumSectionProbe.NOT_READY]
                : " 渲染器=原版")
                + " 不在活动表=" + notActive + " 超认领=" + outsideClaim + " 超AABB=" + outsideAabb);
        out.add("[VSR]  结论：" + verdict(missing, states, notActive, outsideClaim, outsideAabb, embeddium, active.length));
        int shown = 0;
        for (String d : detail) {
            if (shown++ >= DETAIL_PER_SHIP) {
                out.add("  …其余 " + (detail.size() - DETAIL_PER_SHIP) + " 行见 latest.log");
                break;
            }
            out.add(d);
        }
        for (String d : detail) RadarAddonLog.info("[VSR] probe ship " + id + d);
    }

    static boolean chunkInBox(int cx, int cz, AABB yard) {
        int x0 = (int) Math.floor(yard.minX) >> 4, x1 = (int) Math.floor(yard.maxX) >> 4;
        int z0 = (int) Math.floor(yard.minZ) >> 4, z1 = (int) Math.floor(yard.maxZ) >> 4;
        return cx >= x0 && cx <= x1 && cz >= z0 && cz <= z1;
    }

    static String stateName(int state) {
        return switch (state) {
            case ShipRenderHealPlan.STATE_PENDING -> "排队";
            case ShipRenderHealPlan.STATE_EMPTY_MESH -> "空网格";
            case ShipRenderHealPlan.STATE_MISSING -> "缺段";
            case ShipRenderHealPlan.STATE_NOT_READY -> "未就绪";
            case ShipRenderHealPlan.STATE_OK -> "正常";
            default -> "?";
        };
    }

    static String verdict(int missing, int[] states, int notActive, int outsideClaim, int outsideAabb,
                          boolean embeddium, int activeCount) {
        List<String> v = new ArrayList<>();
        if (activeCount == 0) v.add("读不到VS活动区块表");
        if (missing > 0) v.add("(a)客户端缺" + missing + "块数据→ship_redraw请服务端补发");
        if (notActive > 0) v.add("(c)" + notActive + "块有方块但VS不画");
        if (outsideClaim > 0) v.add("(c)" + outsideClaim + "块超出认领");
        if (states[ShipRenderHealPlan.STATE_NOT_READY] > 0) v.add("Embeddium未就绪(F3+A无效)→ship_redraw补就绪");
        if (states[ShipRenderHealPlan.STATE_MISSING] > 0) v.add("渲染段缺失→ship_redraw补段");
        if (states[ShipRenderHealPlan.STATE_EMPTY_MESH] > 0) v.add("渲染段空网格→ship_redraw重建");
        if (states[ShipRenderHealPlan.STATE_PENDING] > 0) v.add("段排队未建(重建顺序)");
        if (outsideAabb > 0 && !embeddium) v.add("(b)原版渲染器按冻结AABB剔除");
        if (v.isEmpty()) v.add("客户端数据与渲染段正常→请OP跑 /radar_vsr probe 对照服务端");
        return String.join("；", v);
    }
}
