package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** 机枪站和重机炮站共用。重机炮由方块类型区分。冷却按世界时间，不靠方块实体自己 tick。 */
public class RcwsStationBlockEntity extends BlockEntity {

    /** 负值朝上。机枪保持仰 85°、俯 60°。重机炮不用这组。 */
    public static final float PITCH_MIN = -85.0F;
    public static final float PITCH_MAX = 60.0F;
    /** 重机炮：仰 60°、俯 60°。 */
    public static final float HEAVY_PITCH_MIN = -60.0F;
    public static final float HEAVY_PITCH_MAX = 60.0F;
    /** 机炮吊舱：仰角 30°，俯角可以打到正下方。 */
    public static final float POD_PITCH_MIN = -30.0F;
    public static final float POD_PITCH_MAX = 90.0F;
    private static final int MG_INTERVAL = 2;
    private static final int CANNON_INTERVAL = 10;
    private static final int HEAT_INTERVAL = 40;
    private static final double MG_RANGE = 80.0;
    private static final double CANNON_RANGE = 110.0;
    private static final double AIM_RANGE = 256.0;
    public static final int HEAT_CAP = 8;
    /** 一箱机炮弹药。 */
    public static final int CANNON_BOX = 100;
    /** 同一弹药箱给机枪时装 250 发。 */
    public static final int MG_BOX = 250;

    private float yaw;
    private float pitch = 8.0F;
    private long nextGun;
    private long nextHeat;
    private long lockShip;
    private boolean lockLocal;
    private double lockLx;
    private double lockLy;
    private double lockLz;
    private boolean lasing;
    private boolean prox;
    private int gunAmmo;
    private int heatAmmo;
    private int iffCode;
    private double laserX;
    private double laserY;
    private double laserZ;
    private boolean aimed;
    private boolean laserListed;
    /** 方块包节流。船坞坐标不再向全图广播。 */
    /** Not Long.MIN_VALUE: {@code now - MIN_VALUE} overflows negative and the throttle never opened. */
    private long lastNetSync = -100L;
    private boolean syncPending, broadcastPending;
    private double lockVx;
    private double lockVy;
    private double lockVz;
    private double lastLockX;
    private double lastLockY;
    private double lastLockZ;
    private boolean lockPrev;
    /** Server-owned aim (R2). Transient: not saved, not synced. */
    private final RcwsAimState aimState = new RcwsAimState();
    private final RcwsCrewServo crewServo=new RcwsCrewServo();
    boolean claimCrewAimTick(long tick) { return crewServo.claim(tick); }
    void resetCrewAim() { crewServo.reset();aimState.lockChanged(); }
    public Vec3 crewLockPoint(ServerLevel level) { return lockWorldPoint(level); }
    /** Client only: the last server angles seen in a block sync (the screen previews over yaw/pitch). */
    private float netYaw;
    private float netPitch;
    private int netSeq;
    /** GP-1 belt position (AP / HE alternate). Transient: a reload or restart starts on AP. */
    private int belt;
    /** Client only: the station's own ship velocity at the muzzle, blocks/tick, from the update tag (Ovx..). */
    private double ownVx;
    private double ownVy;
    private double ownVz;

    public RcwsStationBlockEntity(BlockPos pos, BlockState state) {
        this(RadarAddonMod.RCWS_BE.get(), pos, state);
    }

    public RcwsStationBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                   BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** 重机炮和机炮吊舱同一套机炮炮弹。吊舱不装导弹。机枪不是。 */
    public boolean heavy() {
        net.minecraft.world.level.block.Block block = getBlockState().getBlock();
        return block instanceof HeavyRcwsBlock || block instanceof CannonTurretBlock;
    }

    public boolean pod() {
        return getBlockState().getBlock() instanceof CannonTurretBlock;
    }

    public float pitchFloor() {
        if (pod()) return POD_PITCH_MIN;
        if (heavy()) return HEAVY_PITCH_MIN;
        return PITCH_MIN;
    }

    public float pitchCeil() {
        if (pod()) return POD_PITCH_MAX;
        if (heavy()) return HEAVY_PITCH_MAX;
        return PITCH_MAX;
    }

    public int iffCode() {
        return iffCode;
    }

