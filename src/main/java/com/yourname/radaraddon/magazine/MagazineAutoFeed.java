package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.items.ItemStackHandler;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 同舰弹药库 → CBC 炮架自动装填。
 * <p>
 * 性能：禁止每 tick 半径立方体穷举。按舰缓存炮架/控制器列表，
 * 仅周期性扫已加载区块的 BlockEntity 表刷新缓存；最近库判定为 O(控制器数)。
 */
public final class MagazineAutoFeed {

    private MagazineAutoFeed() {}

    private static final int FEED_RADIUS = MagazineConfig.FEED_RADIUS;
    private static final int FEED_RADIUS_SQR = FEED_RADIUS * FEED_RADIUS;
    private static final int MAX_ATTEMPTS_PER_TICK = MagazineConfig.FEED_ATTEMPTS_PER_TICK;
    /** 同舰缓存刷新间隔（tick） */
    private static final int CACHE_REFRESH_TICKS = 40;
    /** 缓存最长存活，超时强制刷新 */
    private static final int CACHE_MAX_AGE_TICKS = 200;

    private static final Map<CacheKey, ShipFeedCache> SHIP_CACHE = new ConcurrentHashMap<>();

    private record CacheKey(int levelId, long shipId) {}

    private static final class ShipFeedCache {
        final List<BlockPos> mounts;
        final List<BlockPos> controllers;
        final long builtAt;

        ShipFeedCache(List<BlockPos> mounts, List<BlockPos> controllers, long builtAt) {
            this.mounts = mounts;
            this.controllers = controllers;
            this.builtAt = builtAt;
        }
    }

