package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.menu.CoordinateDesignatorMenu;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.network.DesignatorDataPacket;
import com.yourname.radaraddon.network.DesignatorRtsSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class CoordinateDesignatorBlockEntity extends BlockEntity implements MenuProvider {
    private boolean powered = true;
    private long designatedShipId = 0L;
    private Vec3 designatedPos = null;
    private int tickCounter = 0;

    // 手动目标模式
    private Vec3 manualTargetPos = null;
    private boolean isManualTarget = false;
    private double manualHeightOffset = 0.0;
    private long manualVirtualId = 0L;

    // RTS扫描系统
    private final List<ShipScanResult> rtsScanResults = new ArrayList<>();
    private int rtsScanTimer = 0;
    private static final int RTS_SCAN_INTERVAL = 60; // 每3秒扫描一次
    private static final double RTS_SCAN_RANGE = 500.0;

    // 发射架同步优化
    private Vec3 lastSyncedPos = null;
    private final List<BlockPos> cachedLaunchers = new ArrayList<>();
    private int launcherRescanCooldown = 0;

    public CoordinateDesignatorBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.COORDINATE_DESIGNATOR_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, CoordinateDesignatorBlockEntity entity) {
        if (level.isClientSide || !entity.powered) return;
        if (!(level instanceof ServerLevel slIdle)) return;
        NavalFcSlewBridge.noteDesignator(slIdle, pos);
        if (SensorIdlePower.tickIdle(slIdle, pos, entity, SensorIdlePower.isGuiOrWatch(slIdle, pos))) return;
        if (!SensorTickGate.shouldRunDesignator(level, pos)) return;
        entity.tickCounter++;

        // 新增：首次 tick 强制同步（确保客户端立即收到世界坐标）
        if (entity.tickCounter == 1) {
            entity.syncToClients((ServerLevel) level);
        }

        if (entity.tickCounter % 10 == 0) {
            entity.syncToClients((ServerLevel) level);
        }

        // RTS扫描：每60tick执行一次VS Ship扫描并同步到RTS客户端
        entity.rtsScanTimer++;
        if (entity.rtsScanTimer >= RTS_SCAN_INTERVAL) {
            entity.rtsScanTimer = 0;
            entity.performRtsScan((ServerLevel) level);
            entity.syncRtsData((ServerLevel) level);
        }

        if (entity.tickCounter % 20 == 0 && entity.getDesignatedPos() != null) {
            Vec3 currentTarget = entity.getDesignatedPos();
            if (entity.lastSyncedPos == null || currentTarget.distanceTo(entity.lastSyncedPos) > 1.0) {
                entity.syncToLaunchers((ServerLevel) level, currentTarget);
                entity.lastSyncedPos = currentTarget;
            }
        }
    }

    private void syncToLaunchers(ServerLevel level, Vec3 target) {
        BlockPos center = this.worldPosition;
        if (launcherRescanCooldown-- <= 0 || cachedLaunchers.isEmpty()) {
            cachedLaunchers.clear();
            int range = 20;
            ExistingBlockEntities.forEach(level, center, range, 5, range, be -> {
                BlockPos check = be.getBlockPos();
                if (Math.abs(check.getX() - center.getX())
                        + Math.abs(check.getY() - center.getY())
                        + Math.abs(check.getZ() - center.getZ()) > range) {
                    return;
                }
                if (!isLauncherReceiver(be)) return;
                cachedLaunchers.add(check.immutable());
            });
            launcherRescanCooldown = cachedLaunchers.isEmpty() ? 20 : 300;
        }

        for (BlockPos check : cachedLaunchers) {
            if (!level.isLoaded(check)) continue;
            BlockEntity be = ExistingBlockEntities.get(level, check);
            if (be == null || !isLauncherReceiver(be)) continue;
            CompoundTag tag = be.getPersistentData();
            tag.putDouble("target_x", target.x);
            tag.putDouble("target_y", target.y);
            tag.putDouble("target_z", target.z);
            tag.putDouble("x_target", target.x);
            tag.putDouble("y_target", target.y);
            tag.putDouble("z_target", target.z);
            tag.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
            tag.putBoolean("\u9501\u5B9A\u6A21\u5F0D", false);
            be.setChanged();
            level.sendBlockUpdated(check, be.getBlockState(), be.getBlockState(), 3);
        }
    }

    /** 只写面包挂架/发射器（发射时从自身 ForgeData 读坐标）和 ordinance 导引头，不碰箱子或其他模组方块。 */
    private static boolean isLauncherReceiver(BlockEntity be) {
        if (be.getClass().getName().startsWith("com.yourname.radaraddon.bread.block.entity.")) return true;
        return com.yourname.radaraddon.ordnance.OrdinanceKind.isSeekerBlock(be.getBlockState().getBlock());
    }

    // === RTS扫描系统 ===

    private void performRtsScan(ServerLevel level) {
        Vec3 radarPos = VsShipCache.getBlockWorldPos(level, this.worldPosition);
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(level, this.worldPosition);
        long myShipId = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;

        rtsScanResults.clear();
        if (!VS2ReflectionHelper.isVS2Present()) return;

        List<ShipScanResult> all = VS2ReflectionHelper.scanShips(level, radarPos, RTS_SCAN_RANGE);
        for (ShipScanResult ship : all) {
            if (ship.shipId == myShipId) continue;
            double relY = ship.center.y - radarPos.y;
            if (relY < -10) continue; // 过滤水下目标
            rtsScanResults.add(ship);
        }
    }

    private void syncRtsData(ServerLevel level) {
        Vec3 radarPos = VsShipCache.getBlockWorldPos(level, this.worldPosition);

        Vec3 posToSend = getDesignatedPos() != null ? getDesignatedPos() : Vec3.ZERO;
        DesignatorRtsSyncPacket pkt = new DesignatorRtsSyncPacket(
                worldPosition, new ArrayList<>(rtsScanResults),
                designatedShipId, posToSend, radarPos, isManualTarget);

        // 只发送给处于RTS模式中的玩家
        for (var player : level.players()) {
            if (player.getPersistentData().getBoolean("designator_rts_mode")) {
                RadarAddonNetwork.sendToClient(player, pkt);
            }
        }
    }

    // ====================

    public List<DesignatorTarget> scanTrackingRadars(ServerLevel level) {
        List<DesignatorTarget> targets = new ArrayList<>();
        BlockPos center = this.worldPosition;
        for (Map.Entry<BlockPos, Long> entry : RadarRegistry.getTrackingRadars(level).entrySet()) {
            long shipId = entry.getValue();
            if (shipId == 0) continue;
            if (entry.getKey().distSqr(center) > 400) continue;

            VsShipCache.get(level, shipId).ifPresentOrElse(ship -> {
                double dist = ship.pos().distanceTo(Vec3.atCenterOf(center));
                targets.add(new DesignatorTarget(shipId, ship.pos(), ship.vel(), ship.maxDim(), dist));
            }, () -> {
                VirtualTargetRegistry.get(level, shipId).ifPresent(vt -> {
                    double dist = vt.worldPos().distanceTo(Vec3.atCenterOf(center));
                    targets.add(new DesignatorTarget(shipId, vt.worldPos(), Vec3.ZERO, 10.0, dist));
                });
            });
        }
        targets.sort(Comparator.comparingDouble(DesignatorTarget::distance));
        return targets;
    }

    public void designate(long shipId) {
        if (this.level instanceof ServerLevel sl) {
            VsShipCache.get(sl, shipId).ifPresentOrElse(ship -> {
                this.designatedShipId = shipId;
                this.designatedPos = ship.pos();
                this.isManualTarget = false;
                this.manualTargetPos = null;
                this.manualVirtualId = 0L;
                this.lastSyncedPos = null;
                setChanged();
                syncToLaunchers(sl, this.designatedPos);
                syncToClients(sl);
            }, () -> {
                VirtualTargetRegistry.get(sl, shipId).ifPresent(vt -> {
                    this.designatedShipId = shipId;
                    this.designatedPos = vt.worldPos();
                    this.isManualTarget = false;
                    this.manualTargetPos = null;
                    this.manualVirtualId = shipId;
                    this.lastSyncedPos = null;
                    setChanged();
                    syncToLaunchers(sl, this.designatedPos);
                    syncToClients(sl);
                });
            });
        }
    }

    // ← 只保存手动坐标，不创建虚拟目标，不发送到火控
    public void setManualTarget(Vec3 target, double heightOffset) {
        this.manualTargetPos = target;
        this.isManualTarget = true;
        this.manualHeightOffset = heightOffset;
        this.designatedShipId = 0L;
        this.designatedPos = null;
        this.manualVirtualId = 0L;
        this.lastSyncedPos = null;
        setChanged();
        if (this.level instanceof ServerLevel sl) {
            syncToLaunchers(sl, this.manualTargetPos);
            syncToClients(sl);
        }
    }

    // ← 设置虚拟目标ID（由SendManualToTrackingPacket调用）
    public void setManualVirtualId(long virtualId) {
        this.manualVirtualId = virtualId;
        setChanged();
    }

    public void clearDesignation() {
        this.designatedShipId = 0L;
        this.designatedPos = null;
        this.isManualTarget = false;
        this.manualTargetPos = null;
        this.manualVirtualId = 0L;
        this.lastSyncedPos = null;
        setChanged();
        if (this.level instanceof ServerLevel sl) syncToClients(sl);
    }

    public Vec3 getDesignatedPos() {
        if (this.isManualTarget && this.manualTargetPos != null) return this.manualTargetPos;
        return this.designatedPos;
    }

    public boolean isManualTarget() { return isManualTarget; }
    public Vec3 getManualTargetPos() { return manualTargetPos; }
    public double getManualHeightOffset() { return manualHeightOffset; }
    public long getManualVirtualId() { return manualVirtualId; }

    private void syncToClients(ServerLevel level) {
        List<DesignatorTarget> targets = scanTrackingRadars(level);
        Vec3 posToSend = getDesignatedPos() != null ? getDesignatedPos() : Vec3.ZERO;

        Vec3 radarWorldPos = VsShipCache.getRadarWorldPos(level, this.worldPosition);

        DesignatorDataPacket pkt = new DesignatorDataPacket(worldPosition, targets, designatedShipId, posToSend, radarWorldPos, isManualTarget);
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, pkt);
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition,
                new com.yourname.radaraddon.network.SearchHandoffSyncPacket(
                        worldPosition, NavalFcSlewBridge.handoffDests(level, worldPosition)));
    }

    public boolean isPowered() { return powered; }
    public void setPowered(boolean powered) {
        this.powered = powered;
        if (!powered) clearDesignation();
        setChanged();
    }
    public long getDesignatedShipId() { return designatedShipId; }

    @Override public Component getDisplayName() { return Component.literal("垂发目标指示器"); }
    @Override public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player player) {
        return new CoordinateDesignatorMenu(containerId, this.worldPosition);
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered);
        tag.putLong("designated_ship", designatedShipId);
        if (designatedPos != null) {
            tag.putDouble("target_x", designatedPos.x);
            tag.putDouble("target_y", designatedPos.y);
            tag.putDouble("target_z", designatedPos.z);
        }
        tag.putBoolean("is_manual", isManualTarget);
        if (manualTargetPos != null) {
            tag.putDouble("manual_x", manualTargetPos.x);
            tag.putDouble("manual_y", manualTargetPos.y);
            tag.putDouble("manual_z", manualTargetPos.z);
        }
        tag.putDouble("manual_height_offset", manualHeightOffset);
        tag.putLong("manual_virtual_id", manualVirtualId);
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
        if (tag.contains("designated_ship")) this.designatedShipId = tag.getLong("designated_ship");
        if (tag.contains("target_x") && tag.contains("target_y") && tag.contains("target_z")) {
            this.designatedPos = new Vec3(tag.getDouble("target_x"), tag.getDouble("target_y"), tag.getDouble("target_z"));
        }
        if (tag.contains("is_manual")) this.isManualTarget = tag.getBoolean("is_manual");
        if (tag.contains("manual_x") && tag.contains("manual_y") && tag.contains("manual_z")) {
            this.manualTargetPos = new Vec3(tag.getDouble("manual_x"), tag.getDouble("manual_y"), tag.getDouble("manual_z"));
        }
        if (tag.contains("manual_height_offset")) this.manualHeightOffset = tag.getDouble("manual_height_offset");
        if (tag.contains("manual_virtual_id")) this.manualVirtualId = tag.getLong("manual_virtual_id");
    }
    public void forceSync() {
        if (this.level != null && !this.level.isClientSide) syncToClients((ServerLevel) this.level);
    }
}