package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.Groundmissile1Block;
import com.yourname.radaraddon.bread.block.Groundmissile2Block;
import com.yourname.radaraddon.bread.block.Groundmissile3Block;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.network.MissileFuelerCell;
import com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 注油机的逐格查找。每 tick 只看有限个已有方块实体，锁住一发加到它自己的线再换。
 * 垂发和弹道不排进同一条 8 格队列。必须是顶层类。
 */
public final class MissileFuelerWalk {

    public static final int WINDOW = 8;
    public static final int STANDBY = 16;
    private static final int BE_BUDGET = 32;
    private static final int SKIP_BUDGET = 128;
    private static final int STEP_BUDGET = 48;
    /** 船坞 AABB 坏到跨过整个世界时才收束，正常船不受这个数限制。 */
    private static final int CORRUPT_SPAN = 4096;

    private final long[] winPos = new long[WINDOW];
    private final byte[] winKind = new byte[WINDOW];
    private final int[] winMilli = new int[WINDOW];
    private final int[] winPct = new int[WINDOW];
    private final int[] winLine = new int[WINDOW];
    private final boolean[] winFull = new boolean[WINDOW];
    private int winCount;

    private final long[] waitPos = new long[STANDBY];
    private final byte[] waitKind = new byte[STANDBY];
    private final int[] waitMilli = new int[STANDBY];
    private final int[] waitPct = new int[STANDBY];
    private final int[] waitLine = new int[STANDBY];
    private int waitCount;

    private final Long2IntOpenHashMap lastMilli = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap lastLine = new Long2IntOpenHashMap();
    private final Long2ByteOpenHashMap lastKind = new Long2ByteOpenHashMap();
    private final LongOpenHashSet seenLap = new LongOpenHashSet();

    private int totalDeficit;
    private int needyVls;
    private int needyOrd;
    private boolean shipLapped = true;
    private boolean landLapped;
    private boolean shipTurn = true;
    private boolean landTurn;
    private boolean ejectArmed;

    /** 0 未定，1 垂发，2 弹道。当前这种清空后才接受另一种。 */
    private int mode;
    private int lockIndex = -1;

    private int sCx;
    private int sCz;
    private int sX0;
    private int sZ0;
    private int sX1;
    private int sZ1;
    private boolean sReady;
    private Iterator<BlockEntity> sIt;

    private int lCx;
    private int lCz;
    private int lX0;
    private int lZ0;
    private int lX1;
    private int lZ1;
    private boolean lReady;
    private Iterator<BlockEntity> lIt;

