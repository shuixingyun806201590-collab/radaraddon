package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.LaserPodRackFire;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.LaserPodRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.bread.entity.Laserpoint4Entity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.network.ExitLaserPodPacket;
import com.yourname.radaraddon.network.FcrWeaponActionPacket;
import com.yourname.radaraddon.network.LaserPodMunitionSpawnPacket;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.network.LaserPodRackSyncPacket;
import com.yourname.radaraddon.network.LaserPodSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 激光瞄准吊舱 BE：占用、瞄准、锁定 VS 舰、服务端激光光斑。
 */
public class LaserTargetingPodBlockEntity extends BlockEntity {

    public static final float MAX_YAW = 155f;
    /**
     * 机腹倒置：相对 FACING，正俯仰朝地、负俯仰朝机腹/天空。
     * 向下几乎不限，向上只留一点余量。
     */
    public static final float MIN_PITCH = -12f;
    public static final float MAX_PITCH = 89.5f;
    /** 斜距上限：射线 / 光斑 / F 锁 / STAB 虚点 / 光束同一常量 */
    public static final double MAX_LASE_RANGE = 2048.0;
    /** 镜头沿视线推出，避免埋进模型 */
    public static final float TIP_OUT = 0.95f;
    /**
     * electroopticalpod_2 为 3×1×1：格子中心到光学头约 1.5。
     * 再沿瞄准 look 推出一小段，侧面瞄准时相机在镜头前而不是管子侧面。
     */
    public static final float TIP_OUT_EO2 = 2.5f;
    public static final float TIP_OUT_EO2_HEAD = 1.5f;
    public static final float TIP_OUT_EO2_LOOK = 0.45f;
    /** 同船坐垫进镜可远离吊舱；异船仍限近距离 */
    public static final double MAX_USE_DIST = 12.0;
    public static final double MAX_USE_DIST_SAME_SHIP = 96.0;
    /** electroopticalpod_2 视觉平移（像素，1px=1/16 格），不改碰撞。 */
    public static final int SHIFT_MIN = -8;
    public static final int SHIFT_MAX = 8;

    private int shiftX;
    private int shiftY;
    private int shiftZ;

    private UUID currentUser = null;
    private float yawOffset = 0f;
    private float pitchOffset = 35f;
    private float zoom = 0.28f;
    private long lockedShipId = 0L;
    private boolean lasing = false;
    private long lastExitTime = 0;
    private static final long EXIT_COOLDOWN_MS = 250;

    @Nullable
    private UUID spotEntityId = null;

    private Vec3 aimPoint = Vec3.ZERO;
    private double aimRange = 0;
    private int selectedRackSlot = 0;
    private List<LaserPodRackScan.Slot> cachedRacks = List.of();
    private long lastFireGameTime = -100;
    /** 进舱后若干 tick 内拒绝开火（防 GUI 左键穿透） */
    private long fireGuardUntilGameTime = -1;

