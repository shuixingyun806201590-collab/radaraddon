package com.yourname.radaraddon.client.observer.replay;

import com.yourname.radaraddon.observer.ObserverTarget;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/** Client-thread-only progressive hull capture; never stores block entities or live ship objects. */
final class ReplayBodyCapture {
    final long id;
    long airframeId;
    boolean airframeKnown;
    final String name;
    final int facing;
    final Vec3 anchor;
    final int minX, minY, minZ, nx, ny, nz;
    final double sizeX, sizeY, sizeZ;
    final long totalCells;
    final List<ReplayBlock> blocks = new ArrayList<>();
    final java.util.ArrayDeque<Integer> materialRetries = new java.util.ArrayDeque<>();
    long materialRetryUntil;
    int missingMaterials;
    long cursor;
    long missingCells;
    final java.util.BitSet deferredCells = new java.util.BitSet();
    int retryCursor;
    long missingSinceTick = Long.MIN_VALUE;
    boolean waitingForChunks;
    boolean capped;
    String error = "";

    ReplayBodyCapture(ObserverTarget target, AABB bounds) {
        id = target.shipId();airframeId=id; name = target.name(); facing = target.facing(); anchor = bounds.getCenter();
        sizeX = bounds.getXsize(); sizeY = bounds.getYsize(); sizeZ = bounds.getZsize();
        minX = (int) Math.floor(bounds.minX); minY = (int) Math.floor(bounds.minY); minZ = (int) Math.floor(bounds.minZ);
        nx = (int) Math.ceil(bounds.maxX) - minX; ny = (int) Math.ceil(bounds.maxY) - minY; nz = (int) Math.ceil(bounds.maxZ) - minZ;
        totalCells = (long) nx * ny * nz;
        capped = totalCells > ReplayLimits.MAX_SCAN_CELLS;
    }

    boolean done() { return !error.isEmpty() || (cursor >= Math.min(totalCells, ReplayLimits.MAX_SCAN_CELLS) && deferredCells.isEmpty()) || blocks.size() >= ReplayLimits.MAX_BLOCKS_PER_BODY; }

    long nextCell() {
        if (cursor < Math.min(totalCells, ReplayLimits.MAX_SCAN_CELLS)) return cursor;
        int cell = deferredCells.nextSetBit(retryCursor);
        if (cell < 0) cell = deferredCells.nextSetBit(0);
        return cell;
    }

    void advance(long cell, boolean loaded) {
        if (cell == cursor) cursor++;
        if (loaded) {
            if (deferredCells.get((int) cell)) { deferredCells.clear((int) cell); missingCells--; }
        } else if (!deferredCells.get((int) cell)) { deferredCells.set((int) cell); missingCells++; }
        retryCursor = (int) cell + 1;
    }

    ReplayBody snapshot() {
        boolean complete = cursor >= totalCells && missingCells == 0 && missingMaterials == 0 && !capped && error.isEmpty();
        String note = "初始外观分批采样；不含方块破坏、方块实体动画和物品内容";
        if (missingCells > 0) note += "；未加载格 " + missingCells;
        if (missingMaterials > 0) note += "；伪装材质未同步 " + missingMaterials + " 格，回放仅显示默认外形";
        if (waitingForChunks) note += "；区块仍在同步，未采区域保留为缺口";
        if (capped || blocks.size() >= ReplayLimits.MAX_BLOCKS_PER_BODY) note += "；外观预算截断";
        if (cursor < Math.min(totalCells, ReplayLimits.MAX_SCAN_CELLS)) note += "；停止时外观尚未采完";
        if (!error.isEmpty()) note += "；" + error;
        return new ReplayBody(id, name, sizeX, sizeY, sizeZ, facing,
                new ReplayVec3(minX - anchor.x, minY - anchor.y, minZ - anchor.z), blocks, complete, note,airframeId);
    }
}