    public static void tickController(MagazineBlockEntity mag) {
        if (mag == null || mag.getLevel() == null || mag.getLevel().isClientSide) return;
        if (!mag.isController() || !mag.isFormed()) return;
        if (!MagazineTaovBridge.isPresent()) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;

        Level level = mag.getLevel();
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, mag.getBlockPos());
        long shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);

        ItemStackHandler items = mag.getItems();
        MagazineZone zone = mag.zone();
        boolean rackHas = zone != null && !zone.rack.front().isEmpty();
        if (items == null || (isEmpty(items) && !rackHas)) return;

        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(
                ship, level instanceof ServerLevel sl ? sl : null);
        Level scanLevel = yardLevel != null ? yardLevel : level;

        BlockPos magPos = mag.getBlockPos();
        long gameTime = level.getGameTime();
        ShipFeedCache cache = getOrRefreshCache(scanLevel, shipId, magPos, gameTime);
        if (cache.mounts.isEmpty()) return;

        int attempts = 0;
        for (BlockPos mountPos : cache.mounts) {
            if (attempts >= MAX_ATTEMPTS_PER_TICK) break;
            if (magPos.distSqr(mountPos) > FEED_RADIUS_SQR) continue;

            int cd = mag.getMountCooldown(mountPos);
            if (cd > 0) {
                mag.setMountCooldown(mountPos, cd - 1);
                continue;
            }

            if (!isNearestMagazine(cache.controllers, mountPos, magPos)) continue;

            BlockEntity mountBe = ExistingBlockEntities.get(scanLevel, mountPos);
            if (mountBe == null && scanLevel != level) {
                mountBe = ExistingBlockEntities.get(level, mountPos);
            }
            if (!(mountBe instanceof CannonMountBlockEntity)) continue;
            if (!MagazineTaovBridge.isAssembledMount(mountBe)) continue;

            if (tryFeedMount(mag, items, mountBe)) {
                mag.setMountCooldown(mountPos, MagazineConfig.FEED_COOLDOWN_TICKS);
                attempts++;
            }
        }
    }

    private static ShipFeedCache getOrRefreshCache(Level level, long shipId, BlockPos anchor, long gameTime) {
        CacheKey key = new CacheKey(System.identityHashCode(level), shipId);
        ShipFeedCache cached = SHIP_CACHE.get(key);
        if (cached != null) {
            long age = gameTime - cached.builtAt;
            if (age >= 0 && age < CACHE_REFRESH_TICKS) {
                return cached;
            }
            // 错峰：同一 tick 不全舰一起扫
            if (age < CACHE_MAX_AGE_TICKS && ((gameTime + shipId) % CACHE_REFRESH_TICKS) != 0L) {
                return cached;
            }
        }
        ShipFeedCache built = scanShipChunkEntities(level, shipId, anchor, gameTime);
        SHIP_CACHE.put(key, built);
        // 偶发清理陈旧缓存，避免维度卸载后泄漏
        if ((gameTime & 1023L) == 0L && SHIP_CACHE.size() > 64) {
            pruneStaleCaches(gameTime);
        }
        return built;
    }

    private static void pruneStaleCaches(long gameTime) {
        Iterator<Map.Entry<CacheKey, ShipFeedCache>> it = SHIP_CACHE.entrySet().iterator();
        while (it.hasNext()) {
            ShipFeedCache c = it.next().getValue();
            if (gameTime - c.builtAt > CACHE_MAX_AGE_TICKS * 4L) {
                it.remove();
            }
        }
    }

    /**
     * 只遍历锚点附近已加载区块的 BE 表（约 (r/16*2+1)^2 个区块），
     * 不再对 97^3 格做 getBlockEntity。
     */
    private static ShipFeedCache scanShipChunkEntities(Level level, long shipId, BlockPos anchor, long gameTime) {
        List<BlockPos> mounts = new ArrayList<>();
        Set<BlockPos> controllerSet = new HashSet<>();

        int chunkR = (FEED_RADIUS >> 4) + 1;
        int cx0 = anchor.getX() >> 4;
        int cz0 = anchor.getZ() >> 4;

        for (int cz = cz0 - chunkR; cz <= cz0 + chunkR; cz++) {
            for (int cx = cx0 - chunkR; cx <= cx0 + chunkR; cx++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
                if (chunk == null) continue;
                Map<BlockPos, BlockEntity> bes = chunk.getBlockEntities();
                if (bes == null || bes.isEmpty()) continue;
                for (BlockEntity be : bes.values()) {
                    if (be == null || be.isRemoved()) continue;
                    BlockPos pos = be.getBlockPos();
                    long beShip = VS2ReflectionHelper.getShipId(
                            VS2ReflectionHelper.getShipManagingPos(level, pos));
                    if (beShip != shipId) continue;

                    if (be instanceof CannonMountBlockEntity) {
                        mounts.add(pos.immutable());
                    } else if (be instanceof MagazineBlockEntity mbe) {
                        MagazineBlockEntity c = mbe.getController();
                        if (c != null && c.isController() && c.isFormed()) {
                            controllerSet.add(c.getBlockPos().immutable());
                        }
                    }
                }
            }
        }

        return new ShipFeedCache(
                mounts.isEmpty() ? List.of() : List.copyOf(mounts),
                controllerSet.isEmpty() ? List.of() : List.copyOf(controllerSet),
                gameTime);
    }

    /** O(控制器数)：同舰是否存在更近的弹药库控制器 */
    private static boolean isNearestMagazine(List<BlockPos> controllers, BlockPos mount, BlockPos candidate) {
        double best = candidate.distSqr(mount);
        for (BlockPos cp : controllers) {
            if (cp.equals(candidate)) continue;
            if (cp.distSqr(mount) < best) return false;
        }
        return true;
    }

    private static boolean isEmpty(ItemStackHandler items) {
        for (int i = 0; i < items.getSlots(); i++) {
            if (!items.getStackInSlot(i).isEmpty()) return false;
        }
        return true;
    }

    private static boolean tryFeedMount(MagazineBlockEntity mag, ItemStackHandler items, BlockEntity mountBe) {
        MagazineZone zone = mag.zone();
        if (zone == null) return false;
        ItemStack front = zone.rack.front();
        if (!MagazineReadyRack.isShell(front)) return false;

        ItemStack probe = front.copy();
        probe.setCount(1);
        ItemStack sim = MagazineTaovBridge.tryReload(mountBe, probe, true);
        if (sim == null || sim == probe) return false;

        ItemStack one = front.copy();
        one.setCount(1);
        ItemStack remainder = MagazineTaovBridge.tryReload(mountBe, one, false);
        if (remainder == null || remainder == one) return false;

        zone.rack.takeFront(zone.items);
        zone.dirty = true;
        mag.setChanged();
        if (mag.getLevel() instanceof ServerLevel) {
            MagazineDiagLog.ok("FEED",
                    "mag=" + mag.getBlockPos() + " mount=" + mountBe.getBlockPos()
                            + " item=" + net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(one.getItem())
                            + " nbt=" + (one.hasTag() ? "yes" : "no"));
        }
        return true;
    }

    /** 测试/调试：清空缓存 */
    public static void clearCaches() {
        SHIP_CACHE.clear();
    }
}
