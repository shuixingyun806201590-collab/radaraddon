package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.AesaArrayBlock;
import com.yourname.radaraddon.radar.AntennaBindOps;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 有源相控阵：T/R 模块在阵面里，不需要馈源。扫描锥钉在 {@code facing} 上，随 VS 旋转。
 * 骨骼 {@code array1} 做方位+俯仰光栅扫空域；STT 时盯目标。
 */
public class AesaArrayBlockEntity extends BlockEntity implements GeoBlockEntity {

    /** 阵面法向左右合计约 120° */
    public static final float FOV_HALF = 60f;
    public static final float STT_HALF = 8f;
    public static final float SCR_HALF = 25f;
    public static final float GIMBAL_MAX = 25f;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private String callsign = "";
    private float cmdYaw;
    private float cmdPitch;
    private float renderYaw;
    private float prevYaw;
    private float renderPitch;
    private float prevPitch;
    private boolean twsWiggle = true;
    /** ANT 页显式绑定本阵面的机载控制台（绝对坐标）。他舰/地面绑定须在这里登记，复制出来的控制台不算。 */
    private final java.util.Set<Long> consoleUsers = new java.util.LinkedHashSet<>();
    private static final int MAX_CONSOLE_USERS = 16;

    public AesaArrayBlockEntity(BlockPos pos, BlockState state) {
        this(RadarAddonMod.AESA_ARRAY_ENTITY.get(), pos, state);
    }

    protected AesaArrayBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** Fixed installations can withdraw a folded or disabled antenna from the directory. */
    public boolean isAntennaAvailable() { return true; }

    /** The actual installed front-facing radar fit; subclasses supply their own capability profile. */
    public AirborneRadarProfile radarProfile() { return AirborneRadarProfile.AESA; }

    public static void tick(Level level, BlockPos pos, BlockState state, AesaArrayBlockEntity be) {
        if (level.isClientSide) {
            be.prevYaw = be.renderYaw;
            be.prevPitch = be.renderPitch;
            if (be.twsWiggle) {
                applyVolumeScan(be, level.getGameTime());
            } else {
                be.renderYaw += (be.cmdYaw - be.renderYaw) * 0.28f;
                be.renderPitch += (be.cmdPitch - be.renderPitch) * 0.28f;
            }
            return;
        }
        long sid = ScanContext.ownShipId(level, pos);
        AntennaIndex.upsert(level, pos, sid, true, be.effectiveCallsign());
        AntennaIndex.drainPendingUnbinds(level, be);
        if (Math.floorMod(level.getGameTime() + pos.asLong(), 40L) == 0L) be.dropStaleConsoleUsers();
        if (be.callsign == null || be.callsign.isEmpty()) {
            be.callsign = AntennaBindOps.allocateCallsign(level, pos);
            be.sync();
        }
    }

    public String effectiveCallsign() {
        if (callsign != null && !callsign.isEmpty()) return callsign;
        return AntennaBindOps.defaultCallsign(worldPosition);
    }

    public void setCallsign(String raw) {
        this.callsign = AntennaBindOps.sanitizeCallsign(raw);
        if (this.callsign.isEmpty()) this.callsign = AntennaBindOps.defaultCallsign(worldPosition);
        sync();
    }

    /**
     * 机载 AESA 搜索：方位快速来回、俯仰分条步进，铺满阵面空域。
     * 一行约 1.5s，7 条俯仰共约 10s 扫完再从头。
     */
    private static void applyVolumeScan(AesaArrayBlockEntity be, long time) {
        final float azMax = 20f;
        final float elMax = 14f;
        final int lineTicks = 30;
        final int nLines = 7;
        long cycle = (long) lineTicks * nLines;
        long t = Math.floorMod(time, cycle);
        int line = (int) (t / lineTicks);
        float u = (t % lineTicks) / (float) lineTicks;
        float eased = u * u * (3f - 2f * u);
        if ((line & 1) == 1) eased = 1f - eased;
        float az = (eased * 2f - 1f) * azMax;
        float el = nLines <= 1 ? 0f : (line / (float) (nLines - 1) * 2f - 1f) * elMax;
        float ty = Mth.clamp(be.cmdYaw + az, -GIMBAL_MAX, GIMBAL_MAX);
        float tp = Mth.clamp(be.cmdPitch + el, -GIMBAL_MAX, GIMBAL_MAX);
        be.renderYaw += (ty - be.renderYaw) * 0.42f;
        be.renderPitch += (tp - be.renderPitch) * 0.42f;
    }

