package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.console.ConsoleCoreBlockEntity;
import com.yourname.radaraddon.console.ConsoleCoreMenu;
import com.yourname.radaraddon.console.ConsoleSeats;
import com.yourname.radaraddon.display.SensorFeedWatchRegistry;
import com.yourname.radaraddon.menu.AirborneFcrMenu;
import com.yourname.radaraddon.menu.AirborneRadarMenu;
import com.yourname.radaraddon.menu.CoordinateDesignatorMenu;
import com.yourname.radaraddon.menu.ESMMenu;
import com.yourname.radaraddon.menu.MissileWarningMenu;
import com.yourname.radaraddon.menu.SearchRadarMenu;
import com.yourname.radaraddon.menu.SonarMenu;
import com.yourname.radaraddon.menu.TrackingRadarMenu;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 雷达 10 分钟无人使用自动关机；墙屏/战术电脑对应应用可远程唤醒。
 * 操作台核心（PL-008 D3b）：有人坐在本台席位上、开着核心面板、或有 CRT/墙屏在看（观众登记）都算"在用"。
 */
public final class SensorIdlePower {

    public static final int IDLE_TICKS = 20 * 60 * 10;

    private static final Map<ResourceKey<Level>, ConcurrentHashMap<Long, Long>> LAST_USE =
            new ConcurrentHashMap<>();
    /** 闲置关机记下的船载雷达：维度 → 船 id → 位置。 */
    private static final Map<ResourceKey<Level>, ConcurrentHashMap<Long, ConcurrentHashMap<Long, Boolean>>> IDLE_SLEPT =
            new ConcurrentHashMap<>();

    private SensorIdlePower() {}

    public static void touch(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return;
        LAST_USE.computeIfAbsent(sl.dimension(), d -> new ConcurrentHashMap<>())
                .put(pos.asLong(), sl.getGameTime());
    }

