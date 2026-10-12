package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.block.SearchRadarBlock;
import com.yourname.radaraddon.block.SonarBlock;
import com.yourname.radaraddon.block.TrackingRadarBlock;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayLinker;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.display.ShipSensorScan;
import com.yourname.radaraddon.display.ShipSensorScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：墙屏屏上按钮切换显示模式。 */
public class SetSensorDisplayModePacket {
    public final BlockPos displayPos;
    public final SensorDisplayMode mode;

    public SetSensorDisplayModePacket(BlockPos displayPos, SensorDisplayMode mode) {
        this.displayPos = displayPos;
        this.mode = mode == null ? SensorDisplayMode.AUTO : mode;
    }

    public static void encode(SetSensorDisplayModePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.displayPos);
        buf.writeUtf(p.mode.getSerializedName());
    }

    public static SetSensorDisplayModePacket decode(FriendlyByteBuf buf) {
        try {
            if (buf.readableBytes() < 8) return discarded();
            BlockPos pos = buf.readBlockPos();
            if (!PacketUtf.fits(buf, 32)) return discarded();
            return new SetSensorDisplayModePacket(pos, SensorDisplayMode.fromString(buf.readUtf()));
        } catch (Throwable ignored) {
            return discarded();
        }
    }

    private static SetSensorDisplayModePacket discarded() {
        return new SetSensorDisplayModePacket(null, SensorDisplayMode.AUTO);
    }

    public static void handle(SetSensorDisplayModePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || p.displayPos == null) return;
            Level level = player.level();
            Vec3 world = worldCenter(level, p.displayPos);
            if (player.distanceToSqr(world) > 96 * 96) {
                player.displayClientMessage(Component.literal("§c离显示器太远"), true);
                return;
            }
            BlockEntity be = level.getBlockEntity(p.displayPos);
            if (!(be instanceof SensorDisplayBlockEntity display)) return;
            SensorDisplayBlockEntity master = display.resolveMaster();
            if (master == null) master = display;

            // 战术电脑跳转：按本船扫描把对应传感器挂进主/副源（墙屏只有 2 槽）
            ensureShipSensorBound(master, level, p.mode);

            if (master.getSourcePos() == null && master.getPeriscopePos() == null
                    && p.mode != SensorDisplayMode.MISSILE_CHASE
                    && p.mode != SensorDisplayMode.DESIGNATOR_SAT
                    && p.mode != SensorDisplayMode.THREAT) {
                player.displayClientMessage(Component.literal("§e请先绑定传感器"), true);
                return;
            }
            if (p.mode == SensorDisplayMode.DESIGNATOR_SAT) {
                ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
                if (ship.designator == null) {
                    player.displayClientMessage(Component.literal("§e本船未找到垂发指示器"), true);
                    return;
                }
                master.bindSource(ship.designator, SensorDisplayMode.DESIGNATOR_SAT);
            }
            if (p.mode == SensorDisplayMode.MISSILE_CHASE) {
                // 允许无绑定源
            } else if (p.mode == SensorDisplayMode.SPLIT) {
                ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
                if (ship.search == null || ship.sonar == null) {
                    player.displayClientMessage(Component.literal(
                            "§e分屏需要本船搜索+声纳"), true);
                    return;
                }
            }
            if (p.mode == SensorDisplayMode.PERISCOPE && master.getPeriscopePos() == null) {
                player.displayClientMessage(Component.literal(
                        "§e本船未找到潜望镜"), true);
                return;
            }
            if (p.mode == SensorDisplayMode.SONAR && !roleOnline(level, master, SensorDisplayMode.SONAR)) {
                player.displayClientMessage(Component.literal("§e本船未找到声纳"), true);
                return;
            }
            if (p.mode == SensorDisplayMode.SEARCH && !roleOnline(level, master, SensorDisplayMode.SEARCH)) {
                player.displayClientMessage(Component.literal("§e本船未找到搜索雷达"), true);
                return;
            }
            if (p.mode == SensorDisplayMode.TRACKING && !roleOnline(level, master, SensorDisplayMode.TRACKING)) {
                player.displayClientMessage(Component.literal("§e本船未找到跟踪雷达"), true);
                return;
            }
            if (p.mode == SensorDisplayMode.AIRBORNE && !roleOnline(level, master, SensorDisplayMode.AIRBORNE)) {
                player.displayClientMessage(Component.literal("§e本船未找到机载雷达"), true);
                return;
            }

            master.setMode(p.mode);
            // 推送对应传感器数据，避免全屏空盘
            pushForMode(player, level, master, p.mode);
            player.displayClientMessage(Component.literal(
                    "§b显示: " + label(p.mode)), true);
        });
        ctx.get().setPacketHandled(true);
    }

    /** 把本船上目标类型传感器挂到主源或副源，供 resolveEffectiveMode / 同步使用。 */
    public static void ensureShipSensorBound(SensorDisplayBlockEntity master, Level level,
                                              SensorDisplayMode mode) {
        if (master == null || level == null || mode == null) return;
        ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
        switch (mode) {
            case SEARCH -> attachSensor(master, level, ship.search);
            case SONAR -> attachSensor(master, level, ship.sonar);
            case TRACKING -> attachSensor(master, level, ship.tracking);
            case AIRBORNE -> attachSensor(master, level, ship.airborne);
            case PERISCOPE -> {
                if (ship.periscope != null) master.setPeriscopePos(ship.periscope);
            }
            case LASER_POD -> {
                if (ship.laserPod != null) master.setPeriscopePos(ship.laserPod);
            }
            case DESIGNATOR_SAT -> attachSensor(master, level, ship.designator);
            case SPLIT -> {
                if (ship.search != null && ship.sonar != null) {
                    master.bindSource(ship.search, SensorDisplayMode.SPLIT);
                    master.setSecondarySource(ship.sonar);
                }
            }
            default -> {}
        }
    }

    private static void attachSensor(SensorDisplayBlockEntity master, Level level, BlockPos target) {
        if (target == null) return;
        BlockPos cur = master.getSourcePos();
        BlockPos sec = master.getSecondarySourcePos();
        if (target.equals(cur) || target.equals(sec)) return;
        if (cur == null) {
            master.bindSource(target, SensorDisplayMode.AUTO);
            return;
        }
        // 主源已占用：写入副源（可替换旧副源，保证能切到该传感器）
        master.setSecondarySource(target);
    }

    private static boolean roleOnline(Level level, SensorDisplayBlockEntity master, SensorDisplayMode role) {
        if (matchesRole(level, master.getSourcePos(), role)
                || matchesRole(level, master.getSecondarySourcePos(), role)) {
            return true;
        }
        ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
        return switch (role) {
            case SEARCH -> ship.search != null;
            case SONAR -> ship.sonar != null;
            case TRACKING -> ship.tracking != null;
            case AIRBORNE -> ship.airborne != null;
            case PERISCOPE -> ship.periscope != null || master.getPeriscopePos() != null;
            case LASER_POD -> ship.laserPod != null
                    || (master.getPeriscopePos() != null
                    && matchesRole(level, master.getPeriscopePos(), SensorDisplayMode.LASER_POD));
            default -> false;
        };
    }

    private static boolean matchesRole(Level level, BlockPos pos, SensorDisplayMode role) {
        if (pos == null || level == null) return false;
        Block b = level.getBlockState(pos).getBlock();
        return switch (role) {
            case SEARCH -> b instanceof SearchRadarBlock;
            case SONAR -> b instanceof SonarBlock;
            case TRACKING -> b instanceof TrackingRadarBlock;
            case AIRBORNE -> b instanceof AirborneRadarBlock;
            case PERISCOPE -> b instanceof PeriscopeBlock;
            case LASER_POD -> b instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock;
            default -> false;
        };
    }

    private static void pushForMode(ServerPlayer player, Level level,
                                    SensorDisplayBlockEntity master, SensorDisplayMode mode) {
        BlockPos a = master.getSourcePos();
        BlockPos b = master.getSecondarySourcePos();
        switch (mode) {
            case SEARCH, AUTO -> {
                SensorDisplayLinker.pushSensorToPlayer(player, level, prefer(level, a, b, SearchRadarBlock.class));
            }
            case SONAR -> SensorDisplayLinker.pushSensorToPlayer(player, level,
                    prefer(level, a, b, SonarBlock.class));
            case TRACKING -> SensorDisplayLinker.pushSensorToPlayer(player, level,
                    prefer(level, a, b, TrackingRadarBlock.class));
            case AIRBORNE -> SensorDisplayLinker.pushSensorToPlayer(player, level,
                    prefer(level, a, b, AirborneRadarBlock.class));
            case SPLIT -> {
                SensorDisplayLinker.pushSensorToPlayer(player, level, prefer(level, a, b, SearchRadarBlock.class));
                SensorDisplayLinker.pushSensorToPlayer(player, level, prefer(level, a, b, SonarBlock.class));
            }
            case THREAT -> {
                SensorDisplayLinker.pushSensorToPlayer(player, level, a);
                SensorDisplayLinker.pushSensorToPlayer(player, level, b);
                ShipSensorScanResult ship = ShipSensorScan.scan(level, master.getBlockPos());
                SensorDisplayLinker.pushSensorToPlayer(player, level, ship.search);
                SensorDisplayLinker.pushSensorToPlayer(player, level, ship.sonar);
                SensorDisplayLinker.pushSensorToPlayer(player, level, ship.tracking);
                SensorDisplayLinker.pushSensorToPlayer(player, level, ship.airborne);
            }
            default -> {
                SensorDisplayLinker.pushSensorToPlayer(player, level, a);
                SensorDisplayLinker.pushSensorToPlayer(player, level, b);
            }
        }
    }

    private static BlockPos prefer(Level level, BlockPos a, BlockPos b, Class<? extends Block> type) {
        if (a != null && type.isInstance(level.getBlockState(a).getBlock())) return a;
        if (b != null && type.isInstance(level.getBlockState(b).getBlock())) return b;
        return a != null ? a : b;
    }

    private static String label(SensorDisplayMode m) {
        return switch (m) {
            case SEARCH -> "搜索";
            case SONAR -> "声纳";
            case SPLIT -> "分屏";
            case TRACKING -> "跟踪";
            case AIRBORNE -> "机载";
            case PERISCOPE -> "潜望";
            case LASER_POD -> "激光吊舱";
            case DESIGNATOR_SAT -> "垂发卫星";
            case MISSILE_CHASE -> "导弹跟飞";
            case THREAT -> "战术电脑";
            default -> m.getSerializedName();
        };
    }

    private static Vec3 worldCenter(Level level, BlockPos pos) {
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                        ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (w != null) return w;
            }
        }
        return Vec3.atCenterOf(pos);
    }
}
