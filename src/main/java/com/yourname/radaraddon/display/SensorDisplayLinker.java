package com.yourname.radaraddon.display;

import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.block.SearchRadarBlock;
import com.yourname.radaraddon.block.SensorDisplayBlock;
import com.yourname.radaraddon.block.SonarBlock;
import com.yourname.radaraddon.block.TrackingRadarBlock;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.radar.SensorIdlePower;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 墙屏绑定：准星 → 本船传感器扫描 → 近邻。
 */
public final class SensorDisplayLinker {

    public static final double RAY_RANGE = 64.0;
    public static final int NEAR_RADIUS = 4;

    private SensorDisplayLinker() {}

    public static boolean isSensorBlock(Block b) {
        return b instanceof SearchRadarBlock || b instanceof SonarBlock
                || b instanceof TrackingRadarBlock || b instanceof AirborneRadarBlock
                || b instanceof PeriscopeBlock;
    }

    @Nullable
    public static BlockPos findBestSensor(Level level, Player player, BlockPos displayPos) {
        if (isHud(level, displayPos)) {
            return findAirborneNear(level, player, displayPos);
        }

        HitResult hit = player.pick(RAY_RANGE, 0f, false);
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos p = ((BlockHitResult) hit).getBlockPos();
            if (isSensorBlock(level.getBlockState(p).getBlock())) {
                return p.immutable();
            }
        }

        ShipSensorScanResult ship = ShipSensorScan.scan(level, displayPos);
        if (!ship.isEmpty()) {
            return ship.primary();
        }