    public void setIff(int code) {
        iffCode = com.yourname.radaraddon.IffRegistry.clamp(code);
        setChanged();
        sync();
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public long lockShip() {
        return lockShip;
    }

    /**
     * GV-15: drops a ship lock without casting a ray (the ground AI after its missile's flight, or a lock a player left behind before the AI
     * lays the gun: a lock makes {@code steer} ignore the commanded direction). Saved keys unchanged.
     */
    public void clearLock() {
        if (lockShip == 0L && !lockLocal) return;
        lockShip = 0L;
        lockLocal = false;
        aimState.lockChanged();
        setChanged();
        sync();
    }

    public boolean lasing() {
        return lasing;
    }

    public boolean prox() {
        return prox;
    }

    public int gunAmmo() {
        return gunAmmo;
    }

    public int heatAmmo() {
        return heatAmmo;
    }

    public boolean lockLocal() {
        return lockLocal;
    }

    public double lockLx() {
        return lockLx;
    }

    public double lockLy() {
        return lockLy;
    }

    public double lockLz() {
        return lockLz;
    }

    /** 空弹才能装。机炮最多 100，机枪最多 250。 */
    public boolean loadGun(int rounds) {
        if (rounds <= 0 || gunAmmo > 0) return false;
        gunAmmo = Math.min(heavy() ? CANNON_BOX : MG_BOX, rounds);
        setChanged();
        sync();
        return true;
    }

    public boolean loadHeat() {
        if (pod() || !heavy() || heatAmmo >= HEAT_CAP) return false;
        heatAmmo++;
        setChanged();
        sync();
        return true;
    }

    public void toggleProx() {
        if (!heavy()) return;
        prox = !prox;
        setChanged();
        sync();
    }

    public int heatLeft() {
        if (level == null) return 0;
        return (int) Math.max(0L, nextHeat - level.getGameTime());
    }

    public int gunLeft() {
        if (level == null) return 0;
        return (int) Math.max(0L, nextGun - level.getGameTime());
    }

    /** 客户端立刻转模型，不等方块同步。 */
    public void clientPreview(float nextYaw, float nextPitch) {
        if (level != null && !level.isClientSide) return;
        yaw = Mth.wrapDegrees(nextYaw);
        pitch = Mth.clamp(nextPitch, pitchFloor(), pitchCeil());
        aimed = true;
    }

    public void aim(float nextYaw, float nextPitch) {
        yaw = Mth.wrapDegrees(nextYaw);
        pitch = Mth.clamp(nextPitch, pitchFloor(), pitchCeil());
        aimed = true;
        setChanged();
        sync();
    }

    /**
     * Operator input in world terms ({@link RcwsAimSolver#look} angles of a world direction). The server turns
     * it into mount angles with its own pose of the station's ship; {@code slewing} false means the keys
     * were released and a stabiliser captures from here.
     */
    public void aimWorld(ServerLevel level, float worldYaw, float worldPitch, boolean slewing) {
        if (level == null || !Float.isFinite(worldYaw) || !Float.isFinite(worldPitch)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        RcwsBallistics.Vec3d dir = RcwsAimSolver.look(worldYaw, Mth.clamp(worldPitch, -90.0F, 90.0F));
        long now = level.getGameTime();
        if (slewing) aimState.slew(dir, now);
        else aimState.settle(dir, now);
        steer(level, now);
    }

    public void setStab(boolean on) {
        aimState.stab(on);
    }

    public boolean stab() {
        return aimState.stab();
    }

    /** Hand offset on top of a lock, in mount degrees (WASD while locked). */
    public void setLead(float leadYaw, float leadPitch) {
        aimState.lead(leadYaw, leadPitch);
    }

    /** Server, once per tick while a screen is open on this station: stabiliser and lock tracking. */
    void serviceAim() {
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        long now = sl.getGameTime();
        if (!aimState.firstTick(now)) return;
        steer(sl, now);
    }

    private void steer(ServerLevel level, long now) {
        ensureAimed();
        RcwsAimFrame frame = stationFrame(level);
        Vec3 eye = stationPoint(level, RcwsMountPose.optic(worldPosition, getBlockState(), yaw, pitch));
        Vec3 lock = heavy() && lockShip > 0L ? lockWorldPoint(level) : null;
        long own = ownShip(level);
        RcwsAimProbe probe = (from, dir) -> {
            Vec3 a = mc(from);
            Vec3 b = a.add(dir.x() * AIM_RANGE, dir.y() * AIM_RANGE, dir.z() * AIM_RANGE);
            WorldShipRayHit hit = WorldShipRayClip.clip(level, a, b, own);
            return hit == null || hit.miss() || hit.location() == null ? null : v(hit.location());
        };
        RcwsBallistics.Vec3d want = aimState.steer(now, v(eye), v(lock),
                RcwsAimSolver.worldLook(yaw, pitch, frame), probe);
        if (want == null) return;
        float[] next = lock != null
                ? RcwsAimSolver.mount(want, frame, yaw, pitchFloor(), pitchCeil(), aimState.leadYaw(), aimState.leadPitch())
                : RcwsAimSolver.mount(want, frame, yaw, pitchFloor(), pitchCeil(), 0.0F, 0.0F);
        if (next == null) return;
        if (Math.abs(Mth.wrapDegrees(next[0] - yaw)) < 1.0E-3F && Math.abs(next[1] - pitch) < 1.0E-3F) return;
        yaw = next[0];
        pitch = next[1];
        aimed = true;
        setChanged();
        sync();
    }

    /** The locked point in world coordinates now (the target ship's current pose), or null. */
    private Vec3 lockWorldPoint(ServerLevel level) {
        if (level == null || lockShip <= 0L) return null;
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, lockShip);
        if (ship == null) ship = VS2ReflectionHelper.getShipById(level, lockShip);
        if (ship == null) return null;
        Vec3 at = null;
        if (lockLocal) at = VS2ReflectionHelper.shipyardPosToWorld(ship, lockLx, lockLy, lockLz);
        if (at == null) at = VS2ReflectionHelper.getShipPos(ship);
        return at;
    }

    private static RcwsBallistics.Vec3d v(Vec3 p) {
        return p == null ? null : new RcwsBallistics.Vec3d(p.x, p.y, p.z);
    }

    private static Vec3 mc(RcwsBallistics.Vec3d p) {
        return p == null ? null : new Vec3(p.x(), p.y(), p.z());
    }

    /** Client: server angles from the latest block sync, and a counter that moves when one arrives. */
    public float netYaw() {
        return netYaw;
    }

    public float netPitch() {
        return netPitch;
    }

    public int netSeq() {
        return netSeq;
    }

    public void toggleLaser(ServerLevel level) {
        lasing = !lasing;
        if (lasing) refreshLaser(level);
        else dropGunLaser(level);
        setChanged();
        sync();
    }

    /** 重机炮照射。吊舱用自己的 ticker 调同一个发布。 */
    public static void tickHeavy(Level level, BlockPos pos, BlockState state, RcwsStationBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || be == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (!(state.getBlock() instanceof HeavyRcwsBlock)) return;
        be.sampleLockVel(sl);
        be.publishGunLaser(sl);
        be.flushSync();
    }

    public Vec3 lockVel() {
        return new Vec3(lockVx, lockVy, lockVz);
    }

    /** Client: own ship velocity at the muzzle (blocks/tick) the cannon round inherits; HUD lead uses it. */
    public Vec3 ownVel() {
        return new Vec3(ownVx, ownVy, ownVz);
    }

    /** Server: own ship velocity at the muzzle now, blocks/tick (zero on the ground). */
    Vec3 ownVelNow(ServerLevel level) {
        Object ship = stationShip(level);
        Vec3 at = ship == null ? null : stationMuzzle(level);
        return GunPodCbc.shipVelPerTick(ship, at);
    }

    void sampleLockVel(ServerLevel level) {
        if (level == null || lockShip <= 0L) {
            lockPrev = false;
            lockVx = lockVy = lockVz = 0.0;
            return;
        }
        Vec3 at = lockWorldPoint(level);
        if (at == null) {
            lockPrev = false;
            return;
        }
        if (lockPrev) {
            double mx = (at.x - lastLockX) * 20.0;
            double my = (at.y - lastLockY) * 20.0;
            double mz = (at.z - lastLockZ) * 20.0;
            lockVx = lockVx * 0.5 + mx * 0.5;
            lockVy = lockVy * 0.5 + my * 0.5;
            lockVz = lockVz * 0.5 + mz * 0.5;
        }
        lastLockX = at.x;
        lastLockY = at.y;
        lastLockZ = at.z;
        lockPrev = true;
    }

    /** 机炮吊舱和重机炮：GUN 照射，带本站 IFF，0 再读船上的码。不写 IffRegistry。 */
    public void publishGunLaser(ServerLevel sl) {
        if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (!heavy()) {
            dropGunLaser(sl);
            return;
        }
        if (!lasing) {
            dropGunLaser(sl);
            return;
        }
        Vec3 aim = laserSpot(sl);
        if (aim == null || Math.abs(aim.x) > 1.0E6 || Math.abs(aim.z) > 1.0E6) {
            dropGunLaser(sl);
            return;
        }
        long shipId = RcwsMountPose.ownShip(sl, getBlockPos());
        int code = iffCode > 0 ? iffCode : (shipId != 0L ? IffRegistry.get(sl, shipId) : 0);
        Vec3 op = stationPoint(sl, Vec3.atCenterOf(getBlockPos()));
        if (op == null) op = Vec3.atCenterOf(getBlockPos());
        LaserIlluminationIndex.putPod(sl, getBlockPos(), new LaserIlluminationSnap(
                LaserIlluminationSnap.GUN, 2, code, aim, op, null, getBlockPos(), shipId));
        laserListed = true;
    }

    public void dropGunLaser(ServerLevel sl) {
        if (!laserListed || sl == null) return;
        LaserIlluminationIndex.removePod(sl, getBlockPos());
        laserListed = false;
    }

    /**
     * F: the server's own sight, from the station's own ship. Centre ray first, then the gate rings
     * ({@link RcwsAimSolver#gate}); the first ship hit wins. A miss drops the lock.
     */
    public void lockAlongSight(ServerLevel level) {
        if (!heavy() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        Vec3 from = stationMuzzle(level);
        Vec3 dir = stationLook(level);
        if (from == null || dir == null) return;
        long own = ownShip(level);
        long before = lockShip;
        WorldShipRayHit hit = null;
        for (RcwsBallistics.Vec3d ray : RcwsAimSolver.gate(v(dir))) {
            Vec3 to = from.add(ray.x() * AIM_RANGE, ray.y() * AIM_RANGE, ray.z() * AIM_RANGE);
            WorldShipRayHit each = WorldShipRayClip.clip(level, from, to, own);
            if (each != null && each.kind() == WorldShipRayKind.SHIP && each.shipId() > 0L
                    && each.shipId() != own && each.location() != null) {
                hit = each;
                break;
            }
        }
        lockLocal = false;
        if (hit != null) {
            lockShip = hit.shipId();
            laserX = hit.location().x;
            laserY = hit.location().y;
            laserZ = hit.location().z;
            Object ship = VS2ReflectionHelper.getLoadedShipById(level, lockShip);
            if (ship == null) ship = VS2ReflectionHelper.getShipById(level, lockShip);
            Vec3 local = ship == null ? null
                    : VS2ReflectionHelper.worldPosToShipyard(ship, laserX, laserY, laserZ);
            if (local != null) {
                lockLocal = true;
                lockLx = local.x;
                lockLy = local.y;
                lockLz = local.z;
            }
        } else {
            lockShip = 0L;
        }
        if (lockShip != before || lockShip > 0L) aimState.lockChanged();
        setChanged();
        sync();
    }

    public RcwsStationKey roundSource() {
        var mount = com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(this);
        return mount == null ? new RcwsStationKey(null, getBlockPos().asLong())
                : new RcwsStationKey(mount.address().entityUuid(), mount.local().asLong());
    }

    public void fireGun(ServerLevel level, @Nullable ServerPlayer owner) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        long now = level.getGameTime();
        if (now < nextGun) return;
        boolean cannon = heavy();
        Vec3 from = stationMuzzle(level);
        Vec3 dir = stationLook(level);
        if (!shotLeaves(from, dir)) {
            if (owner != null) {
                owner.displayClientMessage(net.minecraft.network.chat.Component.literal("§e炮口还在船坞坐标，打不出去"), true);
            }
            nextGun = now + 10L;
            return;
        }
        long perfT0 = System.nanoTime();
        if (cannon) {
            if (gunAmmo <= 0) {
                if (owner != null) {
                    owner.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "§e机炮没有弹药，手持弹药箱右键武器站"), true);
                }
                nextGun = now + 10L;
                return;
            }
            // GP-1: a real CBC autocannon round (AP / HE belt), not a logical RcwsRoundService round.
            GunPodCbc.Result shot = GunPodCbc.fire(level, from, dir, belt, prox, ownShip(level), owner);
            if (shot != GunPodCbc.Result.FIRED) {
                if (owner != null) {
                    owner.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            shot == GunPodCbc.Result.BLOCKED ? "§e炮线被本机机体挡住" : "§e找不到 CBC 机炮弹"), true);
                }
                nextGun = now + 10L;
                return;
            }
            gunAmmo--;
            belt++;
        } else {
            if (!RcwsRoundService.canAccept(level)) {
                if (owner != null) {
                    owner.displayClientMessage(net.minecraft.network.chat.Component.literal("§e弹道饱和"), true);
                }
                nextGun = now + 10L;
                return;
            }
            if (gunAmmo <= 0) {
                if (owner != null) {
                    owner.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "§e机枪没有弹药，手持弹药箱右键武器站"), true);
                }
                nextGun = now + 10L;
                return;
            }
            gunAmmo--;
            if (!RcwsRoundService.launch(level, from, dir, true, false, ownShip(level),
                    owner == null ? null : owner.getUUID(), roundSource())) {
                gunAmmo++;
                if (owner != null) {
                    owner.displayClientMessage(net.minecraft.network.chat.Component.literal("§e弹道饱和"), true);
                }
                nextGun = now + 10L;
                return;
            }
        }
        if (owner != null) {
            Vec3 heard = from;
            boolean far = heard == null || owner.distanceToSqr(heard) > 1600.0
                    || Math.abs(heard.x) > 1.0E6 || Math.abs(heard.z) > 1.0E6;
            if (far) {
                owner.playNotifySound(cannon
                                ? com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.NEW_AUTOCANNON_FIRE.get()
                                : com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.NEW_MACHINEGUN_FIRE.get(),
                        net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
            }
        }
        nextGun = now + (cannon ? CANNON_INTERVAL : MG_INTERVAL);
        setChanged();
        sync();
        RcwsPerf.sample(cannon ? "server.cannonShot" : "server.mgShot", System.nanoTime() - perfT0,
                System.nanoTime(), RadarAddonMod.LOGGER::info);
    }

    public void fireHeat(ServerLevel level, @Nullable ServerPlayer owner) {
        if (pod() || !heavy() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        long now = level.getGameTime();
        if (now < nextHeat) return;
        if (heatAmmo <= 0) {
            if (owner != null) {
                owner.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "§e没有导弹，手持反坦克导弹右键武器站"), true);
            }
            nextHeat = now + 10L;
            return;
        }
        if (lasing) refreshLaser(level);
        Vec3 from = stationMuzzle(level);
        Vec3 dir = stationLook(level);
        if (!shotLeaves(from, dir)) {
            if (owner != null) {
                owner.displayClientMessage(net.minecraft.network.chat.Component.literal("§e炮口还在船坞坐标，打不出去"), true);
            }
            nextHeat = now + 10L;
            return;
        }
        if (!RcwsHeatGuide.launch(level, owner, from, dir, lockShip, lasing,
                laserX, laserY, laserZ, lockLocal, lockLx, lockLy, lockLz, worldPosition)) {
            nextHeat = now + 10L;
            return;
        }
        heatAmmo--;
        nextHeat = now + HEAT_INTERVAL;
        setChanged();
        sync();
    }

    private static boolean shotLeaves(Vec3 from, Vec3 dir) {
        return from != null && dir != null && dir.lengthSqr() > 1.0E-8
                && Math.abs(from.x) <= 8.0E6 && Math.abs(from.z) <= 8.0E6;
    }

    public Vec3 worldMuzzle() {ensureAimed();return worldPoint(muzzle());}
    public Vec3 worldMuzzle(float viewYaw,float viewPitch) {
        return worldPoint(RcwsMountPose.muzzle(worldPosition,getBlockState(),viewYaw,viewPitch));
    }
    public Vec3 worldOptic(float viewYaw,float viewPitch) {
        return worldPoint(RcwsMountPose.optic(worldPosition,getBlockState(),viewYaw,viewPitch));
    }
    public Vec3 worldPoint(Vec3 built) {
        var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(this);
        return mount!=null?mount.localPoint(built):RcwsMountPose.worldPoint(level,worldPosition,built);
    }
    public Vec3 worldLook() {ensureAimed();return worldLook(yaw,pitch);}
    public Vec3 worldLook(float viewYaw,float viewPitch) {
        var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(this);
        return mount!=null?mount.direction(RcwsMountPose.look(viewYaw,viewPitch)):RcwsMountPose.worldLook(level,worldPosition,viewYaw,viewPitch);
    }
    public Vec3 localDirection(Vec3 world) {
        var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(this);
        return mount!=null?mount.directionToBuilt(world):RcwsMountPose.localDir(level,worldPosition,world);
    }
    public long hostShipId() {
        var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(this);
        return mount!=null?mount.motherShipId():RcwsMountPose.ownShip(level,worldPosition);
    }

    /** 激光当前落点。照射中每次都会重打射线。 */
    public Vec3 laserSpot(ServerLevel level) {
        if (lasing) refreshLaser(level);
        return new Vec3(laserX, laserY, laserZ);
    }

    public Vec3 look() {
        ensureAimed();
        return RcwsMountPose.look(yaw, pitch);
    }

    public Vec3 muzzle() {
        ensureAimed();
        return RcwsMountPose.muzzle(worldPosition, getBlockState(), yaw, pitch);
    }

    private void refreshLaser(ServerLevel level) {
        Vec3 from = stationMuzzle(level);
        Vec3 dir = stationLook(level);
        if (from == null || dir == null || dir.lengthSqr() < 1.0E-8) return;
        WorldShipRayHit hit = WorldShipRayClip.clip(level, from, from.add(dir.scale(AIM_RANGE)), ownShip(level));
        if (hit == null || hit.location() == null) return;
        laserX = hit.location().x;
        laserY = hit.location().y;
        laserZ = hit.location().z;
    }

    /**
     * Fire, lock, laser and stabiliser all use these: the station's own ship (never the operator's), so a
     * station on ship B operated from ship A shoots where its own barrel points.
     */
    private Vec3 stationMuzzle(ServerLevel level) {
        return stationPoint(level, muzzle());
    }

    private Vec3 stationLook(ServerLevel level) {
        ensureAimed();
        return mc(RcwsAimSolver.worldLook(yaw, pitch, stationFrame(level)));
    }

    private Vec3 stationPoint(ServerLevel level, Vec3 shipyard) {
        if (shipyard == null) return null;
        return mc(RcwsAimSolver.worldPoint(v(shipyard), stationFrame(level)));
    }

    /** Ground stations get the identity frame; a ship station whose ship cannot be found stays in yard space. */
    RcwsAimFrame stationFrame(ServerLevel level) {
        var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(this);
        if(mount!=null)return new RcwsContraptionFrame(mount);
        Object ship = stationShip(level);
        RcwsAimFrame carrier = ship == null ? RcwsGroundFrame.INSTANCE : new RcwsShipFrame(ship);
        // PL-023 P1b: on an active turret the station turns with it first (identity otherwise)
        return RcwsTurretFrame.wrap(carrier, level, worldPosition);
    }

    private Object stationShip(ServerLevel level) {
        var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(this);
        if(mount!=null)return mount.motherShip();
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
        if (ship != null) return ship;
        long id = RcwsMountPose.ownShip(level, worldPosition);
        if (id == 0L) return null;
        ship = VS2ReflectionHelper.getLoadedShipById(level, id);
        if (ship != null) return ship;
        return VS2ReflectionHelper.getShipById(level, id);
    }

    private long ownShip(ServerLevel level) {
        return hostShipId();
    }

    private void ensureAimed() {
        if (aimed) return;
        Direction facing = getBlockState().hasProperty(MgRcwsBlock.FACING)
                ? getBlockState().getValue(MgRcwsBlock.FACING)
                : Direction.NORTH;
        if (facing == Direction.SOUTH) yaw = 0.0F;
        else if (facing == Direction.EAST) yaw = -90.0F;
        else if (facing == Direction.WEST) yaw = 90.0F;
        else yaw = 180.0F;
        aimed = true;
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl) dropGunLaser(sl);
        super.setRemoved();
    }

    /**
     * 只把弹药和朝向交给正在操作的人。船坞格的 sendBlockUpdated 会走全图广播，
     * 专服上把同一条连接里的机载雷达包挤掉。世界里的站最多四 tick 一次。
     */
    /** GV-19: players within this distance (m) of a ship-mounted station see it turn (the operator always does). */
    static final double WATCH_RANGE = 192.0;

    private void sync() {
        syncPending = true;
        broadcastPending = true;
        flushSync();
    }

    /**
     * Every server tick while an operator has the screen open: a throttled change is delayed, never dropped,
     * and a held lock streams its measured velocity (the lead circle) to the operator only.
     */
    void serviceSync() {
        if (lockShip > 0L) syncPending = true;
        flushSync();
    }

    private void flushSync() {
        if (!syncPending) return;
        if (com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.changed(this)) {syncPending=false;broadcastPending=false;return;}
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        long now = sl.getGameTime();
        if (now - lastNetSync < 4L) return;
        lastNetSync = now;
        syncPending = false;
        boolean broadcast = broadcastPending;
        broadcastPending = false;
        BlockPos at = getBlockPos();
        boolean yard = at != null && (Math.abs((double) at.getX()) > 1.0E6 || Math.abs((double) at.getZ()) > 1.0E6);
        if (!yard && broadcast) {
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        if (sl.getServer() == null) return;
        // GV-19 (user 11-05 "IFV的炮塔好像不会动"): a station on a ship turned by the ground AI has nobody at its screen — the yard cell is not
        // broadcast (see above), so no client ever saw it turn. Turns go to the players near the ship instead (the station's world point).
        Vec3 seen = yard && broadcast ? stationPoint(sl, Vec3.atCenterOf(at)) : null;
        for (ServerPlayer player : sl.getServer().getPlayerList().getPlayers()) {
            boolean operator = player.containerMenu instanceof RcwsStationMenu menu && at != null && at.equals(menu.pos());
            boolean watcher = seen != null && player.level() == sl && player.distanceToSqr(seen) <= WATCH_RANGE * WATCH_RANGE;
            if (!operator && !watcher) continue;
            Packet<ClientGamePacketListener> packet = getUpdatePacket();
            if (packet == null) continue;
            try {
                player.connection.send(packet);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        write(tag);
        tag.putDouble("Lvx", lockVx);
        tag.putDouble("Lvy", lockVy);
        tag.putDouble("Lvz", lockVz);
        if (heavy() && level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            Vec3 own = ownVelNow(sl);
            tag.putDouble("Ovx", own.x);
            tag.putDouble("Ovy", own.y);
            tag.putDouble("Ovz", own.z);
        }
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        write(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        yaw = tag.getFloat("Yaw");
        pitch = tag.getFloat("Pitch");
        nextGun = tag.getLong("NextGun");
        nextHeat = tag.getLong("NextHeat");
        lockShip = tag.getLong("Lock");
        prox = tag.getBoolean("Prox");
        gunAmmo = tag.getInt("GunAmmo");
        heatAmmo = tag.getInt("HeatAmmo");
        lockLocal = tag.getBoolean("LockLocal");
        lockLx = tag.getDouble("Llx");
        lockLy = tag.getDouble("Lly");
        lockLz = tag.getDouble("Llz");
        lasing = tag.getBoolean("Lase");
        iffCode = tag.getInt("Iff");
        pitch = Mth.clamp(pitch, pitchFloor(), pitchCeil());
        laserX = tag.getDouble("Lx");
        laserY = tag.getDouble("Ly");
        laserZ = tag.getDouble("Lz");
        aimed = tag.getBoolean("Aimed");
        if (tag.contains("Lvx")) {
            lockVx = tag.getDouble("Lvx");
            lockVy = tag.getDouble("Lvy");
            lockVz = tag.getDouble("Lvz");
        }
        if (tag.contains("Ovx")) {
            ownVx = tag.getDouble("Ovx");
            ownVy = tag.getDouble("Ovy");
            ownVz = tag.getDouble("Ovz");
        }
        netYaw = yaw;
        netPitch = pitch;
        netSeq++;
    }

    private void write(CompoundTag tag) {
        tag.putFloat("Yaw", yaw);
        tag.putFloat("Pitch", pitch);
        tag.putLong("NextGun", nextGun);
        tag.putLong("NextHeat", nextHeat);
        tag.putLong("Lock", lockShip);
        tag.putBoolean("Prox", prox);
        tag.putInt("GunAmmo", gunAmmo);
        tag.putInt("HeatAmmo", heatAmmo);
        tag.putBoolean("LockLocal", lockLocal);
        tag.putDouble("Llx", lockLx);
        tag.putDouble("Lly", lockLy);
        tag.putDouble("Llz", lockLz);
        tag.putBoolean("Lase", lasing);
        tag.putInt("Iff", iffCode);
        tag.putDouble("Lx", laserX);
        tag.putDouble("Ly", laserY);
        tag.putDouble("Lz", laserZ);
        tag.putBoolean("Aimed", aimed);
    }
}
