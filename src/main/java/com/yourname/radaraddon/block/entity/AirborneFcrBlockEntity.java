package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.airborne.AirborneSketchBoard;
import com.yourname.radaraddon.display.ShipSensorScan;
import com.yourname.radaraddon.firecontrol.BombReleaseOwnState;
import com.yourname.radaraddon.firecontrol.BombReleaseResult;
import com.yourname.radaraddon.firecontrol.BombReleaseSolver;
import com.yourname.radaraddon.guidance.RadiatingEmitterEntry;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.menu.AirborneFcrMenu;
import com.yourname.radaraddon.network.AirborneFcrDataPacket;
import com.yourname.radaraddon.network.AirborneMissionSyncPacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.AirborneSketchActionPacket;
import com.yourname.radaraddon.network.AirborneSketchSyncPacket;
import com.yourname.radaraddon.network.CrewBusSyncPacket;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.radionet.RadioNetIndex;
import com.yourname.radaraddon.radionet.RadioStationPublish;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.network.AirborneFcrArmSnap;
import com.yourname.radaraddon.network.AirborneEsmPlotSnap;

/** 机载火控雷达（武器官座）：从属同船机载雷达，专管挂架 / 光电 / ARM / CCRP。 */
public class AirborneFcrBlockEntity extends BlockEntity implements MenuProvider {

    public static final Map<UUID, BlockPos> FCR_PLAYERS = new ConcurrentHashMap<>();
    public static final Map<UUID, BlockPos> GPS_OPERATORS = new ConcurrentHashMap<>();

    private boolean powered = true;
    private boolean userPowerOff = false;
    private boolean idleHalted;
    private int tickCounter;
    private boolean headTrackEnabled;
    @Nullable
    private BlockPos linkedLaserPod;
    @Nullable
    private BlockPos pairedRadarPos;
    private long wsoDesignatedId;
    private long gpsShipId;
    private Vec3 gpsAim = Vec3.ZERO;
    private boolean hasGps;
    private int selectedArm;
    private final List<AirborneFcrArmSnap> armSources = new ArrayList<>();
    private BombReleaseResult lastCcrp = BombReleaseResult.empty();
    private boolean eoOccupiedByWso;
    private long cueBoostUntil;
    private int lastSyncFp = Integer.MIN_VALUE;
    private final AirbornePgBoard pgBoard = new AirbornePgBoard();
    private final AirborneSketchBoard sketchBoard = new AirborneSketchBoard();
    private BombReleaseOwnState lastOwn;
    private byte ordnanceProfile = com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_ALBM;
    private String radioCallsign = "";
    private int radioIff;