    public static void wake(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || pos == null) return;
        touch(sl, pos);
        forgetIdleSleep(sl, pos);
        BlockEntity be = sl.getBlockEntity(pos);
        if (be instanceof SearchRadarBlockEntity r) {
            if (!r.isPowered() && !r.isWarmingUp()) r.setPowered(true);
        } else if (be instanceof TrackingRadarBlockEntity r) {
            if (!r.isPowered() && !r.isWarmingUp()) r.setPowered(true);
        } else if (be instanceof AirborneRadarBlockEntity r) {
            if (!r.isUserPowerOff() && !r.isPowered()) r.setPowered(true);
        } else if (be instanceof AirborneFcrBlockEntity r) {
            if (!r.isUserPowerOff() && !r.isPowered()) r.setPowered(true);
        } else if (be instanceof SonarBlockEntity r) {
            if (!r.isPowered()) r.setPowered(true);
        } else if (be instanceof ESMBlockEntity r) {
            if (!r.isPowered()) r.setPowered(true);
        } else if (be instanceof MissileWarningBlockEntity r) {
            if (!r.isPowered()) r.setPowered(true);
        } else if (be instanceof CoordinateDesignatorBlockEntity r) {
            if (!r.isPowered()) r.setPowered(true);
        } else if (be instanceof ConsoleCoreBlockEntity c) {
            c.wake();
        }
    }

    /**
     * @return true 若本 tick 已自动关机，调用方应立刻 return
     */
    public static boolean tickIdle(ServerLevel sl, BlockPos pos, BlockEntity be, boolean inUse) {
        if (sl == null || pos == null || be == null) return false;
        if (inUse) {
            touch(sl, pos);
            return false;
        }
        if (sl.getGameTime() % 20L != 0L) return false;
        if (SensorAiLease.coversPos(sl, pos)) {
            touch(sl, pos);
            return false;
        }
        ConcurrentHashMap<Long, Long> map = LAST_USE.computeIfAbsent(sl.dimension(), d -> new ConcurrentHashMap<>());
        long key = pos.asLong();
        Long last = map.get(key);
        if (last == null) {
            map.put(key, sl.getGameTime());
            return false;
        }
        if (sl.getGameTime() - last < IDLE_TICKS) return false;
        sleep(be);
        rememberIdleSleep(sl, pos);
        map.remove(key);
        return true;
    }

    public static boolean isGuiOrWatch(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return false;
        if (SensorFeedWatchRegistry.hasWatchers(sl, pos)) return true;
        if (guiOpen(sl, pos)) return true;
        return ConsoleSeats.anySeated(sl, pos);
    }

    public static boolean airborneHudOrUse(ServerLevel sl, BlockPos pos) {
        if (isGuiOrWatch(sl, pos)) return true;
        if (sl == null || pos == null) return false;
        for (Map.Entry<UUID, BlockPos> e : AirborneRadarBlockEntity.HEADTRACK_PLAYERS.entrySet()) {
            if (!pos.equals(e.getValue())) continue;
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (p != null) return true;
        }
        return false;
    }

    public static boolean fcrHudOrUse(ServerLevel sl, BlockPos pos) {
        if (isGuiOrWatch(sl, pos)) return true;
        if (sl == null || pos == null) return false;
        for (Map.Entry<UUID, BlockPos> e : AirborneFcrBlockEntity.FCR_PLAYERS.entrySet()) {
            if (!pos.equals(e.getValue())) continue;
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (p != null && p.level() == sl) return true;
        }
        return false;
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim == null) return;
        LAST_USE.remove(dim);
        IDLE_SLEPT.remove(dim);
    }

    public static void wakeAiShip(ServerLevel sl, long shipId) {
        if (sl == null || shipId <= 0L) return;
        ConcurrentHashMap<Long, ConcurrentHashMap<Long, Boolean>> byShip = IDLE_SLEPT.get(sl.dimension());
        if (byShip == null) return;
        ConcurrentHashMap<Long, Boolean> poses = byShip.get(shipId);
        if (poses == null || poses.isEmpty()) return;
        for (Long packed : poses.keySet()) {
            BlockPos pos = BlockPos.of(packed);
            if (!SensorTickGate.chunkLoaded(sl, pos)) continue;
            wake(sl, pos);
        }
    }

    private static void rememberIdleSleep(ServerLevel sl, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
        if (ship == null) return;
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id <= 0L) return;
        IDLE_SLEPT.computeIfAbsent(sl.dimension(), d -> new ConcurrentHashMap<>())
                .computeIfAbsent(id, k -> new ConcurrentHashMap<>())
                .put(pos.asLong(), Boolean.TRUE);
    }

    private static void forgetIdleSleep(ServerLevel sl, BlockPos pos) {
        ConcurrentHashMap<Long, ConcurrentHashMap<Long, Boolean>> byShip = IDLE_SLEPT.get(sl.dimension());
        if (byShip == null) return;
        long packed = pos.asLong();
        for (ConcurrentHashMap<Long, Boolean> poses : byShip.values()) {
            poses.remove(packed);
        }
    }

    private static void sleep(BlockEntity be) {
        if (be instanceof SearchRadarBlockEntity r) r.setPowered(false);
        else if (be instanceof TrackingRadarBlockEntity r) r.setPowered(false);
        else if (be instanceof AirborneRadarBlockEntity r) r.setPowered(false);
        else if (be instanceof AirborneFcrBlockEntity r) r.setPowered(false);
        else if (be instanceof SonarBlockEntity r) r.setPowered(false);
        else if (be instanceof ESMBlockEntity r) r.setPowered(false);
        else if (be instanceof MissileWarningBlockEntity r) r.setPowered(false);
        else if (be instanceof CoordinateDesignatorBlockEntity r) r.setPowered(false);
        else if (be instanceof ConsoleCoreBlockEntity c) c.idleSleep();
    }

    private static boolean guiOpen(ServerLevel sl, BlockPos pos) {
        for (ServerPlayer p : sl.players()) {
            if (p == null || p.level() != sl) continue;
            if (pos.equals(menuPos(p.containerMenu))) return true;
        }
        if (sl.getServer() == null) return false;
        for (ServerPlayer p : sl.getServer().getPlayerList().getPlayers()) {
            if (p == null || p.level() == sl) continue;
            if (pos.equals(menuPos(p.containerMenu))) return true;
        }
        return false;
    }

    private static BlockPos menuPos(AbstractContainerMenu m) {
        if (m instanceof SearchRadarMenu x) return x.getBlockPos();
        if (m instanceof TrackingRadarMenu x) return x.getBlockPos();
        if (m instanceof AirborneRadarMenu x) return x.getBlockPos();
        if (m instanceof AirborneFcrMenu x) return x.getBlockPos();
        if (m instanceof SonarMenu x) return x.getBlockPos();
        if (m instanceof ESMMenu x) return x.getBlockPos();
        if (m instanceof MissileWarningMenu x) return x.getBlockPos();
        if (m instanceof CoordinateDesignatorMenu x) return x.getBlockPos();
        if (m instanceof ConsoleCoreMenu x) return x.getBlockPos();
        return null;
    }
}