    public void tick(ServerLevel sl, BlockPos origin, Map<Long, Integer> targets) {
        if (sl == null || origin == null) return;
        refresh(sl, origin, targets);
        if (winCount == 0 && waitCount == 0) mode = 0;
        int budget = BE_BUDGET;
        int skips = SKIP_BUDGET;
        int steps = STEP_BUDGET;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, origin);
        long nearShip = 0L;
        boolean nearOnShip = false;
        if (ship != null) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id != 0L && VS2ReflectionHelper.getShipyardAABB(ship) != null) {
                nearShip = id;
                nearOnShip = true;
            }
        }
        seeNear(sl, origin, nearShip, nearOnShip, targets);
        if (ship != null) {
            long shipId = VS2ReflectionHelper.getShipId(ship);
            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            if (yard != null && shipId != 0L) {
                int[] left = stepShip(sl, origin, yard, shipId, targets, budget, skips, steps);
                budget = left[0];
                skips = left[1];
                steps = left[2];
            } else {
                shipLapped = true;
                shipTurn = true;
            }
        } else {
            shipLapped = true;
            shipTurn = true;
            sReady = false;
            sIt = null;
        }
        stepLand(sl, origin, targets, budget, skips, steps);
        tryEject();
        finishModeIfDone();
        pickLock();
    }

    public boolean hasLock() {
        return lockIndex >= 0 && lockIndex < winCount;
    }

    public BlockPos lockPos() {
        if (!hasLock()) return null;
        return BlockPos.of(winPos[lockIndex]);
    }

    public byte lockKind() {
        if (!hasLock()) return 0;
        return winKind[lockIndex];
    }

    public int lockRemain() {
        if (!hasLock()) return 0;
        return Math.max(0, winLine[lockIndex] - winMilli[lockIndex]);
    }

    public int deficitMilli() {
        return Math.max(0, totalDeficit);
    }

    public boolean lapped() {
        return shipLapped && landLapped;
    }

    public boolean ballistic() {
        return mode == 2 && winCount > 0;
    }

    public void noteMilli(long packed, int milli) {
        int idx = indexOf(packed);
        if (idx < 0) return;
        boolean was = winFull[idx];
        winMilli[idx] = milli;
        boolean now = milli >= winLine[idx];
        winFull[idx] = now;
        account(packed, milli, winLine[idx], winKind[idx]);
        if (now && !was && idx > 0 && winFull[0]) ejectArmed = true;
        tryEject();
        pickLock();
    }

    public void copyWindow(List<MissileFuelerCell> out) {
        if (out == null) return;
        for (int i = 0; i < winCount; i++) {
            int pct = MunitionLoad.milliToPct(winMilli[i]);
            boolean filling = i == lockIndex;
            out.add(new MissileFuelerCell(BlockPos.of(winPos[i]), winKind[i],
                    (byte) pct, (byte) winPct[i], filling));
        }
    }

    public void retargetAll(Map<Long, Integer> targets, int pct) {
        if (targets == null) return;
        int v = Mth.clamp(pct, 0, 100);
        int line = lineOf(v);
        var it = lastMilli.long2IntEntrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            long key = e.getLongKey();
            targets.put(key, v);
            account(key, e.getIntValue(), line, lastKind.get(key));
        }
        for (int i = 0; i < winCount; i++) {
            targets.put(winPos[i], v);
            winPct[i] = v;
            winLine[i] = line;
            boolean was = winFull[i];
            boolean now = winMilli[i] >= line;
            winFull[i] = now;
            if (now && !was && i > 0 && winFull[0]) ejectArmed = true;
        }
        for (int i = 0; i < waitCount; i++) {
            targets.put(waitPos[i], v);
            waitPct[i] = v;
            waitLine[i] = line;
        }
        tryEject();
        pickLock();
    }

    public void retainTargets(Map<Long, Integer> targets) {
        if (targets == null || targets.isEmpty()) return;
        Iterator<Long> it = targets.keySet().iterator();
        while (it.hasNext()) {
            long key = it.next();
            if (!lastMilli.containsKey(key) && indexOf(key) < 0 && standbyIndex(key) < 0) {
                it.remove();
            }
        }
    }

    private void refresh(ServerLevel sl, BlockPos origin, Map<Long, Integer> targets) {
        int w = 0;
        for (int i = 0; i < winCount; i++) {
            if (!live(sl, origin, targets, i)) continue;
            if (w != i) moveWin(i, w);
            w++;
        }
        winCount = w;
        int q = 0;
        for (int i = 0; i < waitCount; i++) {
            if (!liveWait(sl, targets, i)) continue;
            if (q != i) moveWait(i, q);
            q++;
        }
        waitCount = q;
        while (winCount < WINDOW && waitCount > 0) {
            pullStandby();
        }
    }

    private boolean live(ServerLevel sl, BlockPos origin, Map<Long, Integer> targets, int i) {
        long packed = winPos[i];
        BlockPos pos = BlockPos.of(packed);
        LevelChunk chunk = chunkNow(sl, pos);
        if (chunk == null) {
            applyTarget(targets, i, packed);
            return true;
        }
        BlockEntity be = chunk.getBlockEntities().get(pos);
        byte kind = kindOf(be);
        if (kind == 0) {
            account(packed, 0, 0, (byte) 0);
            return false;
        }
        winKind[i] = kind;
        applyTarget(targets, i, packed);
        int milli = readMilli(be, kind);
        boolean was = winFull[i];
        winMilli[i] = milli;
        boolean now = milli >= winLine[i];
        winFull[i] = now;
        account(packed, milli, winLine[i], kind);
        if (now && !was && i > 0 && winCount > 0 && winFull[0]) ejectArmed = true;
        return true;
    }

    private boolean liveWait(ServerLevel sl, Map<Long, Integer> targets, int i) {
        long packed = waitPos[i];
        BlockPos pos = BlockPos.of(packed);
        LevelChunk chunk = chunkNow(sl, pos);
        if (chunk == null) return true;
        BlockEntity be = chunk.getBlockEntities().get(pos);
        byte kind = kindOf(be);
        if (kind == 0) {
            account(packed, 0, 0, (byte) 0);
            return false;
        }
        int pct = pctOf(targets, packed);
        int line = lineOf(pct);
        int milli = readMilli(be, kind);
        waitKind[i] = kind;
        waitPct[i] = pct;
        waitLine[i] = line;
        waitMilli[i] = milli;
        account(packed, milli, line, kind);
        return milli < line;
    }

    private void applyTarget(Map<Long, Integer> targets, int i, long packed) {
        int pct = pctOf(targets, packed);
        winPct[i] = pct;
        winLine[i] = lineOf(pct);
    }

    private int[] stepShip(ServerLevel sl, BlockPos origin, AABB yard, long shipId,
                            Map<Long, Integer> targets, int budget, int skips, int steps) {
        int x0 = Mth.floor(yard.minX) >> 4;
        int x1 = Mth.floor(yard.maxX) >> 4;
        int z0 = Mth.floor(yard.minZ) >> 4;
        int z1 = Mth.floor(yard.maxZ) >> 4;
        if (x0 > x1) {
            int t = x0;
            x0 = x1;
            x1 = t;
        }
        if (z0 > z1) {
            int t = z0;
            z0 = z1;
            z1 = t;
        }
        if ((x1 - x0) > CORRUPT_SPAN || (z1 - z0) > CORRUPT_SPAN) {
            int cx = origin.getX() >> 4;
            int cz = origin.getZ() >> 4;
            x0 = cx - 256;
            x1 = cx + 256;
            z0 = cz - 256;
            z1 = cz + 256;
        }
        if (!sReady || sX0 != x0 || sZ0 != z0 || sX1 != x1 || sZ1 != z1) {
            sX0 = x0;
            sZ0 = z0;
            sX1 = x1;
            sZ1 = z1;
            sCx = Mth.clamp(origin.getX() >> 4, x0, x1);
            sCz = Mth.clamp(origin.getZ() >> 4, z0, z1);
            sIt = null;
            sReady = true;
            shipLapped = false;
            shipTurn = false;
        }
        while (budget > 0 && skips > 0 && steps > 0) {
            if (sCx > sX1) {
                sCx = sX0;
                sCz++;
                sIt = null;
            }
            if (sCz > sZ1) {
                sCx = sX0;
                sCz = sZ0;
                sIt = null;
                shipLapped = true;
                shipTurn = true;
                maybePrune();
                steps--;
                continue;
            }
            LevelChunk chunk = chunkNow(sl, sCx, sCz);
            if (chunk == null) {
                sCx++;
                sIt = null;
                skips--;
                steps--;
                continue;
            }
            if (sIt == null) {
                sIt = chunk.getBlockEntities().values().iterator();
            }
            if (!sIt.hasNext()) {
                sCx++;
                sIt = null;
                steps--;
                continue;
            }
            try {
                while (budget > 0 && sIt.hasNext()) {
                    BlockEntity be = sIt.next();
                    budget--;
                    consider(sl, be, origin, shipId, false, targets);
                }
            } catch (ConcurrentModificationException ignored) {
                sIt = null;
                sCx++;
                steps--;
                continue;
            }
            if (sIt != null && !sIt.hasNext()) {
                sCx++;
                sIt = null;
                steps--;
            }
        }
        return new int[]{budget, skips, steps};
    }

    private void stepLand(ServerLevel sl, BlockPos origin, Map<Long, Integer> targets,
                           int budget, int skips, int steps) {
        int chunkR = (MissileFuelerBlockEntity.LAND_SCAN_RANGE >> 4) + 1;
        int x0 = (origin.getX() >> 4) - chunkR;
        int x1 = (origin.getX() >> 4) + chunkR;
        int z0 = (origin.getZ() >> 4) - chunkR;
        int z1 = (origin.getZ() >> 4) + chunkR;
        if (!lReady || lX0 != x0 || lZ0 != z0 || lX1 != x1 || lZ1 != z1) {
            lX0 = x0;
            lZ0 = z0;
            lX1 = x1;
            lZ1 = z1;
            lCx = Mth.clamp(origin.getX() >> 4, x0, x1);
            lCz = Mth.clamp(origin.getZ() >> 4, z0, z1);
            lIt = null;
            lReady = true;
        }
        while (budget > 0 && skips > 0 && steps > 0) {
            if (lCx > lX1) {
                lCx = lX0;
                lCz++;
                lIt = null;
            }
            if (lCz > lZ1) {
                lCx = lX0;
                lCz = lZ0;
                lIt = null;
                landLapped = true;
                landTurn = true;
                maybePrune();
                steps--;
                continue;
            }
            LevelChunk chunk = chunkNow(sl, lCx, lCz);
            if (chunk == null) {
                lCx++;
                lIt = null;
                skips--;
                steps--;
                continue;
            }
            if (lIt == null) {
                lIt = chunk.getBlockEntities().values().iterator();
            }
            if (!lIt.hasNext()) {
                lCx++;
                lIt = null;
                steps--;
                continue;
            }
            try {
                while (budget > 0 && lIt.hasNext()) {
                    BlockEntity be = lIt.next();
                    budget--;
                    consider(sl, be, origin, 0L, true, targets);
                }
            } catch (ConcurrentModificationException ignored) {
                lIt = null;
                lCx++;
                steps--;
                continue;
            }
            if (lIt != null && !lIt.hasNext()) {
                lCx++;
                lIt = null;
                steps--;
            }
        }
    }

    private void maybePrune() {
        if (!shipTurn || !landTurn) return;
        var it = lastMilli.long2IntEntrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            long key = e.getLongKey();
            if (seenLap.contains(key)) continue;
            int line = lastLine.get(key);
            int def = Math.max(0, line - e.getIntValue());
            totalDeficit -= def;
            if (def > 0) addNeedy(lastKind.get(key), -1);
            lastLine.remove(key);
            lastKind.remove(key);
            it.remove();
        }
        if (totalDeficit < 0) totalDeficit = 0;
        seenLap.clear();
        shipTurn = false;
        landTurn = false;
        if (!sReady) shipTurn = true;
    }

    private void consider(ServerLevel sl, BlockEntity be, BlockPos origin, long shipId, boolean land,
                           Map<Long, Integer> targets) {
        if (be == null || be.getBlockPos() == null) return;
        BlockPos pos = be.getBlockPos();
        if (land) {
            long dx = (long) pos.getX() - origin.getX();
            long dy = (long) pos.getY() - origin.getY();
            long dz = (long) pos.getZ() - origin.getZ();
            long max = (long) MissileFuelerBlockEntity.LAND_SCAN_RANGE * MissileFuelerBlockEntity.LAND_SCAN_RANGE;
            if (dx * dx + dy * dy + dz * dz > max) return;
        } else if (shipId != 0L) {
            Object at = VS2ReflectionHelper.getShipManagingPos(sl, pos);
            if (at == null || VS2ReflectionHelper.getShipId(at) != shipId) return;
        }
        byte kind = kindOf(be);
        if (kind == 0) return;
        int milli = readMilli(be, kind);
        int pct = pctOf(targets, pos.asLong());
        int line = lineOf(pct);
        account(pos.asLong(), milli, line, kind);
        if (milli < line) offer(pos.asLong(), kind, milli, pct, line);
    }

    private void offer(long packed, byte kind, int milli, int pct, int line) {
        int have = indexOf(packed);
        if (have >= 0) {
            winKind[have] = kind;
            winMilli[have] = milli;
            winPct[have] = pct;
            winLine[have] = line;
            winFull[have] = milli >= line;
            return;
        }
        int wait = standbyIndex(packed);
        if (wait >= 0) {
            waitKind[wait] = kind;
            waitMilli[wait] = milli;
            waitPct[wait] = pct;
            waitLine[wait] = line;
            return;
        }
        int group = (kind & 0xFF) == LaserPodRackScan.KIND_ORDINANCE ? 2 : 1;
        if (mode != 0 && mode != group) return;
        if (mode == 0) mode = group;
        if (winCount < WINDOW) {
            putWin(winCount, packed, kind, milli, pct, line);
            winCount++;
            return;
        }
        if (waitCount < STANDBY) {
            putWait(waitCount, packed, kind, milli, pct, line);
            waitCount++;
            if (winCount == WINDOW && winFull[0] && countFull() >= 2) ejectArmed = true;
        }
    }

    private void tryEject() {
        if (!ejectArmed) return;
        if (winCount < WINDOW || waitCount <= 0) return;
        if (!winFull[0] || countFull() < 2) return;
        ejectHead();
        ejectArmed = false;
    }

    private void ejectHead() {
        for (int i = 0; i < winCount - 1; i++) {
            moveWin(i + 1, i);
        }
        winCount--;
        pullStandby();
    }

    private void pullStandby() {
        if (waitCount <= 0 || winCount >= WINDOW) return;
        putWin(winCount, waitPos[0], waitKind[0], waitMilli[0], waitPct[0], waitLine[0]);
        winCount++;
        for (int i = 0; i < waitCount - 1; i++) {
            moveWait(i + 1, i);
        }
        waitCount--;
    }

    private void pickLock() {
        lockIndex = -1;
        for (int i = 0; i < winCount; i++) {
            if (winMilli[i] < winLine[i]) {
                lockIndex = i;
                winFull[i] = false;
                return;
            }
            winFull[i] = true;
        }
    }

    private int countFull() {
        int n = 0;
        for (int i = 0; i < winCount; i++) {
            if (winFull[i]) n++;
        }
        return n;
    }

    private void account(long packed, int milli, int line, byte kind) {
        int oldDef = 0;
        byte oldKind = 0;
        if (lastMilli.containsKey(packed)) {
            oldDef = Math.max(0, lastLine.get(packed) - lastMilli.get(packed));
            oldKind = lastKind.get(packed);
        }
        int neu = Math.max(0, line - milli);
        totalDeficit += neu - oldDef;
        if (oldDef > 0) addNeedy(oldKind, -1);
        if (neu > 0) addNeedy(kind != 0 ? kind : oldKind, 1);
        lastMilli.put(packed, milli);
        lastLine.put(packed, line);
        if (kind != 0) lastKind.put(packed, kind);
        seenLap.add(packed);
        if (totalDeficit < 0) totalDeficit = 0;
    }

    private void addNeedy(byte kind, int delta) {
        if ((kind & 0xFF) == LaserPodRackScan.KIND_ORDINANCE) {
            needyOrd += delta;
            if (needyOrd < 0) needyOrd = 0;
        } else if (kind != 0) {
            needyVls += delta;
            if (needyVls < 0) needyVls = 0;
        }
    }

    /** 当前这种都到线、也没有候补时，若另一种还有欠油，就换过去。 */
    private void finishModeIfDone() {
        if (mode == 0 || waitCount > 0 || winCount == 0) return;
        for (int i = 0; i < winCount; i++) {
            if (winMilli[i] < winLine[i]) return;
        }
        int mine = mode == 2 ? needyOrd : needyVls;
        if (mine > 0) return;
        int other = mode == 2 ? needyVls : needyOrd;
        if (other <= 0) return;
        int next = mode == 2 ? 1 : 2;
        winCount = 0;
        mode = 0;
        lockIndex = -1;
        fillFromKnown(next);
    }

    private void fillFromKnown(int group) {
        var it = lastMilli.long2IntEntrySet().iterator();
        while (it.hasNext() && (winCount < WINDOW || waitCount < STANDBY)) {
            var e = it.next();
            long key = e.getLongKey();
            byte kind = lastKind.get(key);
            int g = (kind & 0xFF) == LaserPodRackScan.KIND_ORDINANCE ? 2 : (kind == 0 ? 0 : 1);
            if (g != group) continue;
            int line = lastLine.get(key);
            int milli = e.getIntValue();
            if (milli >= line) continue;
            int pct = line >= MunitionLoad.FUEL_MILLI_MAX ? 100 : line / 1000;
            offer(key, kind, milli, pct, line);
        }
    }

    private void putWin(int i, long packed, byte kind, int milli, int pct, int line) {
        winPos[i] = packed;
        winKind[i] = kind;
        winMilli[i] = milli;
        winPct[i] = pct;
        winLine[i] = line;
        winFull[i] = milli >= line;
    }

    private void putWait(int i, long packed, byte kind, int milli, int pct, int line) {
        waitPos[i] = packed;
        waitKind[i] = kind;
        waitMilli[i] = milli;
        waitPct[i] = pct;
        waitLine[i] = line;
    }

    private void moveWin(int from, int to) {
        winPos[to] = winPos[from];
        winKind[to] = winKind[from];
        winMilli[to] = winMilli[from];
        winPct[to] = winPct[from];
        winLine[to] = winLine[from];
        winFull[to] = winFull[from];
    }

    private void moveWait(int from, int to) {
        waitPos[to] = waitPos[from];
        waitKind[to] = waitKind[from];
        waitMilli[to] = waitMilli[from];
        waitPct[to] = waitPct[from];
        waitLine[to] = waitLine[from];
    }

    private int indexOf(long packed) {
        for (int i = 0; i < winCount; i++) {
            if (winPos[i] == packed) return i;
        }
        return -1;
    }

    private int standbyIndex(long packed) {
        for (int i = 0; i < waitCount; i++) {
            if (waitPos[i] == packed) return i;
        }
        return -1;
    }

    private static int pctOf(Map<Long, Integer> targets, long packed) {
        if (targets == null) return 100;
        Integer v = targets.get(packed);
        if (v == null) return 100;
        return Mth.clamp(v, 0, 100);
    }

    private static int lineOf(int pct) {
        return Math.min(MunitionLoad.FUEL_MILLI_MAX, Mth.clamp(pct, 0, 100) * 1000);
    }

    private static LevelChunk chunkNow(ServerLevel sl, BlockPos pos) {
        return chunkNow(sl, pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static LevelChunk chunkNow(ServerLevel sl, int cx, int cz) {
        ChunkAccess now = sl.getChunkSource().getChunkNow(cx, cz);
        if (now instanceof LevelChunk chunk) return chunk;
        return null;
    }

    /** 注油机旁边的格子每 tick 先看一眼，不等船坞光标绕到那边。 */
    private void seeNear(ServerLevel sl, BlockPos origin, long shipId, boolean onShip,
                          Map<Long, Integer> targets) {
        int pcx = origin.getX() >> 4;
        int pcz = origin.getZ() >> 4;
        int budget = BE_BUDGET;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                LevelChunk chunk = chunkNow(sl, pcx + dx, pcz + dz);
                if (chunk == null) continue;
                try {
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        if (budget-- <= 0) return;
                        consider(sl, be, origin, shipId, !onShip, targets);
                    }
                } catch (ConcurrentModificationException ignored) {
                    return;
                }
            }
        }
    }

    private static byte kindOf(BlockEntity be) {
        if (be == null) return 0;
        if (be instanceof OrdinanceTankBlockEntity tank) {
            if (tank.configured() && tank.dieselQuota() <= 0) return 0;
            return LaserPodRackScan.KIND_ORDINANCE;
        }
        BlockState st = be.getBlockState();
        if (st == null || st.isAir()) return 0;
        net.minecraft.world.level.block.Block b = st.getBlock();
        if (b instanceof Groundmissile1Block) return 10;
        if (b instanceof Groundmissile2Block) return 11;
        if (b instanceof Groundmissile3Block) return 12;
        return 0;
    }

    private static int readMilli(BlockEntity be, byte kind) {
        if ((kind & 0xFF) == LaserPodRackScan.KIND_ORDINANCE) {
            if (be instanceof OrdinanceTankBlockEntity tank) return tank.milli();
            return 0;
        }
        CompoundTag data = be.getPersistentData();
        if (data.contains(MunitionLoad.VLS_HAS) || data.contains(MunitionLoad.VLS_MILLI)) {
            return Mth.clamp(data.getInt(MunitionLoad.VLS_MILLI), 0, MunitionLoad.FUEL_MILLI_MAX);
        }
        // 刚放下去的垂发还没有油量标记。当成空的，才能进队列。
        return 0;
    }
}
