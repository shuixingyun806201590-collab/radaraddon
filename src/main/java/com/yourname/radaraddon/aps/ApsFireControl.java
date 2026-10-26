package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 从本舰垂直发射单元（VLS head）消耗反导弹并发射。
 * 扫描必须轻量：只扫 ECS 附近已加载 chunk + 短缓存，禁止扫整船 claim。
 */
public final class ApsFireControl {

    /** 绝不可再开大：曾用 24/claim±20 导致进档单 tick 卡死 40s+ */
    private static final int SCAN_CHUNK_R = 3;
    private static final int COOLDOWN_TICKS = 30;
    private static final long CACHE_TTL_MS = 5000L;

    private static final Map<Long, ApsCellCache> CACHE = new ConcurrentHashMap<>();

    private ApsFireControl() {}

    public static void invalidateCache(BlockPos ecsPos) {
        if (ecsPos != null) CACHE.remove(ecsPos.asLong());
    }

    public static void clearAllCaches() {
        CACHE.clear();
    }

    public static List<ApsCellStatus> findReadyCells(ServerLevel level, BlockPos ecsPos) {
        if (level == null || ecsPos == null) return List.of();
        long key = ecsPos.asLong();
        ApsCellCache hit = CACHE.get(key);
        long now = System.currentTimeMillis();
        if (hit != null && now - hit.atMs() < CACHE_TTL_MS) {
            return hit.cells();
        }

        List<ApsCellStatus> out = scanNearbyLoaded(level, ecsPos);
        List<ApsCellStatus> frozen = Collections.unmodifiableList(new ArrayList<>(out));
        CACHE.put(key, new ApsCellCache(frozen, now));
        // 防止缓存无限涨
        if (CACHE.size() > 64) {
            CACHE.keySet().stream().limit(16).forEach(CACHE::remove);
        }
        if (ApsDiagLog.shouldWriteSummary(ecsPos, !out.isEmpty())) {
            int rdy = 0;
            int onCd = 0;
            for (ApsCellStatus c : out) {
                if (c.cooldown() > 0) onCd++;
                else rdy += c.readyRounds();
            }
            ApsDiagLog.event(level, ecsPos, "VLS",
                    "SCAN cells=" + out.size() + " readyRounds=" + rdy + " onCd=" + onCd
                            + " r=" + SCAN_CHUNK_R + " cacheMiss");
        }
        return frozen;
    }

    private static List<ApsCellStatus> scanNearbyLoaded(ServerLevel level, BlockPos ecsPos) {
        List<ApsCellStatus> out = new ArrayList<>();
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, ecsPos);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        int pcx = ecsPos.getX() >> 4;
        int pcz = ecsPos.getZ() >> 4;
        int chunksSeen = 0;
        int headsSeen = 0;
        int skippedShip = 0;