        return nearestSensor(level, displayPos, false);
    }

    private static boolean isHud(Level level, BlockPos displayPos) {
        return SensorDisplayBlock.isHudGlass(level.getBlockState(displayPos));
    }

    @Nullable
    private static BlockPos findAirborneNear(Level level, Player player, BlockPos displayPos) {
        HitResult hit = player.pick(RAY_RANGE, 0f, false);
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos p = ((BlockHitResult) hit).getBlockPos();
            if (level.getBlockState(p).getBlock() instanceof AirborneRadarBlock) {
                return p.immutable();
            }
        }
        ShipSensorScanResult ship = ShipSensorScan.scan(level, displayPos);
        if (ship.airborne != null) return ship.airborne;
        return nearestSensor(level, displayPos, true);
    }

    @Nullable
    private static BlockPos nearestSensor(Level level, BlockPos displayPos, boolean airborneOnly) {
        BlockPos best = null;
        int bestDist = Integer.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int r = NEAR_RADIUS;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    cursor.set(displayPos.getX() + dx, displayPos.getY() + dy, displayPos.getZ() + dz);
                    Block b = level.getBlockState(cursor).getBlock();
                    if (airborneOnly) {
                        if (!(b instanceof AirborneRadarBlock)) continue;
                    } else if (!isSensorBlock(b)) {
                        continue;
                    }
                    int d = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                    if (d < bestDist) {
                        bestDist = d;
                        best = cursor.immutable();
                    }
                }
            }
        }
        return best;
    }

    /**
     * 以船为单位绑定：自动挂上本船最近的各类雷达 + 潜望镜。
     * @return 人类可读摘要；失败返回 null
     */
    @Nullable
    public static String bindShipAndPush(ServerPlayer player, SensorDisplayBlockEntity display) {
        SensorDisplayBlockEntity master = display.resolveMaster();
        if (master == null) master = display;
        Level level = player.level();
        BlockPos anchor = master.getBlockPos();

        // 准星优先：点中某传感器则以其为主，其余仍从本船补齐
        BlockPos rayPick = null;
        HitResult hit = player.pick(RAY_RANGE, 0f, false);
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos p = ((BlockHitResult) hit).getBlockPos();
            if (isSensorBlock(level.getBlockState(p).getBlock())) {
                rayPick = p.immutable();
            }
        }

        boolean hud = isHud(level, master.getBlockPos());
        ShipSensorScanResult ship = ShipSensorScan.scan(level, anchor);
        if (hud) {
            BlockPos air = null;
            if (rayPick != null && level.getBlockState(rayPick).getBlock() instanceof AirborneRadarBlock) {
                air = rayPick;
            } else {
                air = ship.airborne;
            }
            if (air == null) return null;
            master.bindSource(air, SensorDisplayMode.AIRBORNE);
            master.setSecondarySource(null);
            pushSensorToPlayer(player, level, air);
            return "机载雷达";
        }

        if (ship.isEmpty() && rayPick == null) return null;

        BlockPos primary = rayPick != null ? rayPick : ship.primary();
        if (primary == null) return null;

        BlockPos secondary = ship.secondaryFor(primary);
        // 若准星点的是潜望，尽量用本船搜索作主源
        if (level.getBlockState(primary).getBlock() instanceof PeriscopeBlock) {
            master.setPeriscopePos(primary);
            if (ship.search != null) {
                primary = ship.search;
                secondary = ship.secondaryFor(primary);
            } else if (ship.anySensor()) {
                primary = ship.primary();
                secondary = ship.secondaryFor(primary);
            } else {
                master.bindSource(primary, SensorDisplayMode.PERISCOPE);
                pushSensorToPlayer(player, level, primary);
                return ShipSensorScan.summarize(ship);
            }
        }

        boolean split = secondary != null && isSearchSonarPair(level, primary, secondary);
        master.bindSource(primary, split ? SensorDisplayMode.SPLIT : SensorDisplayMode.AUTO);
        master.setSecondarySource(secondary);
        if (ship.periscope != null) {
            master.setPeriscopePos(ship.periscope);
        } else if (!(level.getBlockState(primary).getBlock() instanceof PeriscopeBlock)) {
            // keep existing peri if any — cleared only on full unbind
        }

        pushSensorToPlayer(player, level, master.getSourcePos());
        if (master.getSecondarySourcePos() != null) {
            pushSensorToPlayer(player, level, master.getSecondarySourcePos());
        }
        return ShipSensorScan.summarize(ship.isEmpty() && rayPick != null
                ? singleResult(level, rayPick) : ship);
    }

    private static ShipSensorScanResult singleResult(Level level, BlockPos p) {
        ShipSensorScanResult r = new ShipSensorScanResult();
        Block b = level.getBlockState(p).getBlock();
        if (b instanceof SearchRadarBlock) { r.search = p; r.searchN = 1; }
        else if (b instanceof SonarBlock) { r.sonar = p; r.sonarN = 1; }
        else if (b instanceof TrackingRadarBlock) { r.tracking = p; r.trackingN = 1; }
        else if (b instanceof AirborneRadarBlock) { r.airborne = p; r.airborneN = 1; }
        else if (b instanceof PeriscopeBlock) { r.periscope = p; r.periN = 1; }
        return r;
    }

    public static boolean bindAndPush(ServerPlayer player, SensorDisplayBlockEntity display, BlockPos source) {
        // 兼容旧包：仍可单点绑定；同时尝试补本船副源/潜望
        SensorDisplayBlockEntity master = display.resolveMaster();
        if (master == null) master = display;
        Level level = player.level();

        if (isHud(level, master.getBlockPos())) {
            if (!(level.getBlockState(source).getBlock() instanceof AirborneRadarBlock)) {
                player.displayClientMessage(Component.literal("§cHUD 屏只能绑定机载雷达"), true);
                return false;
            }
            master.bindSource(source, SensorDisplayMode.AIRBORNE);
            master.setSecondarySource(null);
            pushSensorToPlayer(player, level, source);
            return true;
        }

        if (level.getBlockState(source).getBlock() instanceof PeriscopeBlock) {
            master.setPeriscopePos(source);
            if (master.getSourcePos() == null) {
                ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
                BlockPos primary = ship.primary();
                if (primary != null && !(level.getBlockState(primary).getBlock() instanceof PeriscopeBlock)) {
                    boolean split = ship.secondaryFor(primary) != null
                            && isSearchSonarPair(level, primary, ship.secondaryFor(primary));
                    master.bindSource(primary, split ? SensorDisplayMode.SPLIT : SensorDisplayMode.AUTO);
                    master.setSecondarySource(ship.secondaryFor(primary));
                } else {
                    master.bindSource(source, SensorDisplayMode.PERISCOPE);
                }
            }
            pushSensorToPlayer(player, level, master.getSourcePos());
            return true;
        }

        if (level.getBlockState(source).getBlock() instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock) {
            master.setPeriscopePos(source);
            master.bindSource(source, SensorDisplayMode.LASER_POD);
            pushSensorToPlayer(player, level, source);
            return true;
        }

        BlockPos cur = master.getSourcePos();
        BlockPos sec = master.getSecondarySourcePos();

        if (cur == null) {
            master.bindSource(source, SensorDisplayMode.AUTO);
            ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
            BlockPos secondary = ship.secondaryFor(source);
            if (secondary != null) {
                master.setSecondarySource(secondary);
                if (isSearchSonarPair(level, source, secondary)) {
                    master.setMode(SensorDisplayMode.SPLIT);
                }
            }
            if (ship.periscope != null) master.setPeriscopePos(ship.periscope);
        } else if (cur.equals(source) || (sec != null && sec.equals(source))) {
            // refresh
        } else if (isSearchSonarPair(level, cur, source)) {
            master.setSecondarySource(source);
            master.setMode(SensorDisplayMode.SPLIT);
        } else if (!sameSensorFamily(level, cur, source)) {
            master.setSecondarySource(source);
            if (isSearchSonarPair(level, cur, source)) {
                master.setMode(SensorDisplayMode.SPLIT);
            }
        } else if (sec != null && isSearchSonarPair(level, sec, source)) {
            master.bindSource(source, SensorDisplayMode.SPLIT);
            master.setSecondarySource(sec);
        } else if (sec != null && sameSensorFamily(level, sec, source)) {
            master.setSecondarySource(source);
            if (isSearchSonarPair(level, cur, source)) {
                master.setMode(SensorDisplayMode.SPLIT);
            }
        } else {
            BlockPos keepSec = (sec != null && !sameSensorFamily(level, source, sec)) ? sec : null;
            boolean split = keepSec != null && isSearchSonarPair(level, source, keepSec);
            master.bindSource(source, split ? SensorDisplayMode.SPLIT : SensorDisplayMode.AUTO);
            master.setSecondarySource(keepSec);
        }

        ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
        if (ship.periscope != null && master.getPeriscopePos() == null) {
            master.setPeriscopePos(ship.periscope);
        }

        pushSensorToPlayer(player, level, master.getSourcePos());
        if (master.getSecondarySourcePos() != null) {
            pushSensorToPlayer(player, level, master.getSecondarySourcePos());
        }
        return true;
    }

    private static boolean isSearchSonarPair(Level level, BlockPos a, BlockPos b) {
        if (a == null || b == null || level == null) return false;
        Block ba = level.getBlockState(a).getBlock();
        Block bb = level.getBlockState(b).getBlock();
        boolean aSearch = ba instanceof SearchRadarBlock;
        boolean aSonar = ba instanceof SonarBlock;
        boolean bSearch = bb instanceof SearchRadarBlock;
        boolean bSonar = bb instanceof SonarBlock;
        return (aSearch && bSonar) || (aSonar && bSearch);
    }

    private static boolean sameSensorFamily(Level level, BlockPos a, BlockPos b) {
        if (a == null || b == null || level == null) return false;
        Block ba = level.getBlockState(a).getBlock();
        Block bb = level.getBlockState(b).getBlock();
        if (ba instanceof SearchRadarBlock && bb instanceof SearchRadarBlock) return true;
        if (ba instanceof SonarBlock && bb instanceof SonarBlock) return true;
        if (ba instanceof TrackingRadarBlock && bb instanceof TrackingRadarBlock) return true;
        if (ba instanceof AirborneRadarBlock && bb instanceof AirborneRadarBlock) return true;
        if (ba instanceof PeriscopeBlock && bb instanceof PeriscopeBlock) return true;
        return false;
    }

    public static void unbind(SensorDisplayBlockEntity display) {
        SensorDisplayBlockEntity master = display.resolveMaster();
        if (master == null) master = display;
        master.bindSource(null, SensorDisplayMode.AUTO);
    }

    public static void pushSensorToPlayer(ServerPlayer player, Level level, BlockPos source) {
        if (source == null) return;
        SensorIdlePower.wake(level, source);
        BlockEntity be = level.getBlockEntity(source);
        if (be instanceof SearchRadarBlockEntity radar) {
            radar.syncToPlayer(player);
        } else if (be instanceof SonarBlockEntity sonar) {
            sonar.syncToPlayer(player);
        } else if (be instanceof TrackingRadarBlockEntity track) {
            track.syncToPlayer(player);
        } else if (be instanceof AirborneRadarBlockEntity air) {
            air.syncToPlayer(player);
        }
    }

    public static String sensorLabel(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        Block b = st.getBlock();
        if (b instanceof SonarBlock) return "声纳";
        if (b instanceof TrackingRadarBlock) return "跟踪雷达";
        if (b instanceof AirborneRadarBlock) return "机载雷达";
        if (b instanceof PeriscopeBlock) return "潜望镜";
        if (b instanceof SearchRadarBlock) return "搜索雷达";
        return "传感器";
    }
}
