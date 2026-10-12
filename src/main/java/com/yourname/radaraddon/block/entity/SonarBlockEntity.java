package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.AcousticExposure;
import com.yourname.radaraddon.AcousticExposureRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.display.SensorFeedWatchRegistry;
import com.yourname.radaraddon.menu.SonarMenu;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SonarDataPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 声纳：主动/被动探测；GUI 小锁定写入 {@link RadarRegistry}，供制导炮弹与巡航导弹制导。
 * 不与火控雷达数据链联动。
 */
public class SonarBlockEntity extends BlockEntity implements MenuProvider {

    public static final double ACTIVE_RANGE = 1500.0;
    public static final double PASSIVE_RANGE = 750.0;
    public static final double HYDROPHONE_HALF_ANGLE = 12.0;
    /** 地形回波射线数（潜渊症式墙体轮廓） */
    public static final int TERRAIN_RAYS = 64;
    /** 地形探测距离（短于舰船距离，保证性能） */
    public static final double TERRAIN_RANGE = 400.0;
    /** 脉冲起始半径 / 每圈外扩步进（米）——步进加大，约 2.5s 扫满 */
    public static final float TERRAIN_PING_START = 4.0f;
    public static final float TERRAIN_STEP = 8.0f;
    /** 每 tick 采满一圈方位，再外扩（船动时才跟得上） */
    private static final int TERRAIN_RAYS_PER_TICK = 64;
    /** 高度窗步进 */
    private static final int TERRAIN_Y_STEP = 2;
    /** 切片上下半窗（格） */
    private static final int TERRAIN_SLICE_HALF = 8;
    /** 相对海平面最大下探深度 */
    public static final int TERRAIN_MAX_DEPTH = 96;
    /** 滚轮每格升降量 */
    public static final int TERRAIN_SCROLL_STEP = 2;
    /** 仅推给观众的地形同步间隔 */
    private static final int TERRAIN_SYNC_INTERVAL = 2;
    /** 水中玩家可听到声纳环境音的距离 */
    public static final double AMBIENT_HEAR_RANGE = 128.0;
    /** 与素材长度对齐，避免叠播（约 32s） */
    private static final int SOUND_INTERVAL_TICKS = 640;
    private static final ResourceLocation SONAR_PING_ID =
            new ResourceLocation(RadarAddonMod.MOD_ID, "sonar_ping");
    private static final int SCAN_INTERVAL = 10;
    private static final int LOCK_MISS_MAX = 16;

    public enum Mode { ACTIVE, PASSIVE }

    /** 潜望镜标定写入的视觉接触（非真实舰船） */
    public static final long PERISCOPE_CUE_ID = -900001L;

    private boolean powered = false;
    private Mode mode = Mode.PASSIVE;
    private float hydrophoneYaw = 0f;
    private final List<SonarContact> contacts = new ArrayList<>();
    /** 潜望镜火控/光学标定残留 */
    private Vec3 periscopeCueHit = null;
    private int periscopeCueTicks = 0;
    /**
     * 地形命中世界坐标（XZ）。NaN = 无回波。
     * 存世界点而非「采样时距离」，船移动后按当前声纳原点重投影，岸线不断裂。
     */
    private final float[] terrainHitX = new float[TERRAIN_RAYS];
    private final float[] terrainHitZ = new float[TERRAIN_RAYS];
    /** 当前地形脉冲外扩半径（圆心→圈外） */
    private float terrainPingR = TERRAIN_PING_START;
    /** 当前半径上的方位游标（分 tick 扫完一圈再外扩） */
    private int terrainRayCursor = 0;
    /**
     * 地形切片世界 Y（水平探测面）。不超过海平面；NaN 表示尚未初始化。
     */
    private float terrainSliceY = Float.NaN;
    /** 主锁定（单目标，类似机载 STT） */
    private long lockedShipId = 0L;
    private int lockMiss = 0;
    private int tickCounter = 0;
    /** 主动脉冲音冷却；进入主动时置 0 立刻播 */
    private int soundCooldown = 0;
    /** 已收到脉冲包、客户端可能仍在播长流的玩家 */
    private final Set<UUID> ambientListeners = new HashSet<>();
    private long myShipId = 0L;