        for (int dx = -SCAN_CHUNK_R; dx <= SCAN_CHUNK_R; dx++) {
            for (int dz = -SCAN_CHUNK_R; dz <= SCAN_CHUNK_R; dz++) {
                int cx = pcx + dx;
                int cz = pcz + dz;
                // 只碰已加载 chunk，绝不触发加载
                if (!level.getChunkSource().hasChunk(cx, cz)) continue;
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                chunksSeen++;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!isVlsHead(be)) continue;
                    headsSeen++;
                    BlockPos bp = be.getBlockPos();
                    if (shipId != 0) {
                        Object s2 = VS2ReflectionHelper.getShipManagingPos(level, bp);
                        if (s2 != null && VS2ReflectionHelper.getShipId(s2) != shipId) {
                            skippedShip++;
                            continue;
                        }
                    } else if (bp.distSqr(ecsPos) > 72 * 72) {
                        skippedShip++;
                        continue;
                    }
                    int rounds = countAntimissileIn(be);
                    int cd = 0;
                    boolean struct = false;
                    if (be instanceof com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity cell) {
                        cd = cell.getCooldown();
                        struct = cell.isStructurallyReady(level);
                    } else {
                        struct = level.getBlockState(bp.below()).is(MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERTAIL.get())
                                && level.getBlockState(bp.below(2)).is(MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERTAIL.get());
                    }
                    if (rounds <= 0 && !struct) continue;
                    out.add(new ApsCellStatus(bp.immutable(), rounds, cd, struct));
                }
            }
        }
        if (headsSeen > 0 || ApsDiagLog.shouldWriteSummary(ecsPos, false)) {
            ApsDiagLog.event(level, ecsPos, "VLS",
                    "RAW shipId=" + shipId
                            + " chunks=" + chunksSeen
                            + " heads=" + headsSeen
                            + " kept=" + out.size()
                            + " skipShip=" + skippedShip);
        }
        return out;
    }

    private static boolean isVlsHead(BlockEntity be) {
        if (be instanceof com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity) {
            return true;
        }
        if (be == null) return false;
        var st = be.getBlockState();
        return st != null && st.is(MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERHEAD.get());
    }

    public static int countReadyRounds(ServerLevel level, BlockPos ecsPos) {
        int n = 0;
        for (ApsCellStatus c : findReadyCells(level, ecsPos)) {
            if (c.cooldown() <= 0) n += c.readyRounds();
        }
        return n;
    }

    public static int countCells(ServerLevel level, BlockPos ecsPos) {
        return findReadyCells(level, ecsPos).size();
    }

    public static Entity fireAtThreat(ServerLevel level, BlockPos ecsPos, UUID threatId) {
        return fireAtThreat(level, ecsPos, threatId, null);
    }

    /** @param excluded VLS heads the ECS-2 operator switched off (never chosen), or null */
    public static Entity fireAtThreat(ServerLevel level, BlockPos ecsPos, UUID threatId, java.util.Set<BlockPos> excluded) {
        if (level == null || threatId == null) {
            ApsDiagLog.event(level, ecsPos, "FIRE", "FAIL null args");
            return null;
        }
        Entity threat = ApsEngagementCoordinator.threatEntity(level, threatId);
        if (!ApsInterceptorGuidance.isValidThreat(threat)) {
            ApsDiagLog.event(level, ecsPos, "FIRE", "FAIL invalidThreat id=" + shortUuid(threatId));
            return null;
        }

        invalidateCache(ecsPos);
        List<ApsCellStatus> cells = findReadyCells(level, ecsPos);
        ApsCellStatus best = null;
        BlockEntity bestBe = null;
        double bestScore = Double.MAX_VALUE;
        int cellsTotal = cells.size();
        int cellsCd = 0;
        int cellsEmpty = 0;
        int cellsNoBe = 0;
        for (ApsCellStatus c : cells) {
            if (excluded != null && excluded.contains(c.pos())) continue;
            if (c.cooldown() > 0) { cellsCd++; continue; }
            if (c.readyRounds() <= 0) { cellsEmpty++; continue; }
            BlockEntity be = level.getBlockEntity(c.pos());
            if (be == null) { cellsNoBe++; continue; }
            double d = c.pos().distToCenterSqr(threat.getX(), threat.getY(), threat.getZ());
            double score = d - (c.structOk() ? 1_000_000 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = c;
                bestBe = be;
            }
        }
        if (best == null || bestBe == null) {
            ApsDiagLog.event(level, ecsPos, "FIRE",
                    "FAIL noReadyCell total=" + cellsTotal
                            + " onCd=" + cellsCd
                            + " empty=" + cellsEmpty
                            + " noBe=" + cellsNoBe
                            + " threat=" + shortUuid(threatId));
            return null;
        }
        if (!consumeOneAntimissile(bestBe)) {
            ApsDiagLog.event(level, ecsPos, "FIRE",
                    "FAIL consume cell=" + best.pos().toShortString()
                            + " roundsWas=" + best.readyRounds());
            return null;
        }
        if (bestBe instanceof com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity cell) {
            cell.setCooldown(COOLDOWN_TICKS);
        }
        invalidateCache(ecsPos);

        var launch = com.yourname.radaraddon.bread.procedures.RackVsLaunch.resolveVls(
                level, best.pos().getX(), best.pos().getY(), best.pos().getZ());
        Vec3 spawn = launch.pos();
        PortableantimissilemissiletansheEntity arrow =
                new PortableantimissilemissiletansheEntity(
                        MianbaosModernwarfareModEntities.PORTABLEANTIMISSILEMISSILETANSHE.get(),
                        spawn.x, spawn.y, spawn.z, level);
        Vec3 to = threat.position().subtract(spawn);
        Vec3 horiz = new Vec3(to.x, 0.0, to.z);
        double hlen = horiz.length();
        Vec3 shootDir;
        if (hlen < 1e-4) {
            shootDir = to.y >= 0.0 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        } else {
            double cy = Math.min(0.62, Math.max(0.32, 0.38 + Math.max(0.0, to.y) / Math.max(80.0, to.length()) * 0.35));
            Vec3 h = horiz.scale(1.0 / hlen);
            double hw = Math.sqrt(Math.max(0.08, 1.0 - cy * cy));
            shootDir = new Vec3(h.x * hw, cy, h.z * hw);
            double slen = shootDir.length();
            if (slen > 1e-6) {
                shootDir = shootDir.scale(1.0 / slen);
            }
        }
        arrow.shoot(shootDir.x, shootDir.y, shootDir.z, 2.4f, 0.4f);
        arrow.setSilent(true);
        arrow.setBaseDamage(5);
        arrow.setKnockback(1);
        ApsInterceptorGuidance.tagLock(arrow, threat);
        com.yourname.radaraddon.bread.procedures.RackVsLaunch.stampShipVelocityBeforeSpawn(arrow, level, best.pos());
        level.addFreshEntity(arrow);
        com.yourname.radaraddon.munition.VlsFlight.leaveTube(arrow, launch);

        level.playSound(null, best.pos(), MianbaosModernwarfareModSounds.APS_FIRE.get(),
                SoundSource.BLOCKS, 3.0f, 1.05f);
        level.playSound(null, best.pos(), MianbaosModernwarfareModSounds.MISSILELAUNCH.get(),
                SoundSource.BLOCKS, 4.0f, 0.9f);
        ApsDiagLog.event(level, ecsPos, "FIRE",
                "OK cell=" + best.pos().toShortString()
                        + " spawn=" + String.format("%.1f,%.1f,%.1f", spawn.x, spawn.y, spawn.z)
                        + " threat=" + shortUuid(threatId)
                        + " remainingRounds=" + (best.readyRounds() - 1)
                        + " struct=" + best.structOk());
        return arrow;
    }

    private static String shortUuid(UUID id) {
        if (id == null) return "?";
        String s = id.toString();
        return s.length() > 8 ? s.substring(0, 8) : s;
    }

    public static boolean isAntimissileStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.is(MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE.get())) return true;
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null) return false;
        String p = key.getPath().toLowerCase();
        return p.contains("portableantimissile") || p.equals("portableantimissilemissile");
    }

    private static int countAntimissileIn(BlockEntity be) {
        if (be instanceof com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity cell) {
            return cell.countAntimissile();
        }
        if (be instanceof Container c) {
            int n = 0;
            for (int i = 0; i < c.getContainerSize(); i++) {
                if (isAntimissileStack(c.getItem(i))) n += c.getItem(i).getCount();
            }
            return n;
        }
        return 0;
    }

    private static boolean consumeOneAntimissile(BlockEntity be) {
        if (be instanceof com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity cell) {
            return cell.consumeOneAntimissile();
        }
        if (be instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!isAntimissileStack(s)) continue;
                s.shrink(1);
                if (s.isEmpty()) c.setItem(i, ItemStack.EMPTY);
                be.setChanged();
                return true;
            }
        }
        return false;
    }
}