    public AirborneFcrBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AIRBORNE_FCR_ENTITY.get(), pos, state);
    }

    public boolean isPowered() {
        return powered;
    }

    public boolean isHeadTrackEnabled() {
        return headTrackEnabled;
    }

    public long getWsoDesignatedId() {
        return wsoDesignatedId;
    }

    public boolean hasGps() {
        return hasGps;
    }

    public Vec3 gpsAim() {
        return gpsAim;
    }

    public long gpsShipId() {
        return gpsShipId;
    }

    public BombReleaseResult lastCcrp() {
        return lastCcrp;
    }

    public AirbornePgBoard pgBoard() {
        return pgBoard;
    }

    public AirborneSketchBoard sketchBoard() {
        return sketchBoard;
    }

    public byte ordnanceProfile() {
        return com.yourname.radaraddon.ordnance.OrdinanceFirePlan.airborneClamp(ordnanceProfile);
    }

    public String getRadioCallsign() {
        return radioCallsign == null ? "" : radioCallsign;
    }

    public void setRadioCallsign(String name) {
        this.radioCallsign = name == null ? "" : name;
        setChanged();
        if (level instanceof ServerLevel sl) RadioStationPublish.fromFcr(sl, this);
    }

    public int getRadioIff() {
        return radioIff;
    }

    public void setRadioIff(int code) {
        this.radioIff = IffRegistry.clamp(code);
        setChanged();
    }

    public void forceClientSync() {
        lastSyncFp = Integer.MIN_VALUE;
        if (level instanceof ServerLevel sl) syncToClients(sl);
    }

    public byte cycleOrdnanceProfile() {
        ordnanceProfile = com.yourname.radaraddon.ordnance.OrdinanceFirePlan.cycleAirborne(ordnanceProfile);
        setChanged();
        if (level instanceof ServerLevel sl) {
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            lastSyncFp = Integer.MIN_VALUE;
            syncToClients(sl);
        }
        return ordnanceProfile();
    }

    public static void noteGpsOperator(UUID playerUUID, BlockPos fcrPos) {
        if (playerUUID == null || fcrPos == null) return;
        GPS_OPERATORS.put(playerUUID, fcrPos.immutable());
    }

    public static void clearGpsOperator(UUID playerUUID) {
        if (playerUUID != null) GPS_OPERATORS.remove(playerUUID);
    }

    /** 仅武器官座（FCR HUD / FCR GUI / 刚从 FCR 打开的全屏 GPS）。机载雷达 HUD 只读。 */
    public static boolean isGpsOperator(ServerPlayer player, BlockPos fcrPos) {
        if (player == null || fcrPos == null) return false;
        if (fcrPos.equals(FCR_PLAYERS.get(player.getUUID()))) return true;
        if (player.containerMenu instanceof AirborneFcrMenu m && fcrPos.equals(m.getBlockPos())) {
            noteGpsOperator(player.getUUID(), fcrPos);
            return true;
        }
        return fcrPos.equals(GPS_OPERATORS.get(player.getUUID()));
    }

    public boolean isPaired() {
        return pairedRadarPos != null;
    }

    @Nullable
    public BlockPos getPairedRadarPos() {
        return pairedRadarPos;
    }

    @Nullable
    public BlockPos getLinkedLaserPod() {
        return linkedLaserPod;
    }

    public boolean isEoOccupiedByWso() {
        return eoOccupiedByWso;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AirborneFcrBlockEntity e) {
        if (level.isClientSide || !(level instanceof ServerLevel sl)) return;
        if (!e.powered) {
            if (!e.idleHalted) {
                e.idleHalted = true;
                AirborneCrewBus.forgetFcr(pos);
            }
            RadioNetIndex.remove(sl, pos);
            if (!e.isUserPowerOff() && SensorIdlePower.isGuiOrWatch(sl, pos)) {
                SensorIdlePower.wake(sl, pos);
            }
            return;
        }
        e.idleHalted = false;
        if (SensorIdlePower.tickIdle(sl, pos, e, SensorIdlePower.fcrHudOrUse(sl, pos))) {
            return;
        }
        e.tickCounter++;
        long sid = ScanContext.ownShipId(sl, pos);
        if (sid != 0L) AirborneCrewBus.touchFcr(sl, sid, pos);
        if (e.tickCounter == 1 || e.tickCounter % 20 == 0) {
            RadioStationPublish.fromFcr(sl, e);
        }
        if (!SensorTickGate.shouldRun(level, pos)) return;
        e.refreshPair(sl);
        if (e.tickCounter % 20 == 0) e.cleanupHeadTrack(sl);
        if (e.tickCounter % 20 == 0) e.refreshLinkedLaserPod(sl);
        e.pollEoIntoBus(sl);
        if (e.tickCounter % 10 == 0) e.refreshArmSources(sl);
        try {
            e.tickMissions(sl);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.error("[radaraddon] airborne_fcr tickMissions at {}", pos, t);
        }
        if (e.tickCounter % 8 == 0) {
            try {
                e.refreshCcrp(sl);
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.error("[radaraddon] airborne_fcr refreshCcrp at {}", pos, t);
            }
        }
        if (e.tickCounter % 10 == 0) e.syncToClients(sl);
    }

    private void refreshPair(ServerLevel sl) {
        long sid = ScanContext.ownShipId(sl, worldPosition);
        BlockPos rp = AirborneCrewBus.radarOf(sid);
        if (rp != null) {
            BlockEntity be = sl.getBlockEntity(rp);
            pairedRadarPos = be instanceof AirborneRadarBlockEntity ? rp.immutable() : null;
        } else {
            pairedRadarPos = null;
        }
    }

    @Nullable
    public AirborneRadarBlockEntity pairedRadar(ServerLevel sl) {
        if (pairedRadarPos == null) return null;
        BlockEntity be = sl.getBlockEntity(pairedRadarPos);
        return be instanceof AirborneRadarBlockEntity radar ? radar : null;
    }

    public void setPowered(boolean p) {
        setPowered(p, false);
    }

    public void setPowered(boolean p, boolean fromUser) {
        if (fromUser) this.userPowerOff = !p;
        this.powered = p;
        if (!p) {
            idleHalted = true;
            AirborneCrewBus.forgetFcr(worldPosition);
        } else {
            idleHalted = false;
        }
        syncPoweredState();
        setChanged();
        if (level instanceof ServerLevel sl) syncToClients(sl);
    }

    public boolean isUserPowerOff() {
        return userPowerOff;
    }

    private void syncPoweredState() {
        if (level == null) return;
        BlockState st = getBlockState();
        if (st.hasProperty(BlockStateProperties.POWERED)
                && st.getValue(BlockStateProperties.POWERED) != this.powered) {
            level.setBlock(worldPosition, st.setValue(BlockStateProperties.POWERED, this.powered), Block.UPDATE_ALL);
        }
    }

    public void setHeadTrackEnabled(boolean v, UUID playerUUID) {
        if (this.headTrackEnabled == v) return;
        this.headTrackEnabled = v;
        if (v) {
            FCR_PLAYERS.entrySet().removeIf(e -> e.getValue().equals(this.worldPosition));
            FCR_PLAYERS.put(playerUUID, this.worldPosition);
            noteGpsOperator(playerUUID, this.worldPosition);
        } else {
            FCR_PLAYERS.remove(playerUUID);
        }
        setChanged();
        if (this.level instanceof ServerLevel sl) syncToClients(sl);
    }

    private void cleanupHeadTrack(ServerLevel sl) {
        GPS_OPERATORS.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(this.worldPosition)) return false;
            var player = sl.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.level() != sl) return true;
            return !ShipBlockAccess.isPlayerNear(player, sl, this.worldPosition, NetworkGuards.DEFAULT_BLOCK_RANGE);
        });
        if (!headTrackEnabled) return;
        FCR_PLAYERS.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(this.worldPosition)) return false;
            var player = sl.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.level() != sl) return true;
            return !ShipBlockAccess.isPlayerNear(player, sl, this.worldPosition, NetworkGuards.DEFAULT_BLOCK_RANGE);
        });
        boolean still = FCR_PLAYERS.values().stream().anyMatch(p -> p.equals(this.worldPosition));
        if (!still && headTrackEnabled) {
            headTrackEnabled = false;
            setChanged();
            syncToClients(sl);
        }
    }

    private void refreshLinkedLaserPod(ServerLevel sl) {
        var shipScan = ShipSensorScan.scan(sl, worldPosition);
        linkedLaserPod = shipScan.laserPod != null ? shipScan.laserPod.immutable() : null;
    }


    private void pollEoIntoBus(ServerLevel sl) {
        eoOccupiedByWso = false;
        if (linkedLaserPod == null) return;
        BlockEntity be = sl.getBlockEntity(linkedLaserPod);
        if (!(be instanceof LaserTargetingPodBlockEntity pod)) {
            linkedLaserPod = null;
            return;
        }
        UUID user = pod.getUser();
        if (user != null && worldPosition.equals(FCR_PLAYERS.get(user))) {
            eoOccupiedByWso = true;
            // Optical tracking and laser task are independent; cue transfer is explicit.

        }
    }

    public void designateFromEo(ServerLevel sl, long shipId, @Nullable Vec3 worldPoint) {
        if (shipId != 0L) {
            wsoDesignatedId = shipId;
            setGpsPoint(null, shipId);
            AirborneRadarBlockEntity radar = pairedRadar(sl);
            if (radar != null) radar.offerWsoCue(shipId);
        }
        if (worldPoint != null) {
            setGpsPoint(worldPoint, 0L);
        }
        setChanged();
    }

    public void designateFromLook(ServerLevel sl, Player player, long shipId) {
        long id = shipId;
        if (id == 0L && player != null) {
            id = pickLookShip(sl, player);
        }
        cueBoostUntil = sl.getGameTime() + 80L;
        if (id == 0L) {
            setChanged();
            syncToClients(sl);
            if (player instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.literal("§eWSO 准星提示驾驶员"), true);
            }
            return;
        }
        wsoDesignatedId = id;
        setGpsPoint(null, id);
        AirborneRadarBlockEntity radar = pairedRadar(sl);
        if (radar != null) radar.offerWsoCue(id);
        setChanged();
        syncToClients(sl);
        if (player instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.literal("§eWSO 反喊 #" + id), true);
        }
    }

    private long pickLookShip(ServerLevel sl, Player player) {
        Vec3 eye = player.getEyePosition(1.0f);
        Vec3 look = player.getLookAngle();
        long own = ScanContext.ownShipId(sl, worldPosition);
        long[] ownIds = com.yourname.radaraddon.radar.OwnAirframe.members(sl, own);
        long best = 0L;
        double bestScore = Double.MAX_VALUE;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(sl, eye, 500, Double.NEGATIVE_INFINITY)) {
            if (ship.id() == own || com.yourname.radaraddon.sensor.AirframeGraph.contains(ownIds, ship.id())) continue;
            Vec3 to = ship.pos().subtract(eye);
            double dist = to.length();
            if (dist < 3 || dist > 500) continue;
            double cos = look.dot(to.scale(1.0 / dist));
            if (cos < 0.9781) continue;
            double score = dist * (2.0 - cos);
            if (score < bestScore) {
                bestScore = score;
                best = ship.id();
            }
        }
        return best;
    }

    public boolean handoffToPilot(ServerLevel sl) {
        if (wsoDesignatedId == 0L) return false;
        AirborneRadarBlockEntity radar = pairedRadar(sl);
        if (radar == null) return false;
        return radar.acceptWsoHandoff(wsoDesignatedId, sl);
    }

    public void clearDesignation(ServerLevel sl) {
        wsoDesignatedId = 0L;
        setChanged();
        syncToClients(sl);
    }

    public void clearGps() {
        hasGps = false;
        gpsShipId = 0L;
        gpsAim = Vec3.ZERO;
        lastCcrp = BombReleaseResult.empty();
        setChanged();
    }

    public void setGpsPoint(@Nullable Vec3 point, long shipId) {
        if (shipId != 0L) {
            gpsShipId = shipId;
            hasGps = true;
            if (point != null) {
                gpsAim = point;
            } else if (level instanceof ServerLevel sl) {
                Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
                Vec3 pos = ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
                if (pos == null) {
                    VsShipCache.update(sl);
                    var cached = VsShipCache.get(sl, shipId);
                    if (cached.isPresent()) pos = cached.get().pos();
                }
                if (pos != null) gpsAim = pos;
            }
        } else if (point != null) {
            gpsAim = point;
            gpsShipId = 0L;
            hasGps = true;
            wsoDesignatedId = 0L;
        }
        setChanged();
    }

    public void cycleArm(int dir) {
        if (armSources.isEmpty()) {
            selectedArm = 0;
            return;
        }
        selectedArm = Math.floorMod(selectedArm + (dir >= 0 ? 1 : -1), armSources.size());
        setChanged();
    }

    public boolean markSelectedArmOnPilot(ServerLevel sl) {
        if (armSources.isEmpty()) return false;
        if (selectedArm < 0 || selectedArm >= armSources.size()) selectedArm = 0;
        AirborneFcrArmSnap src = armSources.get(selectedArm);
        AirborneRadarBlockEntity radar = pairedRadar(sl);
        if (radar == null) return false;
        long tid = wsoDesignatedId;
        if (tid == 0L) tid = radar.getPrimaryLockedShipId();
        if (tid == 0L) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, src.pos());
            if (ship != null) tid = VS2ReflectionHelper.getShipId(ship);
        }
        if (tid == 0L) return false;
        radar.bindRadarSourceEmitter(tid, src.pos());
        radar.forceSync();
        return true;
    }

    private void refreshArmSources(ServerLevel sl) {
        armSources.clear();
        Vec3 origin = VsShipCache.getRadarWorldPos(sl, worldPosition);
        long own = ScanContext.ownShipId(sl, worldPosition);
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        float ownHdg = 0f;
        if (ownShip != null) {
            double yaw = VS2ReflectionHelper.getShipYawRadians(ownShip);
            if (!Double.isNaN(yaw)) ownHdg = wrap360((float) Math.toDegrees(yaw) + 180f);
        }
        long[] ownIds = com.yourname.radaraddon.radar.OwnAirframe.members(sl, own);
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e.shipId() == own || com.yourname.radaraddon.sensor.AirframeGraph.contains(ownIds, e.shipId())) continue;
            Vec3 wp = RadiatingEmitterIndex.worldPos(sl, e.rf());
            double dist = wp.distanceTo(origin);
            if (dist < 8 || dist > 8000) continue;
            double dx = wp.x - origin.x;
            double dz = wp.z - origin.z;
            float brg = wrap360((float) Math.toDegrees(Math.atan2(-dx, dz)) + 180f);
            float rel = wrap180(brg - ownHdg);
            byte kind = switch (e.kind()) {
                case SEARCH, JAMMER -> 0;
                case TRACKING -> 1;
                case AIRBORNE -> 2;
            };
            armSources.add(new AirborneFcrArmSnap(e.pos().immutable(), kind, rel, (float) dist));
            if (armSources.size() >= 8) break;
        }
        if (selectedArm >= armSources.size()) selectedArm = 0;
    }

    private BombReleaseOwnState captureOwn(ServerLevel sl) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        Vec3 ownPos = VsShipCache.getRadarWorldPos(sl, worldPosition);
        Vec3 ownVel = ship != null ? VS2ReflectionHelper.getShipVelocity(ship) : Vec3.ZERO;
        float hdg = 0f;
        if (ship != null) {
            double yaw = VS2ReflectionHelper.getShipYawRadians(ship);
            if (!Double.isNaN(yaw)) hdg = wrap360((float) Math.toDegrees(yaw) + 180f);
        }
        return BombReleaseSolver.captureOwn(ship, ownPos, ownVel, hdg);
    }

    private void tickMissions(ServerLevel sl) {
        lastOwn = captureOwn(sl);
        pgBoard.tick(sl, this, lastOwn);
    }

    private void refreshCcrp(ServerLevel sl) {
        Vec3 tgt = resolveAim(sl);
        Vec3 tgtVel = Vec3.ZERO;
        if (tgt == null) {
            lastCcrp = BombReleaseResult.empty();
            return;
        }
        long aimShip = gpsShipId;
        AirbornePgMission live = pgBoard.primaryLive();
        AirbornePgMission.Leg next = live != null ? live.nextPlanned() : null;
        if (next != null) {
            tgt = next.aim;
            aimShip = next.shipId;
        }
        if (aimShip != 0L) {
            var opt = VsShipCache.get(sl, aimShip);
            if (opt.isPresent()) tgtVel = opt.get().vel();
        } else if (wsoDesignatedId != 0L) {
            var opt = VsShipCache.get(sl, wsoDesignatedId);
            if (opt.isPresent()) tgtVel = opt.get().vel();
        }
        BombReleaseOwnState own = lastOwn != null ? lastOwn : captureOwn(sl);
        lastCcrp = BombReleaseSolver.solve(own, tgt, tgtVel);
        if (live != null && live.status == AirbornePgMission.ACTIVE && next != null) {
            boolean ring = next.inRing;
            boolean missile = LaserPodRackScan.isAgmKind(next.kind)
                    || LaserPodRackScan.isOpticalMitlKind(next.kind)
                    || LaserPodRackScan.isArmKind(next.kind)
                    || LaserPodRackScan.isRocketKind(next.kind);
            String prefix = String.format("PG#%d %s %d/%d %s| ",
                    live.id, live.autoDrop ? "AUTO" : "SEMI",
                    live.releasedCount(), live.legs.size(),
                    ring ? (missile ? "LCH " : "REL ") : "");
            float tRel = ring ? 0f : Math.max(0f, next.etaSec);
            float altShow = pgBoard.ownAlt > 1f ? pgBoard.ownAlt : lastCcrp.altNow();
            lastCcrp = new BombReleaseResult(
                    altShow,
                    lastCcrp.desiredHdg(),
                    lastCcrp.pitchLo(),
                    lastCcrp.pitchHi(),
                    tRel,
                    ring,
                    prefix + lastCcrp.cue(),
                    lastCcrp.hdgErr(),
                    lastCcrp.altErr(),
                    lastCcrp.altNow(),
                    lastCcrp.rangeHoriz());
        }
    }

    @Nullable
    public Vec3 resolveAim(ServerLevel sl) {
        AirbornePgMission live = pgBoard.primaryLive();
        if (live != null) {
            AirbornePgMission.Leg next = live.nextPlanned();
            if (next != null) {
                if (next.shipId != 0L) {
                    var opt = VsShipCache.get(sl, next.shipId);
                    if (opt.isPresent()) return opt.get().pos();
                }
                if (next.aim.lengthSqr() > 1) return next.aim;
            }
        }
        if (hasGps && gpsShipId == 0L && gpsAim.lengthSqr() > 1) return gpsAim;
        long sid = gpsShipId != 0L ? gpsShipId : wsoDesignatedId;
        if (sid != 0L) {
            var opt = VsShipCache.get(sl, sid);
            if (opt.isPresent()) return opt.get().pos();
        }
        AirborneRadarBlockEntity radar = pairedRadar(sl);
        if (radar != null && radar.getPrimaryLockedShipId() != 0L) {
            var opt = VsShipCache.get(sl, radar.getPrimaryLockedShipId());
            if (opt.isPresent()) return opt.get().pos();
        }
        return hasGps ? gpsAim : null;
    }

    public long fireTargetId(ServerLevel sl) {
        AirborneRadarBlockEntity radar = pairedRadar(sl);
        if (radar != null) {
            long id = radar.getPrimaryLockedShipId();
            if (id != 0L) return id;
        }
        if (gpsShipId != 0L) return gpsShipId;
        return wsoDesignatedId;
    }

    public boolean tryEnterLaserPod(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return false;
        refreshLinkedLaserPod(sl);
        if (linkedLaserPod == null) {
            player.displayClientMessage(Component.literal("§e本机没有光电吊舱"), true);
            return false;
        }
        BlockEntity be = sl.getBlockEntity(linkedLaserPod);
        if (!(be instanceof LaserTargetingPodBlockEntity pod)) {
            linkedLaserPod = null;
            player.displayClientMessage(Component.literal("§e吊舱无效"), true);
            return false;
        }
        if (pod.getUser() != null && !pod.getUser().equals(player.getUUID())) {
            player.displayClientMessage(Component.literal("§c吊舱占用"), true);
            return false;
        }
        if (!pod.setUser(player.getUUID())) return false;
        var state = sl.getBlockState(linkedLaserPod);
        var facing = state.getValue(com.yourname.radaraddon.block.LaserTargetingPodBlock.FACING);
        RadarAddonNetwork.sendToClient(player,
                new com.yourname.radaraddon.network.EnterLaserPodPacket(
                        linkedLaserPod, facing.getStepX(), facing.getStepZ(),
                        pod.getZoom(), pod.getYawOffset(), pod.getPitchOffset(),
                        pod.getLockedShipId(), pod.isLasing()));
        return true;
    }

    public void handleSketch(AirborneSketchActionPacket pkt) {
        boolean changed = switch (pkt.op) {
            case AirborneSketchBoard.OP_UNDO -> sketchBoard.undo();
            case AirborneSketchBoard.OP_CLEAR -> sketchBoard.clear();
            default -> sketchBoard.add(new AirborneSketchBoard.Mark(
                    pkt.type, pkt.color, pkt.x0, pkt.z0, pkt.x1, pkt.z1));
        };
        if (!changed) return;
        setChanged();
        if (level instanceof ServerLevel sl) {
            sendToHudCrew(sl, AirborneSketchSyncPacket.from(worldPosition, sketchBoard));
        }
    }

    public void forceSync() {
        if (level instanceof ServerLevel sl) syncToClients(sl);
    }

    public void syncToPlayer(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        refreshLinkedLaserPod(sl);
        if (player.containerMenu instanceof AirborneFcrMenu menu && worldPosition.equals(menu.getBlockPos())) {
            if (!powered && !userPowerOff) SensorIdlePower.wake(sl, worldPosition);
            var ship = ShipSensorScan.scan(sl, worldPosition);
            if (ship.airborne != null) SensorIdlePower.wake(sl, ship.airborne);
        }
        noteGpsOperator(player.getUUID(), worldPosition);
        RadarAddonNetwork.sendToClient(player, buildFcrPacket(sl));
        RadarAddonNetwork.sendToClient(player, buildCrewPacket(sl));
        RadarAddonNetwork.sendToClient(player, AirborneMissionSyncPacket.from(worldPosition, pgBoard));
        RadarAddonNetwork.sendToClient(player, AirborneSketchSyncPacket.from(worldPosition, sketchBoard));
        RadarAddonNetwork.sendToClient(player, buildEsmPacket(sl));
    }

    private void syncToClients(ServerLevel sl) {
        int fp = powered ? 1 : 0;
        fp = 31 * fp + (pairedRadarPos != null ? pairedRadarPos.hashCode() : 0);
        fp = 31 * fp + Long.hashCode(wsoDesignatedId);
        fp = 31 * fp + (headTrackEnabled ? 1 : 0);
        fp = 31 * fp + (linkedLaserPod != null ? 1 : 0);
        fp = 31 * fp + armSources.size();
        fp = 31 * fp + (lastCcrp.inBasket() ? 1 : 0);
        fp = 31 * fp + Float.floatToIntBits(lastCcrp.tRelSec());
        fp = 31 * fp + pgBoard.fingerprint();
        fp = 31 * fp + sketchBoard.fingerprint();
        fp = 31 * fp + ordnanceProfile();
        fp = 31 * fp + (hasGps ? 1 : 0);
        fp = 31 * fp + Long.hashCode(Double.doubleToLongBits(gpsAim.x));
        fp = 31 * fp + RadiatingEmitterIndex.all(sl).size();
        boolean missionDirty = pgBoard.shouldSync(tickCounter);
        if (fp == lastSyncFp && tickCounter % 40 != 0 && !missionDirty) return;
        lastSyncFp = fp;
        RadarAddonNetwork.sendToNearbyPlayers(sl, worldPosition, buildFcrPacket(sl));
        // 机组快照客户端只存一份：发给视距内所有人会把旁边飞机的 HUD 覆盖成这架的（串台）
        sendToHudCrew(sl, buildCrewPacket(sl));
        var esm = buildEsmPacket(sl);
        RadarAddonNetwork.sendToNearbyPlayers(sl, worldPosition, esm);
        if (pairedRadarPos != null) {
            RadarAddonNetwork.sendToNearbyPlayers(sl, pairedRadarPos, esm);
        }
        if (missionDirty || tickCounter % 20 == 0) {
            sendToHudCrew(sl, AirborneMissionSyncPacket.from(worldPosition, pgBoard));
            sendToHudCrew(sl, AirborneSketchSyncPacket.from(worldPosition, sketchBoard));
        }
    }

    /** 投弹圈/任务/示意笔迹只推给本舰已开机载 FCR 或机载雷达 HUD 的玩家，以及正在看这块 FCR GUI 的人。 */
    private <T> void sendToHudCrew(ServerLevel sl, T packet) {
        java.util.HashSet<java.util.UUID> sent = new java.util.HashSet<>();
        for (var e : FCR_PLAYERS.entrySet()) {
            if (!worldPosition.equals(e.getValue())) continue;
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (p == null || p.level() != sl) continue;
            if (!ShipBlockAccess.isPlayerNear(p, sl, worldPosition, NetworkGuards.DEFAULT_BLOCK_RANGE)) continue;
            RadarAddonNetwork.sendToClient(p, packet);
            sent.add(p.getUUID());
        }
        if (pairedRadarPos != null) {
            for (var e : AirborneRadarBlockEntity.HEADTRACK_PLAYERS.entrySet()) {
                if (!pairedRadarPos.equals(e.getValue()) || sent.contains(e.getKey())) continue;
                ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
                if (p == null || p.level() != sl) continue;
                if (!ShipBlockAccess.isPlayerNear(p, sl, pairedRadarPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) continue;
                RadarAddonNetwork.sendToClient(p, packet);
                sent.add(p.getUUID());
            }
        }
        for (ServerPlayer p : sl.players()) {
            if (sent.contains(p.getUUID())) continue;
            if (p.containerMenu instanceof AirborneFcrMenu m && worldPosition.equals(m.getBlockPos())) {
                RadarAddonNetwork.sendToClient(p, packet);
            } else if (pairedRadarPos != null
                    && p.containerMenu instanceof com.yourname.radaraddon.menu.AirborneRadarMenu rm
                    && pairedRadarPos.equals(rm.getBlockPos())) {
                RadarAddonNetwork.sendToClient(p, packet);
            }
        }
    }

    private AirborneFcrDataPacket buildFcrPacket(ServerLevel sl) {
        AirborneRadarBlockEntity radar = pairedRadar(sl);
        List<AirborneRadarTarget> targets;
        if (radar != null) {
            targets = radar.getSearchResults();
            targets.sort((a, b) -> Boolean.compare(b.iffFriend(), a.iffFriend()));
        } else {
            targets = List.of();
        }
        List<Long> cues = radar != null ? radar.getCandidates() : List.of();
        long lock = radar != null ? radar.getPrimaryLockedShipId() : 0L;
        List<AirbornePylonSnap> pylons = AirbornePylonSnap.fromScan(
                sl, LaserPodRackScan.scan(sl, worldPosition, AirbornePylonSnap.MAX));
        return new AirborneFcrDataPacket(
                worldPosition, powered, headTrackEnabled, radar != null,
                linkedLaserPod != null, eoOccupiedByWso, lock, wsoDesignatedId, gpsShipId, hasGps, gpsAim,
                targets, cues, pylons, new ArrayList<>(armSources), selectedArm,
                lastCcrp.desiredAlt(), lastCcrp.desiredHdg(), lastCcrp.pitchLo(), lastCcrp.pitchHi(),
                lastCcrp.tRelSec(), lastCcrp.inBasket(), lastCcrp.cue(),
                com.yourname.radaraddon.ew.EwPodIndex.snapAt(sl, worldPosition));
    }

    private com.yourname.radaraddon.network.AirborneEsmPlotPacket buildEsmPacket(ServerLevel sl) {
        boolean has = com.yourname.radaraddon.airborne.AirborneEsmPlots.hasPoweredEsm(sl, worldPosition);
        java.util.List<AirborneEsmPlotSnap> plots = has
                ? com.yourname.radaraddon.airborne.AirborneEsmPlots.collect(sl, worldPosition)
                : java.util.List.of();
        return new com.yourname.radaraddon.network.AirborneEsmPlotPacket(worldPosition, has, plots);
    }

    private CrewBusSyncPacket buildCrewPacket(ServerLevel sl) {
        AirborneRadarBlockEntity radar = pairedRadar(sl);
        long lock = radar != null ? radar.getPrimaryLockedShipId() : 0L;
        Vec3 cuePos = Vec3.ZERO;
        if (wsoDesignatedId != 0L) {
            var opt = VsShipCache.get(sl, wsoDesignatedId);
            if (opt.isPresent()) cuePos = opt.get().pos();
        }
        String shortCue = BombReleaseSolver.pilotShort(lastCcrp);
        float[] radarLook = lookOf(sl, AirborneRadarBlockEntity.HEADTRACK_PLAYERS, pairedRadarPos);
        float[] fcrLook = lookOf(sl, FCR_PLAYERS, worldPosition);
        short boost = 0;
        if (cueBoostUntil > sl.getGameTime()) {
            long left = cueBoostUntil - sl.getGameTime();
            boost = (short) Math.min(Short.MAX_VALUE, left);
        }
        return new CrewBusSyncPacket(
                worldPosition, pairedRadarPos, radar != null, lock, wsoDesignatedId, cuePos,
                eoOccupiedByWso, hasGps, gpsAim,
                lastCcrp.desiredAlt(), lastCcrp.desiredHdg(), lastCcrp.hdgErr(), lastCcrp.altErr(), lastCcrp.altNow(),
                lastCcrp.pitchLo(), lastCcrp.pitchHi(), lastCcrp.tRelSec(), lastCcrp.inBasket(), shortCue,
                radarLook != null, radarLook != null ? radarLook[0] : 0f, radarLook != null ? radarLook[1] : 0f,
                fcrLook != null, fcrLook != null ? fcrLook[0] : 0f, fcrLook != null ? fcrLook[1] : 0f,
                boost);
    }

    @Nullable
    private static float[] lookOf(ServerLevel sl, Map<UUID, BlockPos> map, @Nullable BlockPos pos) {
        if (sl == null || map == null || pos == null) return null;
        for (Map.Entry<UUID, BlockPos> e : map.entrySet()) {
            if (!pos.equals(e.getValue())) continue;
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (p == null || p.level() != sl) continue;
            return new float[]{p.getYRot(), p.getXRot()};
        }
        return null;
    }

    private static float wrap360(float a) {
        a %= 360f;
        if (a < 0) a += 360f;
        return a;
    }

    private static float wrap180(float a) {
        a %= 360f;
        if (a > 180f) a -= 360f;
        if (a < -180f) a += 360f;
        return a;
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(1.25, 1.4, 1.25).expandTowards(0, 0.8, 0);
    }

    @Override
    public void setRemoved() {
        FCR_PLAYERS.entrySet().removeIf(e -> e.getValue().equals(this.worldPosition));
        GPS_OPERATORS.entrySet().removeIf(e -> e.getValue().equals(this.worldPosition));
        AirborneCrewBus.forgetFcr(worldPosition);
        if (level != null) RadioNetIndex.remove(level, worldPosition);
        super.setRemoved();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.radaraddon.airborne_fcr");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
        if (p instanceof ServerPlayer sp) noteGpsOperator(sp.getUUID(), worldPosition);
        return new AirborneFcrMenu(id, worldPosition);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag t) {
        super.saveAdditional(t);
        t.putBoolean("powered", powered);
        t.putBoolean("user_power_off", userPowerOff);
        t.putBoolean("head_track", headTrackEnabled);
        t.putLong("wso_cue", wsoDesignatedId);
        t.putBoolean("has_gps", hasGps);
        t.putLong("gps_ship", gpsShipId);
        t.putDouble("gps_x", gpsAim.x);
        t.putDouble("gps_y", gpsAim.y);
        t.putDouble("gps_z", gpsAim.z);
        t.putByte("ord_pf", ordnanceProfile());
        t.putString("RadioCallsign", getRadioCallsign());
        t.putInt("RadioIff", radioIff);
        pgBoard.save(t);
        sketchBoard.save(t);
    }

    @Override
    public void load(CompoundTag t) {
        super.load(t);
        powered = t.contains("powered") ? t.getBoolean("powered") : true;
        if (t.contains("user_power_off")) userPowerOff = t.getBoolean("user_power_off");
        if (t.contains("head_track")) headTrackEnabled = t.getBoolean("head_track");
        wsoDesignatedId = t.getLong("wso_cue");
        hasGps = t.getBoolean("has_gps");
        gpsShipId = t.getLong("gps_ship");
        gpsAim = new Vec3(t.getDouble("gps_x"), t.getDouble("gps_y"), t.getDouble("gps_z"));
        if (t.contains("ord_pf")) {
            ordnanceProfile = com.yourname.radaraddon.ordnance.OrdinanceFirePlan.airborneClamp(t.getByte("ord_pf"));
        }
        radioCallsign = t.getString("RadioCallsign");
        if (radioCallsign == null) radioCallsign = "";
        radioIff = IffRegistry.clamp(t.getInt("RadioIff"));
        pgBoard.load(t);
        sketchBoard.load(t);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        syncPoweredState();
        if (level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            RadioStationPublish.fromFcr(sl, this);
        }
    }
}