    public SonarBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.SONAR_ENTITY.get(), pos, state);
        clearTerrainHits();
    }

    public boolean isPowered() { return powered; }
    public Mode getMode() { return mode; }
    public float getHydrophoneYaw() { return hydrophoneYaw; }
    public List<SonarContact> getContacts() { return new ArrayList<>(contacts); }
    /** 相对当前声纳原点的地形距离（无命中为 -1）。 */
    public float[] getTerrainDist() {
        float[] out = new float[TERRAIN_RAYS];
        java.util.Arrays.fill(out, -1f);
        if (!(level instanceof ServerLevel sl)) return out;
        Vec3 o = VsShipCache.getBlockWorldPos(sl, worldPosition);
        fillTerrainRelative(o, out, null, null);
        return out;
    }
    public float getTerrainPingR() { return terrainPingR; }
    public float getTerrainSliceY() { return terrainSliceY; }
    public long getLockedShipId() { return lockedShipId; }
    public boolean isLocked() { return lockedShipId != 0; }
    public double getRange() { return mode == Mode.ACTIVE ? ACTIVE_RANGE : PASSIVE_RANGE; }

    /**
     * 潜望镜标定：写入一条高亮被动接触，约 10 秒后淡出。
     */
    public void injectPeriscopeCue(Vec3 worldHit) {
        if (worldHit == null) return;
        this.periscopeCueHit = worldHit;
        this.periscopeCueTicks = 200;
        setChanged();
        if (level instanceof ServerLevel sl) {
            Vec3 sonarPos = VsShipCache.getBlockWorldPos(sl, worldPosition);
            SonarContact cue = buildPeriscopeCue(sonarPos);
            if (cue != null) {
                contacts.removeIf(c -> c.shipId() == PERISCOPE_CUE_ID);
                contacts.add(cue);
            }
            syncToNearby(sl);
        }
    }

    private SonarContact buildPeriscopeCue(Vec3 sonarPos) {
        if (periscopeCueHit == null) return null;
        double dist = sonarPos.distanceTo(periscopeCueHit);
        float bearing = (float) Math.toDegrees(Math.atan2(
                periscopeCueHit.z - sonarPos.z, periscopeCueHit.x - sonarPos.x));
        boolean inBeam = Math.abs(normalizeAngle(bearing - hydrophoneYaw)) <= HYDROPHONE_HALF_ANGLE;
        return new SonarContact(PERISCOPE_CUE_ID,
                periscopeCueHit.x, periscopeCueHit.y, periscopeCueHit.z,
                dist, bearing, 1f, 0.95f, inBeam);
    }

    public void setPowered(boolean powered) {
        if (this.powered == powered) {
            // 仍同步一次，避免客户端卡在旧缓存
            if (level instanceof ServerLevel sl) syncToNearby(sl);
            return;
        }
        boolean was = this.powered;
        this.powered = powered;
        if (!powered) {
            unlockInternal();
            contacts.clear();
            resetTerrainPing(true);
            soundCooldown = 0;
            if (level instanceof ServerLevel sl) {
                if (myShipId != 0) AcousticExposureRegistry.clear(sl, myShipId);
                stopAmbientForNearby(sl); // 立刻掐掉客户端正在播的 32s 流
            }
        } else if (level instanceof ServerLevel sl) {
            publishOwnExposure(sl);
            if (!was && mode == Mode.ACTIVE) {
                resetTerrainPing(true);
                soundCooldown = 0;
                playAmbientToNearbyWaterPlayers(sl);
                soundCooldown = SOUND_INTERVAL_TICKS;
            }
        }
        setChanged();
        // 开机也必须立刻同步；否则 GUI 每帧从旧缓存把电源拉回 OFF
        if (level instanceof ServerLevel sl) {
            syncToNearby(sl);
        }
    }

    public void setMode(Mode mode) {
        Mode prev = this.mode;
        this.mode = mode == null ? Mode.PASSIVE : mode;
        setChanged();
        if (!(level instanceof ServerLevel sl)) return;
        if (powered) publishOwnExposure(sl);
        if (this.mode == Mode.PASSIVE) {
            // 切被动：必须停掉已下发、客户端仍在播的长流媒体
            soundCooldown = 0;
            resetTerrainPing(true);
            stopAmbientForNearby(sl);
        } else if (powered && prev != Mode.ACTIVE) {
            // 被动→主动：立刻播，不要等 tickCounter % 640；地形从圆心重新外扩
            resetTerrainPing(true);
            soundCooldown = 0;
            playAmbientToNearbyWaterPlayers(sl);
            soundCooldown = SOUND_INTERVAL_TICKS;
        }
        syncToNearby(sl);
    }

    public void setHydrophoneYaw(float yaw) {
        this.hydrophoneYaw = normalizeAngle(yaw);
        setChanged();
        if (level instanceof ServerLevel sl) syncToNearby(sl);
    }

    /**
     * 主动地形切片高度（世界 Y）。强制 ≤ 海平面，且不低于海平面 - {@link #TERRAIN_MAX_DEPTH}。
     * 变更后清空回波并重新外扩。
     */
    public void setTerrainSliceY(float y) {
        if (!(level instanceof ServerLevel sl)) {
            terrainSliceY = y;
            return;
        }
        Vec3 origin = VsShipCache.getBlockWorldPos(sl, worldPosition);
        int sea = RadarSeaMask.seaLevel(sl, origin);
        float next = net.minecraft.util.Mth.clamp(y, sea - TERRAIN_MAX_DEPTH, sea);
        if (!Float.isNaN(terrainSliceY) && Math.abs(next - terrainSliceY) < 0.05f) return;
        terrainSliceY = next;
        resetTerrainPing(true);
        setChanged();
        syncToNearby(sl);
    }

    public void nudgeTerrainSliceY(int deltaBlocks) {
        if (!(level instanceof ServerLevel sl)) return;
        Vec3 origin = VsShipCache.getBlockWorldPos(sl, worldPosition);
        ensureTerrainSliceY(sl, origin);
        setTerrainSliceY(terrainSliceY + deltaBlocks);
    }

    private void ensureTerrainSliceY(ServerLevel level, Vec3 origin) {
        int sea = RadarSeaMask.seaLevel(level, origin);
        if (Float.isNaN(terrainSliceY)) {
            terrainSliceY = (float) Math.min(origin.y, sea);
        }
        terrainSliceY = net.minecraft.util.Mth.clamp(terrainSliceY, sea - TERRAIN_MAX_DEPTH, sea);
    }

    /** 锁定接触目标（供制导）；已锁同一目标则解锁 */
    public void lockOrToggle(long shipId) {
        if (shipId <= 0 || !powered) return;
        if (lockedShipId == shipId) {
            unlock();
            return;
        }
        boolean found = false;
        for (SonarContact c : contacts) {
            if (c.shipId() == shipId) { found = true; break; }
        }
        if (!found) return;
        lockedShipId = shipId;
        lockMiss = 0;
        if (level instanceof ServerLevel sl) {
            RadarRegistry.registerTracking(sl, worldPosition, shipId);
            syncToNearby(sl);
        }
        setChanged();
    }

    public void unlock() {
        unlockInternal();
        if (level instanceof ServerLevel sl) syncToNearby(sl);
        setChanged();
    }

    private void unlockInternal() {
        lockedShipId = 0L;
        lockMiss = 0;
        if (level instanceof ServerLevel sl) {
            RadarRegistry.unregisterTracking(sl, worldPosition);
        }
    }

    public static void tick(Level level, BlockPos pos, BlockState state, SonarBlockEntity be) {
        if (level.isClientSide || !(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (!be.powered) {
            if (be.tickCounter == 0) return;
            be.tickCounter = 0;
            be.silenceListenersIfNeeded(sl);
            return;
        }
        boolean inUse = SensorIdlePower.isGuiOrWatch(sl, pos) || be.hasTerrainViewers(sl);
        if (SensorIdlePower.tickIdle(sl, pos, be, inUse)) return;
        if (!SensorTickGate.shouldRun(level, pos) && !be.hasTerrainViewers(sl)) return;
        be.tickCounter++;

        // 出水/离远/被动：立刻停掉客户端还在播的长流（每 2 tick 检查）
        if (be.tickCounter % 2 == 0) {
            be.silenceListenersIfNeeded(sl);
        }

        if (be.mode == Mode.ACTIVE) {
            if (be.soundCooldown <= 0) {
                be.playAmbientToNearbyWaterPlayers(sl);
                be.soundCooldown = SOUND_INTERVAL_TICKS;
            } else {
                be.soundCooldown--;
            }
            // 没人看时不扫地形、不狂发数据包（和关机一样轻；重新开看再继续外扩）
            if (be.hasTerrainViewers(sl)) {
                be.tickTerrainPing(sl);
                if (be.tickCounter % TERRAIN_SYNC_INTERVAL == 0) {
                    be.syncViewersOnly(sl);
                }
            }
        } else {
            be.soundCooldown = 0;
        }

        if (be.tickCounter % SCAN_INTERVAL != 0) return;
        be.performScan(sl);
        be.syncToNearby(sl);
    }

    /** GUI 打开或墙屏正在看 → 才跑地形脉冲。 */
    private boolean hasTerrainViewers(ServerLevel level) {
        if (SensorFeedWatchRegistry.hasWatchers(level, worldPosition)) return true;
        for (ServerPlayer p : level.players()) {
            if (p.level() != level) continue;
            if (p.containerMenu instanceof SonarMenu menu && worldPosition.equals(menu.getBlockPos())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 停下客户端仍在播放的声纳流（素材约 32s，切被动/关机前必须 stop，否则会继续响完）。
     */
    private void stopAmbientForNearby(ServerLevel level) {
        Vec3 origin = VsShipCache.getBlockWorldPos(level, worldPosition);
        double rangeSq = (AMBIENT_HEAR_RANGE * 1.75) * (AMBIENT_HEAR_RANGE * 1.75);
        ClientboundStopSoundPacket stop = new ClientboundStopSoundPacket(SONAR_PING_ID, SoundSource.AMBIENT);
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive()) continue;
            if (player.distanceToSqr(origin) > rangeSq) continue;
            player.connection.send(stop);
        }
        ambientListeners.clear();
    }

    /**
     * 已开播后若玩家出水、离远、或本机非主动，立刻停音。
     */
    private void silenceListenersIfNeeded(ServerLevel level) {
        if (ambientListeners.isEmpty()) return;
        Vec3 origin = VsShipCache.getBlockWorldPos(level, worldPosition);
        double rangeSq = (AMBIENT_HEAR_RANGE * 1.25) * (AMBIENT_HEAR_RANGE * 1.25);
        ClientboundStopSoundPacket stop = new ClientboundStopSoundPacket(SONAR_PING_ID, SoundSource.AMBIENT);
        boolean allow = powered && mode == Mode.ACTIVE;
        Iterator<UUID> it = ambientListeners.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player == null || !player.isAlive()) {
                it.remove();
                continue;
            }
            boolean inWater = player.isInWater() || player.isUnderWater();
            boolean inRange = player.distanceToSqr(origin) <= rangeSq;
            // 出水必须停：主动脉冲是水下听音，甲板上不应继续播完 32s 长流
            if (!allow || !inWater || !inRange) {
                player.connection.send(stop);
                it.remove();
            }
        }
    }

    /**
     * 仅主动模式：附近且在水中的玩家听到脉冲（声源在声纳世界坐标）。
     * <p>
     * 注意：MC 客户端听距约 {@code volume * 16} 格。
     */
    private void playAmbientToNearbyWaterPlayers(ServerLevel level) {
        if (mode != Mode.ACTIVE || !powered) return;
        Vec3 origin = VsShipCache.getBlockWorldPos(level, worldPosition);
        double rangeSq = AMBIENT_HEAR_RANGE * AMBIENT_HEAR_RANGE;
        float volume = (float) (AMBIENT_HEAR_RANGE / 16.0);
        float pitch = 1.0f;
        Holder<net.minecraft.sounds.SoundEvent> holder = ModSounds.SONAR_PING.getHolder()
                .orElseGet(() -> Holder.direct(ModSounds.SONAR_PING.get()));
        long seed = level.getRandom().nextLong();
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive()) continue;
            if (!player.isInWater() && !player.isUnderWater()) continue;
            if (player.distanceToSqr(origin) > rangeSq) continue;
            double dist = Math.sqrt(player.distanceToSqr(origin));
            float vol = volume * (float) Math.max(0.35, 1.0 - dist / (AMBIENT_HEAR_RANGE * 1.15));
            player.connection.send(new ClientboundSoundPacket(
                    holder,
                    SoundSource.AMBIENT,
                    origin.x, origin.y, origin.z,
                    vol, pitch, seed));
            ambientListeners.add(player.getUUID());
        }
    }

    private void performScan(ServerLevel level) {
        // 必须用声纳方块真实世界坐标，不能用舰体重心（大船重心常在水面以上，会滤光全部目标）
        Vec3 sonarPos = VsShipCache.getBlockWorldPos(level, worldPosition);
        Object own = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
        myShipId = own != null ? VS2ReflectionHelper.getShipId(own) : 0L;
        if (myShipId <= 0) {
            myShipId = resolveOwnShipIdByAabb(level, sonarPos);
            if (own == null && myShipId > 0) {
                for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
                    if (VS2ReflectionHelper.getShipId(ship) == myShipId) {
                        own = ship;
                        break;
                    }
                }
            }
        }

        if (myShipId > 0) {
            publishOwnExposure(level);
        }

        double range = getRange();
        List<SonarContact> next = new ArrayList<>();

        if (VS2ReflectionHelper.isVS2Present()) {
            // 粗筛走缓存；船体最短距 / 入水带仍需反射船对象（Dedicated 安全路径）
            for (VsShipCache.CachedShip cached : VsShipCache.queryAround(level, sonarPos, range + 80.0, Double.NEGATIVE_INFINITY)) {
                long id = cached.id();
                if (id <= 0) continue;
                Object ship = VS2ReflectionHelper.getShipById(level, id);
                if (ship == null) continue;
                if (isOwnShip(own, myShipId, ship, id, sonarPos)) continue;
                Vec3 p = cached.pos();
                // 用船体最低点判定是否入水/近海面；重心常在甲板上方会被误杀
                if (!shipInSonarBand(level, ship, p)) continue;
                // 大船用船体最短距，避免「重心还在距外、舰体已贴脸」被丢掉
                double dist = VS2ReflectionHelper.distanceToShipHull(sonarPos, ship);
                if (dist > range) continue;

                float bearing = (float) Math.toDegrees(Math.atan2(p.z - sonarPos.z, p.x - sonarPos.x));
                boolean inBeam = Math.abs(normalizeAngle(bearing - hydrophoneYaw)) <= HYDROPHONE_HALF_ANGLE;

                AcousticExposure exp = AcousticExposureRegistry.getEntry(level, id);
                float exposure = exp != null ? exp.exposure() : AcousticExposureRegistry.DEFAULT_EXPOSURE;
                boolean targetActive = exp != null && exp.active();
                float sizeMetric = targetActive
                        ? (exp.sizeMetric() > 0.1f ? exp.sizeMetric() : shipSizeMetric(ship))
                        : 0f;

                float snr = computeBrightness(dist, range, exposure, targetActive, sizeMetric, mode, inBeam);
                if (mode == Mode.PASSIVE && !inBeam && snr < 0.18f) continue;

                next.add(new SonarContact(id, p.x, p.y, p.z, dist, bearing, exposure, snr, inBeam));
            }
        }

        for (com.yourname.radaraddon.torpedo.TorpedoWakeSnap snap :
                com.yourname.radaraddon.torpedo.TorpedoAcousticIndex.near(level, sonarPos, range)) {
            Vec3 tp = new Vec3(snap.x, snap.y, snap.z);
            double tDist = sonarPos.distanceTo(tp);
            if (tDist > range || tDist < 1.0) continue;
            float bearing = (float) Math.toDegrees(Math.atan2(tp.z - sonarPos.z, tp.x - sonarPos.x));
            boolean inBeam = Math.abs(normalizeAngle(bearing - hydrophoneYaw)) <= HYDROPHONE_HALF_ANGLE;
            float snr = mode == Mode.ACTIVE
                    ? (float) net.minecraft.util.Mth.clamp(0.62 - tDist / range * 0.28, 0.24, 0.78)
                    : (inBeam ? 0.38f : 0.11f);
            if (mode == Mode.PASSIVE && !inBeam && snr < 0.18f) continue;
            next.add(new SonarContact(
                    com.yourname.radaraddon.torpedo.TorpedoAcousticIndex.contactId(snap.entityId),
                    tp.x, tp.y, tp.z, tDist, bearing, 0.45f, snr, inBeam));
        }

        contacts.clear();
        contacts.addAll(next);

        if (periscopeCueTicks > 0 && periscopeCueHit != null) {
            periscopeCueTicks--;
            SonarContact cue = buildPeriscopeCue(sonarPos);
            if (cue != null) contacts.add(cue);
            if (periscopeCueTicks <= 0) {
                periscopeCueHit = null;
            }
        }

        if (lockedShipId != 0) {
            boolean visible = false;
            for (SonarContact c : contacts) {
                if (c.shipId() == lockedShipId) { visible = true; break; }
            }
            if (visible) {
                lockMiss = 0;
                RadarRegistry.registerTracking(level, worldPosition, lockedShipId);
            } else {
                lockMiss++;
                if (lockMiss >= LOCK_MISS_MAX) {
                    unlockInternal();
                }
            }
        }

        setChanged();
    }

    /**
     * 潜渊症式地形回波：由圆心向外扩展；命中记世界坐标，发包时按当前船位重投影。
     */
    private void clearTerrainHits() {
        java.util.Arrays.fill(terrainHitX, Float.NaN);
        java.util.Arrays.fill(terrainHitZ, Float.NaN);
    }

    private void resetTerrainPing(boolean clearHits) {
        terrainPingR = TERRAIN_PING_START;
        terrainRayCursor = 0;
        if (clearHits) clearTerrainHits();
    }

    private boolean hasTerrainHit(int i) {
        return !Float.isNaN(terrainHitX[i]) && !Float.isNaN(terrainHitZ[i]);
    }

    private void tickTerrainPing(ServerLevel level) {
        if (mode != Mode.ACTIVE || !powered) {
            resetTerrainPing(true);
            return;
        }
        Vec3 origin = VsShipCache.getBlockWorldPos(level, worldPosition);
        ensureTerrainSliceY(level, origin);
        double maxR = Math.min(TERRAIN_RANGE, getRange());
        if (terrainPingR >= maxR) {
            resetTerrainPing(true);
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int n = 0; n < TERRAIN_RAYS_PER_TICK; n++) {
            int i = terrainRayCursor;
            if (!hasTerrainHit(i)) {
                sampleTerrainRay(level, origin, terrainPingR, i, cursor);
            }
            terrainRayCursor++;
            if (terrainRayCursor >= TERRAIN_RAYS) {
                terrainRayCursor = 0;
                terrainPingR += TERRAIN_STEP;
                if (terrainPingR >= maxR) {
                    return;
                }
            }
        }
    }

    /** 在 terrainSliceY 附近水平采高度窗；命中写入世界 XZ。chunk 未加载则跳过。 */
    private void sampleTerrainRay(ServerLevel level, Vec3 o, float r, int rayIndex,
                                  BlockPos.MutableBlockPos cursor) {
        double ang = (rayIndex / (double) TERRAIN_RAYS) * Math.PI * 2.0;
        double x = o.x + Math.cos(ang) * r;
        double z = o.z + Math.sin(ang) * r;
        int bx = net.minecraft.util.Mth.floor(x);
        int bz = net.minecraft.util.Mth.floor(z);
        var chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        if (chunk == null) return;
        int yProbe = net.minecraft.util.Mth.floor(terrainSliceY);
        int sea = RadarSeaMask.seaLevelAt(level, x, z);
        for (int yo = -TERRAIN_SLICE_HALF; yo <= TERRAIN_SLICE_HALF; yo += TERRAIN_Y_STEP) {
            int y = yProbe + yo;
            // 不超过海平面：海面以上不采（水下声纳切片）
            if (y > sea) continue;
            cursor.set(bx, y, bz);
            BlockState st = chunk.getBlockState(cursor);
            if (st.isAir()) continue;
            if (!st.getFluidState().isEmpty()) continue;
            if (st.blocksMotion()) {
                terrainHitX[rayIndex] = bx + 0.5f;
                terrainHitZ[rayIndex] = bz + 0.5f;
                return;
            }
        }
    }

    /** 把世界命中投影到当前声纳原点：dx/dz；可选填 dist（无命中 -1）。 */
    private void fillTerrainRelative(Vec3 origin, @Nullable float[] distOut,
                                     @Nullable float[] dxOut, @Nullable float[] dzOut) {
        double ox = origin.x;
        double oz = origin.z;
        for (int i = 0; i < TERRAIN_RAYS; i++) {
            if (!hasTerrainHit(i)) {
                if (distOut != null) distOut[i] = -1f;
                if (dxOut != null) dxOut[i] = 0f;
                if (dzOut != null) dzOut[i] = 0f;
                continue;
            }
            float dx = (float) (terrainHitX[i] - ox);
            float dz = (float) (terrainHitZ[i] - oz);
            if (dxOut != null) dxOut[i] = dx;
            if (dzOut != null) dzOut[i] = dz;
            if (distOut != null) {
                float d = (float) Math.sqrt(dx * dx + dz * dz);
                distOut[i] = d > 0.01f ? d : -1f;
            }
        }
    }

    /**
     * 目标是否在声纳高度带：船体与「海平面 + 近面余量」有交叠即可。
     * 用 minY（吃水），不要用重心 Y——大船重心常在甲板上方会被误杀。
     * 若 AABB 像船坞坐标（绝对值极大）则回退重心。
     */
    private static boolean shipInSonarBand(ServerLevel level, Object ship, Vec3 center) {
        double maxBand = RadarSeaMask.seaLevel(level, center) + RadarSeaMask.SONAR_SURFACE_SLACK;
        AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
        if (aabb != null && Math.abs(aabb.minY) < 1.0e5 && Math.abs(aabb.maxY) < 1.0e5) {
            // 舰体任何部分 ≤ 近海面带上限 → 可探（含全潜 / 半潜 / 水面）
            return aabb.minY <= maxBand;
        }
        return center != null && center.y <= maxBand;
    }

    /** 立刻广播本舰声学暴露（切模式/开机不等下次 scan） */
    private void publishOwnExposure(ServerLevel level) {
        if (!powered) return;
        try {
            Vec3 sonarPos = VsShipCache.getBlockWorldPos(level, worldPosition);
            Object own = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
            long sid = own != null ? VS2ReflectionHelper.getShipId(own) : myShipId;
            if (sid <= 0) {
                sid = resolveOwnShipIdByAabb(level, sonarPos);
                if (own == null && sid > 0) {
                    for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
                        if (VS2ReflectionHelper.getShipId(ship) == sid) {
                            own = ship;
                            break;
                        }
                    }
                }
            }
            if (sid <= 0) return;
            myShipId = sid;
            if (mode == Mode.ACTIVE) {
                AcousticExposureRegistry.set(level, sid, 0.95f, true, shipSizeMetric(own));
            } else {
                AcousticExposureRegistry.set(level, sid, 0.16f, false, 0f);
            }
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[sonar] acoustic exposure publish failed at {}", worldPosition, t);
        }
    }

    /**
     * 连续亮度曲线（非分档）：
     * <ul>
     *   <li>距离：平滑衰减（近亮远暗）</li>
     *   <li>暴露度：目标声纳模式写入的 loudness</li>
     *   <li>AABB：仅当目标开主动声纳时接入，体型越大越亮</li>
     * </ul>
     */
    private static float computeBrightness(double dist, double range, float exposure,
                                           boolean targetActive, float sizeMetric,
                                           Mode mode, boolean inBeam) {
        double r = Math.max(1.0, range);
        double dNorm = Math.max(0.0, Math.min(1.5, dist / r));
        // 距离曲线：近处缓降、远处加快掉——(1-d)^1.35，再乘 soft 1/(1+(d/0.55)^2)
        float distCurve = (float) Math.pow(Math.max(0.0, 1.0 - dNorm), 1.35);
        float soft = (float) (1.0 / (1.0 + Math.pow(dNorm / 0.55, 2.0)));
        float rangeFactor = distCurve * (0.35f + 0.65f * soft);

        float loud = Math.max(0f, Math.min(1f, exposure));

        // AABB 仅主动目标：特征尺寸约 8~60，映射连续增益
        float aabbGain = 1f;
        if (targetActive && sizeMetric > 0.1f) {
            float s = (float) Math.max(0.0, Math.min(1.0, (sizeMetric - 6.0) / 40.0));
            // 约 1.0（小艇）→ 1.85（大舰）
            aabbGain = 1.0f + 0.85f * s;
        }

        float bright = rangeFactor * (0.12f + 0.88f * loud) * aabbGain;

        if (mode == Mode.PASSIVE) {
            if (inBeam) {
                bright *= targetActive ? 1.15f : 0.95f;
                // 波束内保证可辨认（设计：水听器对准即能看到接触）
                bright = Math.max(bright, 0.22f);
            } else {
                // 波束外：主动源仍能漏进来，安静船几乎看不见
                bright *= targetActive ? 0.55f : 0.12f;
            }
        } else {
            // 主动搜索回波：距离主导，暴露略加权；距内确定性有接触（可淡但不可无）
            bright = rangeFactor * (0.55f + 0.45f * loud);
            if (targetActive) bright *= aabbGain * 0.85f + 0.15f;
            bright = Math.max(bright, rangeFactor * 0.28f);
        }

        return Math.max(0f, Math.min(1f, bright));
    }

    /** 船体特征尺寸：∛体积，主动暴露写入用 */
    private static float shipSizeMetric(Object ship) {
        if (ship == null) return 12f;
        AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
        if (aabb == null) return 12f;
        double v = Math.max(1.0, aabb.getXsize() * aabb.getYsize() * aabb.getZsize());
        return (float) Math.cbrt(v);
    }

    /** 本舰：同引用 / 同 ID / 声纳落在船体 AABB 内 */
    private static boolean isOwnShip(Object ownShip, long myShipId, Object ship, long id, Vec3 sonarPos) {
        if (ownShip != null && ship == ownShip) return true;
        if (myShipId > 0 && id == myShipId) return true;
        AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
        return aabb != null && aabb.inflate(3.0).contains(sonarPos);
    }

    private static long resolveOwnShipIdByAabb(ServerLevel level, Vec3 sonarPos) {
        if (!VS2ReflectionHelper.isVS2Present()) return 0L;
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
            if (aabb != null && aabb.inflate(3.0).contains(sonarPos)) {
                long id = VS2ReflectionHelper.getShipId(ship);
                return id > 0 ? id : 0L;
            }
        }
        return 0L;
    }

    public void syncToNearby(ServerLevel level) {
        SonarDataPacket pkt = buildPacket(level);
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, pkt);
        SensorFeedWatchRegistry.forEachWatcher(level, worldPosition, this::syncToPlayer);
    }

    /** 地形外扩专用：只推 GUI/墙屏观众，避免 TRACKING_CHUNK 每几 tick 刷爆。 */
    private void syncViewersOnly(ServerLevel level) {
        SonarDataPacket pkt = buildPacket(level);
        for (ServerPlayer p : level.players()) {
            if (p.level() != level) continue;
            if (p.containerMenu instanceof SonarMenu menu && worldPosition.equals(menu.getBlockPos())) {
                RadarAddonNetwork.sendToClient(p, pkt);
            }
        }
        SensorFeedWatchRegistry.forEachWatcher(level, worldPosition, p ->
                RadarAddonNetwork.sendToClient(p, pkt));
    }

    public void syncToPlayer(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        RadarAddonNetwork.sendToClient(player, buildPacket(sl));
    }

    private SonarDataPacket buildPacket(ServerLevel level) {
        Vec3 origin = VsShipCache.getBlockWorldPos(level, worldPosition);
        float[] dx = new float[TERRAIN_RAYS];
        float[] dz = new float[TERRAIN_RAYS];
        fillTerrainRelative(origin, null, dx, dz);
        return new SonarDataPacket(
                worldPosition, powered, mode, hydrophoneYaw,
                (float) getRange(),
                new ArrayList<>(contacts),
                lockedShipId,
                myShipId,
                origin.x, origin.y, origin.z,
                RadarSeaMask.seaLevel(level, origin),
                dx, dz,
                terrainPingR,
                Float.isNaN(terrainSliceY) ? (float) origin.y : terrainSliceY);
    }

    private static float normalizeAngle(float a) {
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        return a;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.radaraddon.sonar");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new SonarMenu(id, inv, worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered);
        tag.putString("mode", mode.name());
        tag.putFloat("hydroYaw", hydrophoneYaw);
        tag.putLong("locked", lockedShipId);
        if (!Float.isNaN(terrainSliceY)) tag.putFloat("terrainSliceY", terrainSliceY);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        powered = tag.getBoolean("powered");
        try {
            mode = Mode.valueOf(tag.getString("mode"));
        } catch (Exception e) {
            mode = Mode.PASSIVE;
        }
        hydrophoneYaw = tag.getFloat("hydroYaw");
        lockedShipId = tag.contains("locked") ? tag.getLong("locked") : 0L;
        terrainSliceY = tag.contains("terrainSliceY") ? tag.getFloat("terrainSliceY") : Float.NaN;
    }
}