    public void commandElectronic(float yawDeg, float pitchDeg, boolean wiggle) {
        float y = Mth.clamp(yawDeg, -GIMBAL_MAX, GIMBAL_MAX);
        float p = Mth.clamp(pitchDeg, -GIMBAL_MAX, GIMBAL_MAX);
        if (Math.abs(y - cmdYaw) < 0.25f && Math.abs(p - cmdPitch) < 0.25f && this.twsWiggle == wiggle) {
            return;
        }
        this.cmdYaw = y;
        this.cmdPitch = p;
        this.twsWiggle = wiggle;
        sync();
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(4.0);
    }

    public Vec3 worldCenter() {
        if (level instanceof ServerLevel sl) {
            return VsShipCache.getBlockWorldPos(sl, worldPosition);
        }
        return AntennaIndex.worldPos(level, worldPosition);
    }

    public Vec3 boresightWorld() {
        Direction f = Direction.NORTH;
        BlockState st = getBlockState();
        if (st.hasProperty(AesaArrayBlock.FACING)) f = st.getValue(AesaArrayBlock.FACING);
        Vec3 local = new Vec3(f.getStepX(), f.getStepY(), f.getStepZ());
        if (level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
            if (ship != null) {
                Vec3 a = VS2ReflectionHelper.shipyardPosToWorld(ship,
                        worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
                Vec3 b = VS2ReflectionHelper.shipyardPosToWorld(ship,
                        worldPosition.getX() + 0.5 + f.getStepX(),
                        worldPosition.getY() + 0.5 + f.getStepY(),
                        worldPosition.getZ() + 0.5 + f.getStepZ());
                if (a != null && b != null) {
                    Vec3 w = b.subtract(a);
                    if (w.lengthSqr() > 1e-8) return w.normalize();
                }
                Vec3 w = VS2ReflectionHelper.transformDirectionToWorld(ship, local);
                if (w != null && w.lengthSqr() > 1e-8) return w.normalize();
            }
        }
        return local;
    }

    /** Array face plus electronic yaw/pitch, already in world (VS attitude included). */
    public Vec3 steeredBoresightWorld() {
        Vec3 face = boresightWorld();
        if (Math.abs(cmdYaw) < 0.15f && Math.abs(cmdPitch) < 0.15f) return face;
        return ScanContext.steer(face, cmdYaw, cmdPitch);
    }

    public double headingDeg() {
        Vec3 v = boresightWorld();
        if (v.horizontalDistanceSqr() >= 1e-6) {
            return Math.toDegrees(Math.atan2(v.z, v.x));
        }
        if (level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
            Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
            if (fwd != null && fwd.horizontalDistanceSqr() > 1e-8) {
                return Math.toDegrees(Math.atan2(fwd.z, fwd.x));
            }
        }
        return 0.0;
    }

    public float arrayYawRad(float pt) {
        return (float) Math.toRadians(Mth.lerp(pt, prevYaw, renderYaw));
    }

    public float arrayPitchRad(float pt) {
        return (float) Math.toRadians(Mth.lerp(pt, prevPitch, renderPitch));
    }

    public float headingToward(Vec3 worldTarget) {
        Vec3 here = worldCenter();
        Vec3 to = worldTarget.subtract(here);
        return (float) ScanContext.normalizeAngle(Math.toDegrees(Math.atan2(to.z, to.x)));
    }

    /** 把目标方位钳进阵面 FOV。 */
    public float clampToFov(float worldHeadingDeg) {
        double bore = headingDeg();
        double err = ScanContext.normalizeAngle(worldHeadingDeg - bore);
        err = Mth.clamp(err, -FOV_HALF, FOV_HALF);
        return (float) ScanContext.normalizeAngle(bore + err);
    }

    /**
     * 自带定长同步包的子类在这里发包并返回 true，跳过原版方块更新（船坞远坐标也能同步）。
     */
    protected boolean syncDedicated() {
        return false;
    }

    public String rawCallsign() { return callsign == null ? "" : callsign; }

    public boolean isConsoleUser(BlockPos console) {
        return console != null && consoleUsers.contains(console.asLong());
    }

    public void addConsoleUser(BlockPos console) {
        if (console == null || !consoleUsers.add(console.asLong())) return;
        while (consoleUsers.size() > MAX_CONSOLE_USERS) {
            consoleUsers.remove(consoleUsers.iterator().next());
        }
        setChanged();
    }

    public void removeConsoleUser(BlockPos console) {
        if (console != null && consoleUsers.remove(console.asLong())) setChanged();
    }

    /** 只看已加载区块：控制台已拆或改绑别处就去掉；没加载的留着。 */
    private void dropStaleConsoleUsers() {
        if (consoleUsers.isEmpty() || level == null) return;
        boolean changed = consoleUsers.removeIf(packed -> {
            BlockPos p = BlockPos.of(packed);
            if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) return false;
            net.minecraft.world.level.block.entity.BlockEntity be = AntennaIndex.existingBlockEntity(level, p);
            return !(be instanceof AirborneRadarBlockEntity a) || !worldPosition.equals(a.getBoundAntennaPos());
        });
        if (changed) setChanged();
    }
    public float commandYaw() { return cmdYaw; }
    public float commandPitch() { return cmdPitch; }
    public boolean volumeScan() { return twsWiggle; }