    public LaserTargetingPodBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.LASER_TARGETING_POD_ENTITY.get(), pos, state);
    }

    public UUID getUser() {
        return currentUser;
    }

    public boolean setUser(@Nullable UUID user) {
        if (user != null && System.currentTimeMillis() - lastExitTime < EXIT_COOLDOWN_MS) {
            return false;
        }
        this.currentUser = user;
        if (user == null) {
            lastExitTime = System.currentTimeMillis();
            setLasing(false);
            fireGuardUntilGameTime = -1;
            // clear any operator mapped to this pod
            LaserPodRegistry.clearOperatorForPod(worldPosition);
        } else {
            LaserPodRegistry.setOperator(user, worldPosition);
            if (level instanceof ServerLevel sl) {
                boolean wingman = user != null
                        && com.yourname.radaraddon.wingman.WingmanPilotIndex.stationOf(user) != null;
                fireGuardUntilGameTime = sl.getGameTime() + (wingman ? 8 : 40);
            }
        }
        setChanged();
        sync();
        return true;
    }

    public float getYawOffset() { return yawOffset; }
    public float getPitchOffset() { return pitchOffset; }
    public float getZoom() { return zoom; }
    public long getLockedShipId() { return lockedShipId; }
    public boolean isLasing() { return lasing; }
    public Vec3 getAimPoint() { return aimPoint; }
    @Nullable
    public UUID getSpotId() { return spotEntityId; }

    public BlockPos bindIndexPos() {
        if (currentUser != null) {
            BlockPos st = com.yourname.radaraddon.wingman.WingmanPilotIndex.stationOf(currentUser);
            if (st != null) return st;
        }
        return worldPosition;
    }

    public void applyWingmanAim(Vec3 aim, double range) {
        this.aimPoint = aim == null ? Vec3.ZERO : aim;
        this.aimRange = range;
    }

    public void tickLaserSpot(ServerLevel sl) {
        ensureSpot(sl);
    }

    public void publishIlluminationAt(ServerLevel sl, BlockPos indexPos, Vec3 operator, long ownerId) {
        publishIlluminationAt(sl, indexPos, operator, ownerId, -1);
    }

    public void publishIlluminationAt(ServerLevel sl, BlockPos indexPos, Vec3 operator, long ownerId, int iffOverride) {
        if (sl == null || indexPos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (!lasing || aimPoint == null || aimRange <= 0.5) {
            LaserIlluminationIndex.removePod(sl, indexPos);
            return;
        }
        Object host = VS2ReflectionHelper.getShipManagingPos(sl, indexPos);
        long hostId = host != null ? VS2ReflectionHelper.getShipId(host) : 0L;
        int iff = iffOverride >= 0 ? IffRegistry.clamp(iffOverride)
                : (hostId != 0L ? IffRegistry.get(sl, hostId) : 0);
        Vec3 op = operator != null ? operator : VsShipCache.getBlockWorldPos(sl, indexPos);
        LaserIlluminationIndex.putPod(sl, indexPos, new LaserIlluminationSnap(
                LaserIlluminationSnap.POD, 2, iff, aimPoint, op, currentUser, indexPos, ownerId));
    }
    public double getAimRange() { return aimRange; }
    public int getShiftX() { return shiftX; }
    public int getShiftY() { return shiftY; }
    public int getShiftZ() { return shiftZ; }

    public boolean nudgeToward(Direction face) {
        if (face == null) return false;
        int nx = Mth.clamp(shiftX + face.getStepX(), SHIFT_MIN, SHIFT_MAX);
        int ny = Mth.clamp(shiftY + face.getStepY(), SHIFT_MIN, SHIFT_MAX);
        int nz = Mth.clamp(shiftZ + face.getStepZ(), SHIFT_MIN, SHIFT_MAX);
        if (nx == shiftX && ny == shiftY && nz == shiftZ) return false;
        shiftX = nx;
        shiftY = ny;
        shiftZ = nz;
        setChanged();
        sync();
        return true;
    }

    public Vec3 visualShiftWorld(@Nullable Object ship) {
        Vec3 local = new Vec3(shiftX / 16.0, shiftY / 16.0, shiftZ / 16.0);
        if (local.lengthSqr() < 1.0e-12) return Vec3.ZERO;
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.transformDirectionToWorld(ship, local);
            if (w != null) return w;
        }
        return local;
    }

    public String shiftHud(BlockState state) {
        Direction facing = state != null && state.hasProperty(LaserTargetingPodBlock.FACING)
                ? state.getValue(LaserTargetingPodBlock.FACING) : Direction.NORTH;
        Direction right = facing.getClockWise();
        int along = shiftX * facing.getStepX() + shiftZ * facing.getStepZ();
        int lat = shiftX * right.getStepX() + shiftZ * right.getStepZ();
        return "§a吊舱 §f前" + along + " 右" + lat + " 上" + shiftY + " §7px";
    }

    public void setLook(float yaw, float pitch) {
        float ny = Mth.clamp(yaw, -MAX_YAW, MAX_YAW);
        float np = Mth.clamp(pitch, MIN_PITCH, MAX_PITCH);
        if (Math.abs(ny - yawOffset) < 0.05f && Math.abs(np - pitchOffset) < 0.05f) return;
        this.yawOffset = ny;
        this.pitchOffset = np;
        setChanged();
    }

    public void setZoom(float z) {
        this.zoom = Mth.clamp(z, 0.05f, 1.0f);
        setChanged();
    }

    public void setLockedShipId(long id) {
        this.lockedShipId = id;
        setChanged();
        sync();
        refreshPaintRegistry();
        // 解锁不再关掉 L：线控与锁定彼此独立
        if (id == 0L && !lasing) {
            discardSpot();
        }
    }

    public void setLasing(boolean on) {
        if (this.lasing == on) return;
        this.lasing = on;
        setChanged();
        sync();
        refreshPaintRegistry();
        if (level instanceof ServerLevel sl) {
            if (on) {
                updateAim(sl, getBlockState());
                ensureSpot(sl);
                publishIllumination(sl);
            } else {
                discardSpot();
                LaserIlluminationIndex.removePod(sl, worldPosition);
            }
        }
    }

    /** 仅「激光+锁定」时登记 VS 交接；纯线控 LGB 只追 Laserpoint。 */
    private void refreshPaintRegistry() {
        if (!(level instanceof ServerLevel sl)) return;
        if (lasing && lockedShipId != 0L) {
            LaserPodRegistry.register(sl, worldPosition, lockedShipId);
        } else {
            LaserPodRegistry.unregister(sl, worldPosition);
        }
    }

    public void onBlockRemoved() {
        if (level instanceof ServerLevel sl) {
            LaserPodRegistry.unregister(sl, worldPosition);
            LaserIlluminationIndex.removePod(sl, worldPosition);
            discardSpot();
            kickUser();
        }
    }

    private void kickUser() {
        if (currentUser == null || !(level instanceof ServerLevel sl)) return;
        ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(currentUser);
        if (sp != null) {
            RadarAddonNetwork.sendToClient(sp, new ExitLaserPodPacket(worldPosition));
        }
        LaserPodRegistry.clearOperator(currentUser);
        currentUser = null;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LaserTargetingPodBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;

        if (be.currentUser != null) {
            ServerPlayer user = sl.getServer().getPlayerList().getPlayer(be.currentUser);
            if (user == null || !be.isUserInRange(user)) {
                be.setUser(null);
                if (user != null) {
                    RadarAddonNetwork.sendToClient(user, new ExitLaserPodPacket(pos));
                }
            }
        }

        // 没人坐舱却 lase=true（存档/掉线）：每 tick 2048 格 DDA，Spark 会顶在这
        if (be.currentUser == null) {
            if (be.lasing) be.setLasing(false);
            else {
                LaserIlluminationIndex.removePod(sl, pos);
                if (be.spotEntityId != null) be.discardSpot();
            }
            return;
        }

        long gt = sl.getGameTime();
        if ((gt & 1L) == 0L) {
            // 开 L 才打超远射线；HUD 准星由客户端自己 clip
            if (be.lasing) {
                be.updateAim(sl, state);
                be.ensureSpot(sl);
                be.publishIllumination(sl);
            } else {
                LaserIlluminationIndex.removePod(sl, pos);
            }
            ServerPlayer user = sl.getServer().getPlayerList().getPlayer(be.currentUser);
            if (user != null) {
                RadarAddonNetwork.sendToClient(user, new LaserPodSyncPacket(
                        pos, be.yawOffset, be.pitchOffset, be.zoom,
                        be.lockedShipId, be.lasing,
                        be.aimPoint.x, be.aimPoint.y, be.aimPoint.z, be.aimRange));
            }
        }
        if (gt % 10L == 0L) {
            if (be.lockedShipId != 0L
                    && !VsShipCache.exists(sl, be.lockedShipId)
                    && VS2ReflectionHelper.getShipById(sl, be.lockedShipId) == null) {
                be.setLockedShipId(0L);
            }
            be.refreshRackCache();
            be.syncRacksToUser();
            be.sync();
        }
    }

    public void setSelectedRackSlot(int slot) {
        this.selectedRackSlot = Mth.clamp(slot, 0, LaserPodRackScan.FCR_MAX_SLOTS - 1);
        setChanged();
    }

    public int getSelectedRackSlot() {
        return selectedRackSlot;
    }

    public void refreshRackCache() {
        if (!(level instanceof ServerLevel sl)) return;
        if (currentUser != null) {
            net.minecraft.core.BlockPos station = com.yourname.radaraddon.wingman.WingmanPilotIndex.stationOf(currentUser);
            if (station != null) {
                cachedRacks = com.yourname.radaraddon.wingman.WingmanOps.scanFromStation(sl, station, LaserPodRackScan.FCR_MAX_SLOTS);
                if (cachedRacks.isEmpty()) {
                    UUID wmId = com.yourname.radaraddon.wingman.WingmanPilotIndex.wingmanOf(currentUser);
                    if (wmId != null) {
                        var e = sl.getEntity(wmId);
                        if (e instanceof com.yourname.radaraddon.wingman.LoyalWingmanEntity wm) {
                            cachedRacks = new java.util.ArrayList<>();
                            com.yourname.radaraddon.bread.cannon.ContraptionRackAccess.collectOn(wm, cachedRacks);
                        }
                    }
                }
                if (selectedRackSlot >= cachedRacks.size() && !cachedRacks.isEmpty()) {
                    selectedRackSlot = 0;
                }
                return;
            }
        }
        cachedRacks = LaserPodRackScan.scan(level, worldPosition, LaserPodRackScan.FCR_MAX_SLOTS);
        if (selectedRackSlot >= cachedRacks.size() && !cachedRacks.isEmpty()) {
            selectedRackSlot = 0;
        }
    }

    public void syncRacksToUser() {
        if (!(level instanceof ServerLevel sl) || currentUser == null) return;
        ServerPlayer user = sl.getServer().getPlayerList().getPlayer(currentUser);
        if (user == null) return;
        if (cachedRacks.isEmpty()) refreshRackCache();
        List<LaserPodRackEntry> entries = new ArrayList<>(cachedRacks.size());
        for (LaserPodRackScan.Slot s : cachedRacks) {
            entries.add(new LaserPodRackEntry(s.pos(), s.loaded(), s.count(), s.kind()));
        }
        RadarAddonNetwork.sendToClient(user,
                new LaserPodRackSyncPacket(worldPosition, selectedRackSlot, entries));
    }

    public void syncRacksToUserKeyed(@Nullable BlockPos packetPos) {
        if (!(level instanceof ServerLevel sl) || currentUser == null) return;
        ServerPlayer user = sl.getServer().getPlayerList().getPlayer(currentUser);
        if (user == null) return;
        if (cachedRacks.isEmpty()) refreshRackCache();
        List<LaserPodRackEntry> entries = new ArrayList<>(cachedRacks.size());
        for (LaserPodRackScan.Slot s : cachedRacks) {
            entries.add(new LaserPodRackEntry(s.pos(), s.loaded(), s.count(), s.kind()));
        }
        BlockPos key = packetPos != null ? packetPos : worldPosition;
        RadarAddonNetwork.sendToClient(user,
                new LaserPodRackSyncPacket(key, selectedRackSlot, entries));
    }

    /**
     * @return 动作回馈消息；成功发射也返回提示
     */
    @Nullable
    public String tryFireSelectedRack(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return "§c服务端错误";
        if (fireGuardUntilGameTime >= 0 && sl.getGameTime() < fireGuardUntilGameTime) {
            return "§7进舱稳定中，暂不可发射";
        }
        if (sl.getGameTime() - lastFireGameTime < 8) return "§7发射冷却中";

        refreshRackCache();
        if (cachedRacks.isEmpty()) return "§c本船未检测到挂架";
        if (selectedRackSlot < 0 || selectedRackSlot >= cachedRacks.size()) {
            selectedRackSlot = 0;
        }
        LaserPodRackScan.Slot slot = cachedRacks.get(selectedRackSlot);
        if (!slot.loaded()) {
            syncRacksToUser();
            return "§c挂架为空";
        }
        String deny = com.yourname.radaraddon.munition.MunitionLoad.denyReason(sl, slot.pos(), slot);
        if (deny != null) {
            syncRacksToUser();
            return deny;
        }

        byte kind = slot.kind();
        boolean rocketKind = LaserPodRackScan.isRocketKind(kind);
        boolean dualAtgm = LaserPodRackScan.isAtgmDualKind(kind);
        boolean laserKind = LaserPodRackScan.isLaserSeekerKind(kind)
                || (LaserPodRackScan.isDualModeBombKind(kind) && lasing)
                || (dualAtgm && lasing);
        boolean radarKind = LaserPodRackScan.isRadarSeekerKind(kind) && !(dualAtgm && lasing);
        boolean gpsKind = EoOptics.isGpsCoordKind(kind) && !laserKind;
        if (radarKind && lockedShipId == 0L && !rocketKind) {
            return "§c请先 F 锁定目标后再射雷达制导武器";
        }
        if (laserKind && !lasing && !rocketKind) {
            return "§c请先 L 开激光线控后再射激光弹";
        }
        if (!radarKind && !laserKind && !gpsKind && !lasing && lockedShipId == 0L && !rocketKind) {
            return "§c请先 L 开激光或 F 锁定后再射";
        }

        updateAim(sl, getBlockState());
        if (laserKind || lasing) {
            ensureSpot(sl);
        }

        LaserPodRackScan.invalidateCacheNear(worldPosition);
        Entity munition = null;
        boolean ok;
        BlockPos bindPos = bindIndexPos();
        if (laserKind) {
            LaserSpotGuidance.beginBind(spotEntityId, bindPos);
        }
        try {
            if (gpsKind) {
                PendingPgBind.begin(aimPoint, 0L);
                try {
                    ok = fireAssembledOrWorld(sl, slot.pos());
                    if (!ok) ok = LaserPodRackFire.fireDirect(sl, slot.pos());
                    munition = findNearbyMunition(sl, slot.pos());
                } finally {
                    PendingPgBind.end();
                }
            } else {
                ok = fireAssembledOrWorld(sl, slot.pos());
                if (!ok) ok = LaserPodRackFire.fireDirect(sl, slot.pos());
            }
        } finally {
            if (laserKind) LaserSpotGuidance.endBind();
        }
        if (!ok) {
            return "§c发射失败";
        }
        lastFireGameTime = sl.getGameTime();
        RadarAddonMod.LOGGER.info("[LaserPod] fire rack={} slot={} kind={} lock={} lase={} gps={}",
                slot.pos(), selectedRackSlot, kind, lockedShipId, lasing, gpsKind);

        if (radarKind && lockedShipId != 0L) {
            player.getPersistentData().putLong("locked_ship", lockedShipId);
            tagRadarSoon(sl, slot.pos(), lockedShipId);
            if (munition == null) munition = findNearbyMunition(sl, slot.pos());
        } else if (laserKind) {
            munition = tagLaserSoon(sl, slot.pos(), spotEntityId, munition, bindPos);
        }
        notifyMunitionSpawn(munition);

        refreshRackCache();
        syncRacksToUser();
        String ammo = ammoLabel(kind);
        if (gpsKind) {
            return "§aGPS " + ammo + " #" + (selectedRackSlot + 1) + " → 落点";
        }
        if (radarKind && lockedShipId != 0L) {
            return "§a雷达制导 " + ammo + " #" + (selectedRackSlot + 1) + " → #" + lockedShipId;
        }
        if (lasing) {
            return "§a线控 " + ammo + " #" + (selectedRackSlot + 1) + "（追准星光斑）";
        }
        return "§a锁定制导 " + ammo + " #" + (selectedRackSlot + 1);
    }

    private boolean fireAssembledOrWorld(ServerLevel sl, BlockPos rackPos) {
        if (currentUser != null) {
            BlockPos station = com.yourname.radaraddon.wingman.WingmanPilotIndex.stationOf(currentUser);
            if (station != null) {
                var wm = com.yourname.radaraddon.wingman.DroneStationIndex.findWingman(sl, station);
                if (wm != null && com.yourname.radaraddon.bread.cannon.ContraptionRackAccess.tryFireOn(sl, wm, rackPos)) {
                    return true;
                }
            }
        }
        return LaserPodRackScan.fire(sl, rackPos);
    }

    private static String ammoLabel(int kind) {
        return LaserPodRackScan.zhName((byte) kind, 1);
    }

    private void notifyMunitionSpawn(@Nullable Entity munition) {
        if (munition == null || currentUser == null || !(level instanceof ServerLevel sl)) return;
        ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(currentUser);
        if (sp != null) {
            RadarAddonNetwork.sendToClient(sp, new LaserPodMunitionSpawnPacket(munition.getId(), munition.getUUID()));
        }
    }

    private void tagRadarSoon(ServerLevel sl, BlockPos rackPos, long shipId) {
        Runnable tag = () -> FcrWeaponActionPacket.tagNearby(sl, rackPos, shipId);
        tag.run();
        int t = sl.getServer().getTickCount();
        sl.getServer().tell(new TickTask(t + 1, tag));
        sl.getServer().tell(new TickTask(t + 2, tag));
    }

    @Nullable
    private Entity tagLaserSoon(ServerLevel sl, BlockPos rackPos, UUID spotId, @Nullable Entity already) {
        return tagLaserSoon(sl, rackPos, spotId, already, bindIndexPos());
    }

    @Nullable
    private Entity tagLaserSoon(ServerLevel sl, BlockPos rackPos, UUID spotId, @Nullable Entity already, BlockPos bindPos) {
        BlockPos key = bindPos != null ? bindPos : worldPosition;
        Entity first = already != null ? already : findNearbyMunition(sl, rackPos);
        if (first != null) {
            LaserSpotGuidance.tagFromPod(first, spotId, key);
            final UUID id = first.getUUID();
            Runnable retry = () -> {
                Entity e = sl.getEntity(id);
                if (e == null || !e.isAlive()) e = findNearbyMunition(sl, rackPos);
                if (e != null) LaserSpotGuidance.tagFromPod(e, spotId, key);
            };
            int t = sl.getServer().getTickCount();
            sl.getServer().tell(new TickTask(t + 1, retry));
            sl.getServer().tell(new TickTask(t + 2, retry));
            return first;
        }
        Runnable delayed = () -> {
            Entity e = findNearbyMunition(sl, rackPos);
            if (e != null) {
                LaserSpotGuidance.tagFromPod(e, spotId, key);
                notifyMunitionSpawn(e);
            }
        };
        int t = sl.getServer().getTickCount();
        sl.getServer().tell(new TickTask(t + 1, delayed));
        sl.getServer().tell(new TickTask(t + 2, delayed));
        return null;
    }

    @Nullable
    private static Entity findNearbyMunition(ServerLevel sl, BlockPos rackPos) {
        Vec3 rackW = RackVsLaunch.rackWorldCenter(sl, rackPos);
        AABB box = new AABB(rackW, rackW).inflate(16.0);
        Entity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : sl.getEntities((Entity) null, box, ent -> ent != null && ent.isAlive())) {
            String n = e.getType().toShortString().toLowerCase();
            if (!(n.contains("missile") || n.contains("tanshe") || n.contains("jdam")
                    || n.contains("cruise") || n.contains("agm") || n.contains("bomb")
                    || n.contains("arm") || n.contains("rocket"))) continue;
            double d = e.distanceToSqr(rackW);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    private boolean isUserInRange(ServerPlayer user) {
        if (user == null) return false;
        BlockPos local = com.yourname.radaraddon.wingman.WingmanPilotIndex.localPodOf(user.getUUID());
        BlockPos station = com.yourname.radaraddon.wingman.WingmanPilotIndex.stationOf(user.getUUID());
        if (station != null && local != null && worldPosition.equals(local)) {
            return com.yourname.radaraddon.network.NetworkGuards.requireNearBlock(
                    user, station, com.yourname.radaraddon.network.NetworkGuards.DEFAULT_BLOCK_RANGE);
        }
        Vec3 podWorld = level instanceof ServerLevel sl
                ? VsShipCache.getBlockWorldPos(sl, worldPosition)
                : Vec3.atCenterOf(worldPosition);
        double distSq = user.distanceToSqr(podWorld);
        if (distSq <= MAX_USE_DIST * MAX_USE_DIST) return true;
        if (distSq > MAX_USE_DIST_SAME_SHIP * MAX_USE_DIST_SAME_SHIP) return false;
        if (!(level instanceof ServerLevel sl)) return false;
        Object podShip = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (podShip == null) return false;
        long podId = VS2ReflectionHelper.getShipId(podShip);
        Object userShip = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(user.position()));
        if (userShip == null && user.getVehicle() != null) {
            userShip = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(user.getVehicle().position()));
        }
        return userShip != null && VS2ReflectionHelper.getShipId(userShip) == podId;
    }

    private void updateAim(ServerLevel sl, BlockState state) {
        Vec3 center = VsShipCache.getBlockWorldPos(sl, worldPosition);
        Vec3 look = computeLookDir(state);
        Vec3 tip = tipWorld(sl, state, center, look);

        // 无人占用且未开激光：不要每 tick 打超远射线
        if (!lasing && currentUser == null) {
            aimPoint = tip.add(look.scale(Math.min(MAX_LASE_RANGE, 80)));
            aimRange = tip.distanceTo(aimPoint);
            return;
        }

        Vec3 end = tip.add(look.scale(MAX_LASE_RANGE));
        long skipShip = 0L;
        Object own = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (own != null) skipShip = VS2ReflectionHelper.getShipId(own);
        // 必须打到船坞体素，不能停在目标船世界 AABB 空面上（炸弹会在盒边晃）
        aimPoint = WorldShipRayClip.hitOrEnd(sl, tip, end, skipShip);
        aimRange = tip.distanceTo(aimPoint);
    }

    /** P2：本舰光电吊舱开 L 时登记联合照射。禁止内部类。 */
    private void publishIllumination(ServerLevel sl) {
        if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            if (sl != null) LaserIlluminationIndex.removePod(sl, worldPosition);
            return;
        }
        if (!lasing || aimPoint == null || aimRange <= 0.5) {
            LaserIlluminationIndex.removePod(sl, worldPosition);
            return;
        }
        Object own = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        long shipId = own != null ? VS2ReflectionHelper.getShipId(own) : 0L;
        int iff = shipId != 0L ? IffRegistry.get(sl, shipId) : 0;
        Vec3 op = VsShipCache.getBlockWorldPos(sl, worldPosition);
        LaserIlluminationIndex.putPod(sl, worldPosition, new LaserIlluminationSnap(
                LaserIlluminationSnap.POD, 2, iff, aimPoint, op, null, worldPosition, shipId));
    }

    /** II 型镜头在光学头前方；旧吊舱沿瞄准短推出。锁舰不再覆盖该落点。 */
    public static Vec3 tipWorld(ServerLevel sl, BlockState state, BlockPos worldPos, Vec3 center, Vec3 look) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPos);
        Vec3 mount = center;
        if (sl.getBlockEntity(worldPos) instanceof LaserTargetingPodBlockEntity pod) {
            mount = mount.add(pod.visualShiftWorld(ship));
        }
        return EoOptics.opticalTip(state, mount, look, ship);
    }

    private Vec3 tipWorld(ServerLevel sl, BlockState state, Vec3 center, Vec3 look) {
        return tipWorld(sl, state, worldPosition, center, look);
    }

    public Vec3 computeLookDir(BlockState state) {
        Direction face = state.getValue(LaserTargetingPodBlock.FACING);
        Vec3 localLook = Vec3.atLowerCornerOf(face.getNormal()).normalize();
        Vec3 worldLook = localLook;
        if (level instanceof ServerLevel sl) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) {
                Vec3 tw = VS2ReflectionHelper.transformDirectionToWorld(ship, localLook);
                if (tw != null) worldLook = tw.normalize();
            }
        }
        float baseYaw = (float) Math.toDegrees(Math.atan2(-worldLook.x, worldLook.z));
        float basePitch = (float) Math.toDegrees(Math.asin(Mth.clamp(-worldLook.y, -1, 1)));
        float yaw = baseYaw + yawOffset;
        float pitch = Mth.clamp(basePitch + pitchOffset, -89.5f, 89.5f);
        float yr = yaw * ((float) Math.PI / 180f);
        float pr = pitch * ((float) Math.PI / 180f);
        float cosP = Mth.cos(pr);
        return new Vec3(-Mth.sin(yr) * cosP, -Mth.sin(pr), Mth.cos(yr) * cosP).normalize();
    }

    private void ensureSpot(ServerLevel sl) {
        if (aimPoint == null || aimRange <= 0.5 || aimRange > MAX_LASE_RANGE) {
            discardSpot();
            return;
        }
        Entity existing = spotEntityId == null ? null : sl.getEntity(spotEntityId);
        if (existing == null || !existing.isAlive()) {
            Laserpoint4Entity spot = new Laserpoint4Entity(MianbaosModernwarfareModEntities.LASERPOINT_4.get(), sl);
            spot.moveTo(aimPoint.x, aimPoint.y, aimPoint.z, 0, 0);
            spot.setNoGravity(true);
            spot.setInvisible(true);
            spot.setSilent(true);
            spot.setInvulnerable(true);
            spot.setPersistenceRequired();
            spot.getPersistentData().putBoolean("radaraddon_server_spot", true);
            spot.getPersistentData().putLong("radaraddon_pod_ship", lockedShipId);
            sl.addFreshEntity(spot);
            spotEntityId = spot.getUUID();
        } else {
            existing.moveTo(aimPoint.x, aimPoint.y, aimPoint.z, 0, 0);
            existing.setInvulnerable(true);
            existing.getPersistentData().putBoolean("radaraddon_server_spot", true);
            existing.getPersistentData().putLong("radaraddon_pod_ship", lockedShipId);
        }
        // 红激光落点（REDLASER + 红尘光晕）
        if (sl.getGameTime() % 2 == 0) {
            sl.sendParticles(
                    com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.REDLASER.get(),
                    aimPoint.x, aimPoint.y + 0.15, aimPoint.z, 2, 0.04, 0.04, 0.04, 0.0);
            sl.sendParticles(
                    new net.minecraft.core.particles.DustParticleOptions(
                            new org.joml.Vector3f(1.0f, 0.12f, 0.08f), 1.15f),
                    aimPoint.x, aimPoint.y + 0.05, aimPoint.z, 3, 0.12, 0.04, 0.12, 0.0);
        }
    }

    private void discardSpot() {
        if (spotEntityId == null || !(level instanceof ServerLevel sl)) return;
        Entity e = sl.getEntity(spotEntityId);
        if (e != null) e.discard();
        spotEntityId = null;
    }

    private void sync() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("yaw", yawOffset);
        tag.putFloat("pitch", pitchOffset);
        tag.putFloat("zoom", zoom);
        tag.putLong("lock", lockedShipId);
        tag.putBoolean("lase", lasing);
        tag.putInt("rack", selectedRackSlot);
        tag.putByte("sx", (byte) shiftX);
        tag.putByte("sy", (byte) shiftY);
        tag.putByte("sz", (byte) shiftZ);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        yawOffset = tag.getFloat("yaw");
        pitchOffset = tag.contains("pitch") ? tag.getFloat("pitch") : 35f;
        pitchOffset = Mth.clamp(pitchOffset, MIN_PITCH, MAX_PITCH);
        zoom = tag.contains("zoom") ? tag.getFloat("zoom") : 0.28f;
        lockedShipId = tag.getLong("lock");
        lasing = tag.getBoolean("lase");
        if (tag.contains("rack")) {
            selectedRackSlot = Mth.clamp(tag.getInt("rack"), 0, LaserPodRackScan.FCR_MAX_SLOTS - 1);
        }
        shiftX = Mth.clamp(tag.getByte("sx"), SHIFT_MIN, SHIFT_MAX);
        shiftY = Mth.clamp(tag.getByte("sy"), SHIFT_MIN, SHIFT_MAX);
        shiftZ = Mth.clamp(tag.getByte("sz"), SHIFT_MIN, SHIFT_MAX);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        saveAdditional(tag);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        double pad = getBlockState().getBlock() instanceof ElectroOpticalPod2Block ? 4.0 : 1.5;
        double extra = Math.max(Math.abs(shiftX), Math.max(Math.abs(shiftY), Math.abs(shiftZ))) / 16.0;
        return new AABB(worldPosition).inflate(pad + extra);
    }
}