    /** 客户端收到定长同步包：呼号与电子指向。 */
    public void applyClientSync(String rawCallsign, float yawDeg, float pitchDeg, boolean wiggle) {
        if (level == null || !level.isClientSide) return;
        this.callsign = AntennaBindOps.sanitizeCallsign(rawCallsign);
        this.cmdYaw = Float.isFinite(yawDeg) ? Mth.clamp(yawDeg, -GIMBAL_MAX, GIMBAL_MAX) : 0f;
        this.cmdPitch = Float.isFinite(pitchDeg) ? Mth.clamp(pitchDeg, -GIMBAL_MAX, GIMBAL_MAX) : 0f;
        this.twsWiggle = wiggle;
    }

    private void sync() {
        if (syncDedicated()) {
            setChanged();
            return;
        }
        // 船坞坐标超过 ±10 万时，原版方块包会在客户端被读成超长字符串并踢人。
        // 波束角留在内存里，画面包已经带扫描角。
        if (worldPosition != null
                && (Math.abs(worldPosition.getX()) > 100_000 || Math.abs(worldPosition.getZ()) > 100_000)) {
            return;
        }
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, 3);
        }
    }

    @Override
    public void setRemoved() {
        if (level != null) AntennaIndex.remove(level, worldPosition);
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("DishCs", callsign == null ? "" : callsign);
        tag.putFloat("CmdYaw", cmdYaw);
        tag.putFloat("CmdPitch", cmdPitch);
        tag.putBoolean("Wiggle", twsWiggle);
        if (!consoleUsers.isEmpty()) {
            tag.putLongArray("AbUsers", consoleUsers.stream().mapToLong(Long::longValue).toArray());
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("DishCs")) callsign = AntennaBindOps.sanitizeCallsign(tag.getString("DishCs"));
        cmdYaw = tag.getFloat("CmdYaw");
        cmdPitch = tag.getFloat("CmdPitch");
        twsWiggle = !tag.contains("Wiggle") || tag.getBoolean("Wiggle");
        consoleUsers.clear();
        for (long v : tag.getLongArray("AbUsers")) consoleUsers.add(v);
        renderYaw = cmdYaw;
        prevYaw = cmdYaw;
        renderPitch = cmdPitch;
        prevPitch = cmdPitch;
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putString("DishCs", callsign == null ? "" : callsign);
        tag.putFloat("CmdYaw", cmdYaw);
        tag.putFloat("CmdPitch", cmdPitch);
        tag.putBoolean("Wiggle", twsWiggle);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle", 0, state ->
                state.setAndContinue(RawAnimation.begin().thenLoop("idle"))));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
