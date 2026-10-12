package com.yourname.radaraddon.client;

import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.client.display.PeriscopeFeedCapture;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.ExitPeriscopePacket;
import com.yourname.radaraddon.network.PeriscopeMarkPacket;
import com.yourname.radaraddon.network.PeriscopeMastPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCursorPosCallbackI;

/**
 * 潜望镜 v2：玩家留在操作台；本地 {@link PeriscopeCameraEntity} 作镜头。
 */
@OnlyIn(Dist.CLIENT)
public class PeriscopeClientController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final int LOCAL_ENTITY_ID = -771001;

    public static boolean isActive = false;
    public static BlockPos activePeriscopePos = null;

    private static PeriscopeCameraEntity cameraEntity = null;

    private static Vec3 tipPos = Vec3.ZERO;
    private static Vec3 tipDir = new Vec3(0, 0, -1);
    /** 稳定器：抑制船晃/高倍下的镜头抖动 */
    private static Vec3 tipPosStable = Vec3.ZERO;
    private static Vec3 tipDirStable = new Vec3(0, 0, -1);
    private static boolean stabInit = false;

    private static float yawOffset = 0;
    private static float pitchOffset = 0;
    private static float savedYawOffset = 0;
    private static float savedPitchOffset = 0;
    private static float lookYaw = 0;
    private static float lookPitch = 0;

    /** 进入潜望镜前玩家身体朝向，退出时必须还原 */
    private static float bodyYaw = 0;
    private static float bodyPitch = 0;
    private static boolean hasBodyLook = false;
    /** 退出一开始就切回玩家镜头，避免结束时从镜口硬切 */
    private static boolean cameraReturned = false;

    private static float targetFovMul = 1.0f;
    private static float smoothFovMul = 1.0f;

    private static boolean wasEscDown = false;
    private static int transitionType = 0;
    private static long transitionStart = 0;
    private static final int ENTER_MS = 520;
    private static final int EXIT_MS = 480;
    private static int exitGuardTicks = 0;
    private static int postExitLookTicks = 0;

    private static GLFWCursorPosCallbackI originalCursorCb = null;
    private static double lastCursorX, lastCursorY;

    private static final float MIN_FOV = 0.14f;
    private static final float MAX_FOV = 1.0f;
    private static final float MAX_SWEEP = 55f;
    private static final float MAST_SPEED = 6.0f; // 格/秒
    private static final float TIP_BASE = 0.85f;  // 收回时镜头距块心

    /** 准星射线测距（米/格），-1 = 无效 */
    private static double rangeMeters = -1;
    private static String rangeLabel = "---";

    /** 桅杆伸出高度 0–20（目标值） */
    private static float mastHeight = 0f;
    /** 镜头用平滑桅杆高度 */
    private static float mastSmooth = 0f;
    private static float lastSyncedMast = -1f;
    private static int mastSyncCooldown = 0;
    private static int mastMoveTicks = 0;
    private static boolean mastWasMoving = false;
    private static int mastSoundCooldown = 0;

    /** 标尺估距：假定目标高度（米） */
    private static final float[] STADIA_HEIGHTS = {10f, 15f, 20f, 25f, 30f, 40f, 50f};
    private static int stadiaIndex = 2;
    private static String stadiaLabel = "---";

    private static boolean tipInWater = false;
    /** 0..1 进出水过渡强度，墙屏/潜望共用 */
    private static float waterTransition;
    private static float waterTransitionTarget;
    /** 标定闪光 1→0 */
    private static float markFlash;
    private static boolean wasLeftBracket = false;
    private static boolean wasRightBracket = false;
    private static boolean wasRDown = false;
    private static int lookSyncCooldown = 0;
    private static float lastSyncedLensYaw = Float.NaN;
    private static int enterStabBoostTicks = 0;
    private static boolean mastAtLimitHi = false;
    private static boolean mastAtLimitLo = false;

    public static float getFovMultiplier() { return smoothFovMul; }
    public static float getZoomDisplay() { return 1.0f / Math.max(0.08f, smoothFovMul); }
    public static float getReticleScale() {
        float zoom = getZoomDisplay();
        return Mth.clamp(zoom * 0.85f, 0.85f, 3.5f);
    }
    public static float getLookYaw() { return lookYaw; }
    public static float getLookPitch() { return lookPitch; }
    public static float getYawOffset() { return yawOffset; }
    public static float getPitchOffset() { return pitchOffset; }
    public static Vec3 getTipPos() { return tipPos; }
    public static double getRangeMeters() { return rangeMeters; }
    public static String getRangeLabel() { return rangeLabel; }
    public static float getMastHeight() { return mastHeight; }

    public static float getWaterTransition() { return waterTransition; }
    public static boolean isTipInWater() { return tipInWater; }
    public static float getMarkFlash() { return markFlash; }

    public static void pulseMarkFlash() {
        markFlash = 1f;
    }

    public static void pulseWaterTransition() {
        waterTransitionTarget = 1f;
        waterTransition = Math.max(waterTransition, 0.88f);
    }

    private static PeriscopeFeedPoseCache feedPoseCache;

    public static void publishFeedPoseCache() {
        if (activePeriscopePos == null) return;
        feedPoseCache = new PeriscopeFeedPoseCache(
                activePeriscopePos, yawOffset, pitchOffset, mastHeight, smoothFovMul, System.currentTimeMillis());
    }

    @Nullable
    public static PeriscopeFeedPoseCache getFeedPoseCache(BlockPos periPos) {
        if (feedPoseCache == null || periPos == null) return null;
        if (!feedPoseCache.pos.equals(periPos)) return null;
        if (System.currentTimeMillis() - feedPoseCache.ms > 120_000L) return null;
        return feedPoseCache;
    }

    /** 墙屏离线抓帧时临时套用的变焦；NaN = 不用 */
    public static float wallCaptureFovMul = Float.NaN;
    public static float getMastFraction() {
        return Mth.clamp(mastHeight / PeriscopeBlockEntity.MAX_MAST, 0f, 1f);
    }

    public static final float WALL_MAX_SWEEP = MAX_SWEEP;

    /** 其他玩家正在占用该潜望 */
    public static boolean isRemoteOperator(BlockPos periPos) {
        if (periPos == null || mc.level == null) return false;
        if (!(ExistingBlockEntities.get(mc.level, periPos) instanceof PeriscopeBlockEntity be)) return false;
        java.util.UUID user = be.getUser();
        if (user == null) return false;
        if (mc.player != null && user.equals(mc.player.getUUID())) return false;
        return true;
    }

    @Nullable
    public static String resolveOperatorName(BlockPos periPos) {
        if (periPos == null || mc.level == null) return null;
        if (!(ExistingBlockEntities.get(mc.level, periPos) instanceof PeriscopeBlockEntity be)) return null;
        java.util.UUID user = be.getUser();
        if (user == null) return null;
        var p = mc.level.getPlayerByUUID(user);
        if (p != null) return p.getGameProfile().getName();
        if (mc.player != null && user.equals(mc.player.getUUID())) {
            return mc.player.getGameProfile().getName();
        }
        return "OP";
    }

    /** 墙屏拖动转向：更新本地缓存并稍后同步 BE（无需进镜） */
    public static void nudgeWallLook(BlockPos periPos, float dYaw, float dPitch) {
        if (periPos == null || isActive) return;
        if (isRemoteOperator(periPos)) return;
        float yo = 0f, po = 0f, mast = 0f, fov = 1f;
        PeriscopeFeedPoseCache c = getFeedPoseCache(periPos);
        if (c != null) {
            yo = c.yawOffset;
            po = c.pitchOffset;
            mast = c.mast;
            fov = c.fovMul;
        } else if (mc.level != null
                && ExistingBlockEntities.get(mc.level, periPos) instanceof PeriscopeBlockEntity be) {
            mast = be.getMastHeight();
            if (be.isLensLookRelative()) {
                yo = be.getLensYaw();
                po = be.getLensPitch();
            }
        }
        yo = normalize(yo + dYaw);
        po = Mth.clamp(po + dPitch, -MAX_SWEEP, MAX_SWEEP);
        float total = (float) Math.sqrt(yo * yo + po * po);
        if (total > MAX_SWEEP) {
            float s = MAX_SWEEP / total;
            yo *= s;
            po *= s;
        }
        feedPoseCache = new PeriscopeFeedPoseCache(periPos, yo, po, mast, fov, System.currentTimeMillis());
        maybeSyncWallLook(periPos, yo, po, mast);
    }

    /** 墙屏滚轮变焦（仅影响离线抓帧 FOV） */
    public static void nudgeWallZoom(BlockPos periPos, double scroll) {
        if (periPos == null || isActive) return;
        if (isRemoteOperator(periPos)) return;
        float yo = 0f, po = 0f, mast = 0f, fov = 1f;
        PeriscopeFeedPoseCache c = getFeedPoseCache(periPos);
        if (c != null) {
            yo = c.yawOffset;
            po = c.pitchOffset;
            mast = c.mast;
            fov = c.fovMul;
        } else if (mc.level != null
                && ExistingBlockEntities.get(mc.level, periPos) instanceof PeriscopeBlockEntity be) {
            mast = be.getMastHeight();
            if (be.isLensLookRelative()) {
                yo = be.getLensYaw();
                po = be.getLensPitch();
            }
        }
        float step = 0.06f;
        fov = Mth.clamp(fov - (float) scroll * step, MIN_FOV, MAX_FOV);
        feedPoseCache = new PeriscopeFeedPoseCache(periPos, yo, po, mast, fov, System.currentTimeMillis());
    }

    private static int wallLookSyncCd;

    private static void maybeSyncWallLook(BlockPos periPos, float yo, float po, float mast) {
        if (wallLookSyncCd > 0) {
            wallLookSyncCd--;
            return;
        }
        wallLookSyncCd = 2;
        if (mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(new PeriscopeMastPacket(periPos, mast, yo, po));
        }
    }

    public static float getStadiaHeight() { return STADIA_HEIGHTS[stadiaIndex]; }
    public static String getStadiaLabel() { return stadiaLabel; }

    public static String getMarkPreviewLabel() {
        if (rangeMeters <= 0) return "MARK  ---";
        Vec3 look = lookVector();
        Vec3 hit = tipPos.add(look.scale(rangeMeters));
        float brg = lookYaw % 360f;
        if (brg < 0) brg += 360f;
        return String.format("MARK  %.0f  %.0f  %.0f   BRG %03.0f", hit.x, hit.y, hit.z, brg);
    }

    public static boolean isTransitioning() {
        return transitionType != 0 && (System.currentTimeMillis() - transitionStart < duration());
    }
    public static boolean isEntering() { return transitionType == 1 && isTransitioning(); }
    public static boolean isExiting() { return transitionType == 2; }
    private static int duration() { return transitionType == 1 ? ENTER_MS : EXIT_MS; }
    public static float getTransitionProgress() {
        if (transitionType == 0) return 1f;
        float p = Math.min(1f, (float) (System.currentTimeMillis() - transitionStart) / duration());
        return p * p * (3f - 2f * p);
    }

    /** 进镜动画结束后清掉 transition，避免 isEntering 永久为真 */
    private static void clearEnterIfDone() {
        if (transitionType == 1 && !isTransitioning()) {
            transitionType = 0;
        }
    }

    public static void registerClientEvents(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(PeriscopeClientController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(PeriscopeHudRenderer.class);
    }

    // ==================== Enter / Exit ====================

    public static void enterPeriscopeMode(Vec3 ignoredPos, Vec3 ignoredDir, float zoom, BlockPos periscopePos) {
        if (mc.player == null || mc.level == null) return;
        if (exitGuardTicks > 0) return;

        if (MissileChaseCamController.isActive()) MissileChaseCamController.exit();
        if (DesignatorRtsHudRenderer.rtsModeActive) DesignatorRtsController.exitRtsMode();

        isActive = true;
        cameraReturned = false;
        transitionType = 1;
        transitionStart = System.currentTimeMillis();
        activePeriscopePos = periscopePos.immutable();

        bodyYaw = mc.player.getYRot();
        bodyPitch = mc.player.getXRot();
        hasBodyLook = true;

        targetFovMul = Mth.clamp(zoom, MIN_FOV, MAX_FOV);
        smoothFovMul = 1.0f;
        yawOffset = savedYawOffset;
        pitchOffset = savedPitchOffset;

        mastHeight = 0f;
        mastSmooth = 0f;
        lastSyncedMast = -1f;
        mastWasMoving = false;
        mastMoveTicks = 0;
        tipInWater = false;
        stabInit = false;
        enterStabBoostTicks = 18;
        stadiaIndex = 2;
        lookSyncCooldown = 0;
        lastSyncedLensYaw = Float.NaN;
        mastAtLimitHi = mastHeight >= PeriscopeBlockEntity.MAX_MAST - 0.01f;
        mastAtLimitLo = mastHeight <= 0.01f;
        if (ExistingBlockEntities.get(mc.level, periscopePos) instanceof PeriscopeBlockEntity peri) {
            mastHeight = peri.getMastHeight();
            mastSmooth = mastHeight;
            lastSyncedMast = mastHeight;
            peri.snapClientMast(mastHeight);
            mastAtLimitHi = mastHeight >= PeriscopeBlockEntity.MAX_MAST - 0.01f;
            mastAtLimitLo = mastHeight <= 0.01f;
        }

        refreshTip();
        clampOffsets();
        recomputeLook();
        spawnCamera();
        playPeriscopeSound(ModSounds.PERISCOPE_ENTER.get(), 0.55f, 0.92f);

        mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.screen != null) mc.setScreen(null);
        mc.player.getPersistentData().putBoolean("periscope_mode", true);
        installCursorHook();
    }

    public static void exitPeriscopeMode() {
        if (!isActive || isExiting()) return;
        transitionType = 2;
        transitionStart = System.currentTimeMillis();
        savedYawOffset = yawOffset;
        savedPitchOffset = pitchOffset;
        // 先关光圈，接近关死再切回玩家视角（避免黑场糊在玩家脸上）
        playPeriscopeSound(ModSounds.PERISCOPE_EXIT.get(), 0.5f, 1.05f);

        if (activePeriscopePos != null && mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(new PeriscopeMastPacket(activePeriscopePos, mastHeight, yawOffset, pitchOffset));
            RadarAddonNetwork.sendToServer(new ExitPeriscopePacket(
                    activePeriscopePos, bodyYaw, bodyPitch));
        }
    }

    public static void forceExitFromServer() {
        if (isExiting()) return;
        if (!isActive) return;
        savedYawOffset = yawOffset;
        savedPitchOffset = pitchOffset;
        transitionType = 2;
        transitionStart = System.currentTimeMillis();
        playPeriscopeSound(ModSounds.PERISCOPE_EXIT.get(), 0.5f, 1.05f);
        if (activePeriscopePos != null && mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(new PeriscopeMastPacket(activePeriscopePos, mastHeight, yawOffset, pitchOffset));
        }
    }

    private static void playPeriscopeSound(net.minecraft.sounds.SoundEvent event, float volume, float pitch) {
        if (mc.player == null || mc.level == null) return;
        mc.level.playLocalSound(
                mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                event, SoundSource.BLOCKS, volume, pitch, false);
    }

    /** 退出瞬间：还原身体朝向、丢掉镜头实体、相机切回玩家 */
    private static void returnToPlayerCamera() {
        if (cameraReturned) {
            applyBodyLook();
            return;
        }
        cameraReturned = true;
        applyBodyLook();
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        if (mc.player != null) {
            mc.setCameraEntity(mc.player);
        }
    }

    private static void applyBodyLook() {
        if (mc.player == null || !hasBodyLook) return;
        mc.player.setYRot(bodyYaw);
        mc.player.setXRot(bodyPitch);
        mc.player.yRotO = bodyYaw;
        mc.player.xRotO = bodyPitch;
        mc.player.yHeadRot = bodyYaw;
        mc.player.yHeadRotO = bodyYaw;
    }

    private static void finishExit() {
        publishFeedPoseCache();
        isActive = false;
        transitionType = 0;
        activePeriscopePos = null;
        stabInit = false;
        exitGuardTicks = 12;
        postExitLookTicks = 15;
        returnToPlayerCamera();
        applyBodyLook();

        if (mc.player != null) {
            mc.player.getPersistentData().putBoolean("periscope_mode", false);
        }
        uninstallCursorHook();
        resetMouseQuietly();
        cameraReturned = false;
        wasEscDown = false;
        // hasBodyLook 保持到 postExitLookTicks 结束
    }

    public static void onSyncPacket(Vec3 viewPos, Vec3 viewDir, float zoom) {
        if (!isActive || isExiting()) return;
        if (zoom > 0) targetFovMul = Mth.clamp(zoom, MIN_FOV, MAX_FOV);
    }

    // ==================== Camera entity ====================

    /**
     * 镜头实体只给 {@code setCameraEntity} 用，绝不加入 ClientLevel 实体列表。
     */
    private static void spawnCamera() {
        if (cameraReturned) return;
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        if (!(mc.level instanceof ClientLevel)) return;
        ClientLevel cl = (ClientLevel) mc.level;
        cameraEntity = new PeriscopeCameraEntity(cl);
        cameraEntity.setId(LOCAL_ENTITY_ID);
        cameraEntity.snapTo(tipPos, lookYaw, lookPitch);
        mc.setCameraEntity(cameraEntity);
    }

    private static void updateCameraEntity() {
        if (cameraReturned) return;
        if (cameraEntity == null) {
            spawnCamera();
            return;
        }
        cameraEntity.snapTo(tipPos, lookYaw, lookPitch);
        if (mc.getCameraEntity() != cameraEntity) {
            mc.setCameraEntity(cameraEntity);
        }
        // 坐椅子时部分模组会把镜头拽回玩家；每帧重钉
        if (mc.player != null && mc.player.isPassenger()) {
            mc.setCameraEntity(cameraEntity);
        }
    }

    // ==================== Tip pose ====================

    private static void refreshTip() {
        if (activePeriscopePos == null || mc.level == null || mc.player == null) return;
        BlockState state = mc.level.getBlockState(activePeriscopePos);
        if (!(state.getBlock() instanceof PeriscopeBlock)) return;

        // FACING = 水平默认视线；桅杆始终沿船体/世界「上」升起
        Direction facing = state.getValue(PeriscopeBlock.FACING);
        if (facing.getAxis().isVertical()) {
            facing = Direction.NORTH; // 旧方块兜底
        }
        Vec3 localLook = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 localUp = new Vec3(0, 1, 0);
        double sx = activePeriscopePos.getX() + 0.5;
        double sy = activePeriscopePos.getY() + 0.5;
        double sz = activePeriscopePos.getZ() + 0.5;

        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, activePeriscopePos);
        if (ship == null) {
            ship = VSCompat.getShipAt(mc.level, activePeriscopePos);
        }

        if (ship != null) {
            Vec3 worldBlock = VS2ReflectionHelper.shipyardPosToWorld(ship, sx, sy, sz);
            Vec3 worldLook = VS2ReflectionHelper.transformDirectionToWorld(ship, localLook);
            Vec3 worldUp = VS2ReflectionHelper.transformDirectionToWorld(ship, localUp);
            if (worldBlock != null && worldLook != null && worldUp != null) {
                double distSq = worldBlock.distanceToSqr(mc.player.position());
                if (distSq < 64.0 * 64.0) {
                    applyStabilizer(
                            worldBlock.add(worldUp.normalize().scale(TIP_BASE + mastSmooth)),
                            worldLook.normalize());
                    return;
                }
            }
        }

        if (Math.abs(sx) > 10000 || Math.abs(sz) > 10000) {
            Vec3 rawDir = mc.player.getLookAngle().normalize();
            applyStabilizer(mc.player.getEyePosition(1f).add(rawDir.scale(0.6)), rawDir);
            return;
        }
        applyStabilizer(
                new Vec3(sx, sy, sz).add(localUp.scale(TIP_BASE + mastSmooth)),
                localLook.normalize());
    }

    /**
     * 光学稳定器：抑制船晃在高倍下的放大抖动；倍率越高跟随越慢。
     * 升杆时放宽位置滤波，避免高度滞后。
     */
    private static void applyStabilizer(Vec3 rawPos, Vec3 rawDir) {
        rawDir = rawDir.normalize();
        if (!stabInit) {
            tipPosStable = rawPos;
            tipDirStable = rawDir;
            tipPos = rawPos;
            tipDir = rawDir;
            stabInit = true;
            return;
        }

        float zoom = Math.max(1f, getZoomDisplay());
        float follow = Mth.clamp(0.65f / zoom, 0.05f, 0.5f);
        if (enterStabBoostTicks > 0) {
            // 进镜前几帧快速贴合，减轻船上硬切
            follow = Mth.clamp(follow + 0.4f, 0.35f, 0.85f);
            enterStabBoostTicks--;
        }
        float mastLag = Math.abs(mastHeight - mastSmooth);
        float posFollow = mastLag > 0.05f ? Mth.clamp(follow + 0.35f, 0.2f, 0.75f) : follow;
        float dirFollow = follow * 0.55f;

        tipPosStable = tipPosStable.lerp(rawPos, posFollow);
        tipDirStable = tipDirStable.lerp(rawDir, dirFollow).normalize();
        tipPos = tipPosStable;
        tipDir = tipDirStable;
    }

    /** W/S 升降桅杆（仅 KeyMapping），并同步到 BE / 服务端 */
    private static void updateMastRaise() {
        if (isTransitioning() || cameraReturned) return;
        float delta = 0f;
        boolean raise = mc.options.keyUp.isDown();
        boolean lower = mc.options.keyDown.isDown();
        if (raise) delta += MAST_SPEED / 20f;
        if (lower) delta -= MAST_SPEED / 20f;
        if (delta == 0f) {
            if (mastWasMoving) {
                maybeSyncMast(false, true);
            }
            mastWasMoving = false;
            mastMoveTicks = 0;
            return;
        }
        float next = Mth.clamp(mastHeight + delta, 0f, PeriscopeBlockEntity.MAX_MAST);
        if (next == mastHeight) {
            // 顶/底限位声：持续顶着限位时只响一次
            if (raise && next >= PeriscopeBlockEntity.MAX_MAST - 0.001f) {
                if (!mastAtLimitHi) {
                    mastAtLimitHi = true;
                    playPeriscopeSound(ModSounds.PERISCOPE_LIMIT.get(), 0.55f, 1.55f);
                }
            }
            if (lower && next <= 0.001f) {
                if (!mastAtLimitLo) {
                    mastAtLimitLo = true;
                    playPeriscopeSound(ModSounds.PERISCOPE_LIMIT.get(), 0.55f, 0.85f);
                }
            }
            maybeSyncMast(true, false);
            return;
        }
        float prev = mastHeight;
        mastHeight = next;
        mastAtLimitHi = next >= PeriscopeBlockEntity.MAX_MAST - 0.001f;
        mastAtLimitLo = next <= 0.001f;
        if (prev < PeriscopeBlockEntity.MAX_MAST - 0.05f && mastAtLimitHi) {
            playPeriscopeSound(ModSounds.PERISCOPE_LIMIT.get(), 0.6f, 1.55f);
        }
        if (prev > 0.05f && mastAtLimitLo) {
            playPeriscopeSound(ModSounds.PERISCOPE_LIMIT.get(), 0.6f, 0.85f);
        }
        mastWasMoving = true;
        mastMoveTicks++;
        if (activePeriscopePos != null && mc.level != null
                && ExistingBlockEntities.get(mc.level, activePeriscopePos) instanceof PeriscopeBlockEntity peri) {
            peri.setMastHeightLocal(mastHeight);
        }
        maybeSyncMast(true, false);
        mastSoundCooldown--;
        if (mastSoundCooldown <= 0) {
            mastSoundCooldown = 4;
            float pitch = 0.85f + (mastHeight / PeriscopeBlockEntity.MAX_MAST) * 0.35f;
            playPeriscopeSound(ModSounds.PERISCOPE_MAST.get(), 0.32f, pitch);
        }
    }

    private static void maybeSyncMast(boolean moving, boolean forceFinal) {
        if (activePeriscopePos == null) return;
        if (forceFinal) {
            lastSyncedMast = mastHeight;
            lastSyncedLensYaw = yawOffset;
            mastSyncCooldown = 0;
            RadarAddonNetwork.sendToServer(new PeriscopeMastPacket(activePeriscopePos, mastHeight, yawOffset, pitchOffset));
            return;
        }
        if (!moving) return;
        if (Math.abs(mastHeight - lastSyncedMast) < 0.2f && mastMoveTicks % 8 != 0) return;
        if (mastSyncCooldown > 0) {
            mastSyncCooldown--;
            return;
        }
        lastSyncedMast = mastHeight;
        lastSyncedLensYaw = yawOffset;
        mastSyncCooldown = 2;
        RadarAddonNetwork.sendToServer(new PeriscopeMastPacket(activePeriscopePos, mastHeight, yawOffset, pitchOffset));
    }

    /** 定期同步镜头相对偏移给旁观者 / 墙屏 */
    private static void maybeSyncLook() {
        if (activePeriscopePos == null || cameraReturned) return;
        if (lookSyncCooldown > 0) {
            lookSyncCooldown--;
            return;
        }
        float dy = Float.isNaN(lastSyncedLensYaw) ? 999f : Math.abs(normalize(yawOffset - lastSyncedLensYaw));
        if (dy < 1.2f && Math.abs(mastHeight - lastSyncedMast) < 0.05f) {
            lookSyncCooldown = 2;
            return;
        }
        lookSyncCooldown = 4;
        lastSyncedLensYaw = yawOffset;
        lastSyncedMast = mastHeight;
        RadarAddonNetwork.sendToServer(new PeriscopeMastPacket(activePeriscopePos, mastHeight, yawOffset, pitchOffset));
    }

    /** 准星方向射线测距：实体优先，再方块；忽略本舰方块与近端桅杆 */
    private static void updateRange() {
        rangeMeters = -1;
        rangeLabel = "---";
        stadiaLabel = "---";
        if (mc.level == null || isExiting() || cameraReturned) return;

        Vec3 look = lookVector();
        Vec3 from = tipPos;
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(mc.level, activePeriscopePos);
        PeriscopeRangeHelper.Result r = PeriscopeRangeHelper.measure(mc.level, mc.player, from, look, ownShip);
        rangeMeters = r.meters;
        rangeLabel = r.label;
        updateStadiaEstimate(look);
    }

    private static Vec3 lookVector() {
        return PeriscopeRangeHelper.lookVector(lookYaw, lookPitch);
    }

    private static void updateStadiaEstimate(Vec3 look) {
        int screenH = Math.max(1, mc.getWindow().getGuiScaledHeight());
        int R = Math.min(mc.getWindow().getGuiScaledWidth(), screenH) / 2 - 20;
        float scale = getReticleScale();
        int arm = (int) (Math.min(R - 30, 120) * Mth.clamp(scale, 1f, 2.2f));
        int unit = Math.max(14, arm / 5);
        int twoMajorSpanPx = 4 * unit;

        double fov = mc.options.fov().get().doubleValue() * smoothFovMul;
        double angleRad = (twoMajorSpanPx / (double) screenH) * Math.toRadians(fov);
        if (angleRad < 0.0005) {
            stadiaLabel = "---";
            return;
        }
        double est = getStadiaHeight() / Math.tan(angleRad);
        if (!Double.isFinite(est) || est <= 0 || est > PeriscopeRangeHelper.RANGE_MAX * 2) {
            stadiaLabel = "---";
            return;
        }
        if (est < 10) stadiaLabel = String.format("%.1fm", est);
        else stadiaLabel = String.format("%.0fm", est);
    }

    private static void updateWaterFx() {
        if (mc.level == null) return;
        BlockPos tip = BlockPos.containing(tipPos);
        boolean inWater = mc.level.getFluidState(tip).is(FluidTags.WATER);
        if (inWater && !tipInWater) {
            playPeriscopeSound(ModSounds.PERISCOPE_WATER.get(), 0.55f, 0.95f);
            waterTransitionTarget = 1f;
            waterTransition = Math.max(waterTransition, 0.85f);
        } else if (!inWater && tipInWater) {
            playPeriscopeSound(ModSounds.PERISCOPE_WATER.get(), 0.5f, 1.15f);
            waterTransitionTarget = 1f;
            waterTransition = Math.max(waterTransition, 0.9f);
            for (int i = 0; i < 8; i++) {
                double ox = (mc.level.random.nextDouble() - 0.5) * 0.3;
                double oz = (mc.level.random.nextDouble() - 0.5) * 0.3;
                mc.level.addParticle(ParticleTypes.SPLASH,
                        tipPos.x + ox, tipPos.y, tipPos.z + oz, 0, 0.08, 0);
                mc.level.addParticle(ParticleTypes.BUBBLE,
                        tipPos.x + ox, tipPos.y - 0.1, tipPos.z + oz, 0, 0.04, 0);
            }
        }
        tipInWater = inWater;
        // 稳态：水下保持一点水色，出水淡出
        float steady = inWater ? 0.22f : 0f;
        if (waterTransition > waterTransitionTarget) {
            waterTransition = Math.max(steady, waterTransition - 0.04f);
            if (waterTransition <= steady + 0.02f) waterTransitionTarget = steady;
        } else {
            waterTransition = Mth.lerp(0.12f, waterTransition, Math.max(waterTransitionTarget, steady));
        }
        if (markFlash > 0f) {
            markFlash = Math.max(0f, markFlash - 0.045f);
        }
    }

    private static void handleExtraKeys() {
        if (isTransitioning() || cameraReturned) return;
        long win = mc.getWindow().getWindow();
        boolean lb = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_BRACKET) == GLFW.GLFW_PRESS;
        boolean rb = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_BRACKET) == GLFW.GLFW_PRESS;
        if (lb && !wasLeftBracket) {
            stadiaIndex = (stadiaIndex - 1 + STADIA_HEIGHTS.length) % STADIA_HEIGHTS.length;
        }
        if (rb && !wasRightBracket) {
            stadiaIndex = (stadiaIndex + 1) % STADIA_HEIGHTS.length;
        }
        wasLeftBracket = lb;
        wasRightBracket = rb;

        boolean rDown = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_R) == GLFW.GLFW_PRESS;
        if (rDown && !wasRDown && rangeMeters > 0 && activePeriscopePos != null) {
            Vec3 look = lookVector();
            Vec3 hit = tipPos.add(look.scale(rangeMeters));
            RadarAddonNetwork.sendToServer(new PeriscopeMarkPacket(activePeriscopePos, hit.x, hit.y, hit.z));
            playPeriscopeSound(ModSounds.PERISCOPE_MARK.get(), 0.75f, 1.05f);
            pulseMarkFlash();
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        Component.literal(String.format("§e标定 %.0f, %.0f, %.0f", hit.x, hit.y, hit.z)), true);
            }
        }
        wasRDown = rDown;
    }

    private static void tickMastSmooth() {
        mastSmooth = Mth.lerp(0.22f, mastSmooth, mastHeight);
        if (activePeriscopePos != null && mc.level != null
                && ExistingBlockEntities.get(mc.level, activePeriscopePos) instanceof PeriscopeBlockEntity peri) {
            peri.tickClientMastSmooth();
        }
    }

    private static void recomputeLook() {
        float baseYaw = baseYaw(tipDir);
        float basePitch = pitchFromDir(tipDir);
        lookYaw = normalize(baseYaw + yawOffset);
        lookPitch = Mth.clamp(basePitch + pitchOffset, -89.5f, 89.5f);
    }

    private static float baseYaw(Vec3 dir) {
        if (Math.abs(dir.y) > 0.99f) {
            // 垂直镜筒：用玩家水平朝向作方位基准（进镜前面向）
            return mc.player != null ? mc.player.getYRot() : 0f;
        }
        return (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
    }

    private static float pitchFromDir(Vec3 dir) {
        double h = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        return (float) Math.toDegrees(Math.atan2(-dir.y, h));
    }

    private static void clampOffsets() {
        float total = (float) Math.sqrt(yawOffset * yawOffset + pitchOffset * pitchOffset);
        if (total > MAX_SWEEP) {
            float s = MAX_SWEEP / total;
            yawOffset *= s;
            pitchOffset *= s;
        }
    }

    private static float normalize(float a) {
        while (a > 180f) a -= 360f;
        while (a < -180f) a += 360f;
        return a;
    }

    private static Vec3 consoleWorldPos() {
        if (activePeriscopePos == null || mc.level == null) return null;
        double sx = activePeriscopePos.getX() + 0.5;
        double sy = activePeriscopePos.getY() + 0.5;
        double sz = activePeriscopePos.getZ() + 0.5;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, activePeriscopePos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, sx, sy, sz);
            if (w != null) return w;
        }
        return new Vec3(sx, sy, sz);
    }

    // ==================== Mouse ====================

    private static void installCursorHook() {
        long window = mc.getWindow().getWindow();
        originalCursorCb = GLFW.glfwSetCursorPosCallback(window, (win, x, y) -> {
            if (!isActive || isTransitioning()) {
                lastCursorX = x;
                lastCursorY = y;
                return;
            }
            double dx = x - lastCursorX;
            double dy = y - lastCursorY;
            lastCursorX = x;
            lastCursorY = y;
            if (dx == 0 && dy == 0) return;
            float sens = mc.options.sensitivity().get().floatValue() * 0.6f + 0.2f;
            float f = sens * sens * sens;
            float scale = Mth.clamp(smoothFovMul, 0.18f, 1f);
            yawOffset += (float) (dx * f * 0.12 * scale);
            pitchOffset += (float) (dy * f * 0.12 * scale);
            clampOffsets();
            recomputeLook();
        });
        double cx = mc.getWindow().getScreenWidth() / 2.0;
        double cy = mc.getWindow().getScreenHeight() / 2.0;
        GLFW.glfwSetCursorPos(window, cx, cy);
        lastCursorX = cx;
        lastCursorY = cy;
        mc.mouseHandler.grabMouse();
    }

    private static void uninstallCursorHook() {
        if (originalCursorCb != null) {
            GLFW.glfwSetCursorPosCallback(mc.getWindow().getWindow(), originalCursorCb);
            originalCursorCb = null;
        }
    }

    /** 恢复原版鼠标，并清掉累计位移，避免松手瞬间视角甩出去 */
    private static void resetMouseQuietly() {
        if (mc.player == null) return;
        applyBodyLook();
        try {
            var mh = mc.mouseHandler;
            var cls = mh.getClass();
            for (String name : new String[]{"accumulatedDX", "accumulatedDY", "f_91520_", "f_91521_"}) {
                try {
                    var f = cls.getDeclaredField(name);
                    f.setAccessible(true);
                    f.setDouble(mh, 0.0);
                } catch (NoSuchFieldException ignored) {}
            }
            for (String name : new String[]{"ignoreFirstMove", "f_91529_"}) {
                try {
                    var f = cls.getDeclaredField(name);
                    f.setAccessible(true);
                    f.setBoolean(mh, true);
                } catch (NoSuchFieldException ignored) {}
            }
            double cx = mc.getWindow().getScreenWidth() / 2.0;
            double cy = mc.getWindow().getScreenHeight() / 2.0;
            for (String name : new String[]{"xpos", "ypos", "f_91514_", "f_91515_"}) {
                try {
                    var f = cls.getDeclaredField(name);
                    f.setAccessible(true);
                    if (name.startsWith("y") || name.equals("f_91515_")) f.setDouble(mh, cy);
                    else f.setDouble(mh, cx);
                } catch (NoSuchFieldException ignored) {}
            }
            GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), cx, cy);
        } catch (Exception ignored) {}
        if (mc.screen == null) {
            mc.mouseHandler.grabMouse();
        }
        applyBodyLook();
    }

    // ==================== Events ====================

    @SubscribeEvent
    public static void onMovement(MovementInputUpdateEvent event) {
        if (!isActive) return;
        var in = event.getInput();
        in.up = in.down = in.left = in.right = false;
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.jumping = false;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiOverlayEvent.Pre event) {
        if (!isActive && !isTransitioning()) return;
        String id = event.getOverlay().id().toString();
        if (!id.equals("minecraft:debug_text") && !id.equals("minecraft:fps_graph")) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (isActive || isTransitioning()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!isActive) return;
        if (event.getEntity() instanceof AbstractClientPlayer p
                && mc.player != null && p.getUUID().equals(mc.player.getUUID())
                && mc.options.getCameraType().isFirstPerson()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton event) {
        if (exitGuardTicks > 0 && event.getAction() == GLFW.GLFW_PRESS) {
            event.setCanceled(true);
            return;
        }
        if (!isActive || isTransitioning()) return;
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && event.getAction() == GLFW.GLFW_PRESS) {
            exitPeriscopeMode();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (exitGuardTicks > 0 && event.isUseItem()) {
            event.setCanceled(true);
            return;
        }
        if (!isActive) return;
        if (event.isAttack() || event.isUseItem()) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (exitGuardTicks > 0) exitGuardTicks--;

        // 墙屏离线时也衰减过渡/闪光
        if (!isActive) {
            if (waterTransition > 0.01f) {
                waterTransition = Math.max(0f, waterTransition - 0.035f);
            }
            if (markFlash > 0f) {
                markFlash = Math.max(0f, markFlash - 0.04f);
            }
        }

        if (postExitLookTicks > 0) {
            applyBodyLook();
            resetMouseQuietly();
            postExitLookTicks--;
            if (postExitLookTicks == 0) hasBodyLook = false;
            return;
        }

        if (isExiting()) {
            applyBodyLook();
            float p = getTransitionProgress();
            // 光圈快关死时再切回玩家，跳变被黑场盖住
            if (p >= 0.78f && !cameraReturned) {
                returnToPlayerCamera();
            }
            if (!cameraReturned) {
                refreshTip();
                recomputeLook();
                // 退出时 FOV 缓回正常
                smoothFovMul = Mth.lerp(0.25f, smoothFovMul, 1.0f);
                updateCameraEntity();
            }
            if (!isTransitioning()) {
            finishExit();
            }
            return;
        }
        if (!isActive) return;

        clearEnterIfDone();

        boolean esc = GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        if (esc && !wasEscDown && mc.screen == null) {
            exitPeriscopeMode();
            wasEscDown = esc;
            return;
        }
        wasEscDown = esc;

        // 进镜期间也锁住身体朝向，防止别的系统改 yaw
        applyBodyLook();

        tickMastSmooth();
        updateMastRaise();
        refreshTip();
        recomputeLook();
        maybeSyncLook();
        updateRange();
        updateWaterFx();
        handleExtraKeys();
        smoothFovMul = Mth.lerp(isEntering() ? 0.18f : 0.3f, smoothFovMul, targetFovMul);
        updateCameraEntity();
        publishFeedPoseCache();

        if (mc.player != null) {
            Vec3 console = consoleWorldPos();
            if (console != null && mc.player.distanceToSqr(console) > 64.0) {
                exitPeriscopeMode();
            }
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !isActive) return;
        if (cameraReturned) {
            applyBodyLook();
            return;
        }
        if (isExiting()) {
            applyBodyLook();
            refreshTip();
            recomputeLook();
            updateCameraEntity();
            return;
        }
        refreshTip();
        recomputeLook();
        updateCameraEntity();
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!Float.isNaN(wallCaptureFovMul)) {
            float mul = wallCaptureFovMul;
            if (com.yourname.radaraddon.client.display.OptClientSettings.breath()) {
                mul *= com.yourname.radaraddon.client.display.OptClientSettings.breathMul(System.currentTimeMillis());
            }
            event.setFOV(event.getFOV() * mul);
            return;
        }
        if (!isActive) return;
        if (cameraReturned) return;
        float mul = smoothFovMul;
        if (isEntering()) {
            float p = getTransitionProgress();
            // 光圈开时从略放大收到目标变焦
            mul = Mth.lerp(easeOutCubic(p), 1.12f, targetFovMul);
            smoothFovMul = mul;
        } else if (isExiting()) {
            float p = getTransitionProgress();
            mul = Mth.lerp(easeInCubic(p), smoothFovMul, 1.0f);
        }
        if (com.yourname.radaraddon.client.display.OptClientSettings.breath() && !isTransitioning()) {
            mul *= com.yourname.radaraddon.client.display.OptClientSettings.breathMul(System.currentTimeMillis());
        }
        event.setFOV(event.getFOV() * mul);
    }

    private static float easeOutCubic(float t) {
        float u = 1f - Mth.clamp(t, 0f, 1f);
        return 1f - u * u * u;
    }

    private static float easeInCubic(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * t;
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        boolean wallCap = PeriscopeFeedCapture.isCapturing();
        if ((!isActive || cameraReturned) && !wallCap) return;
        if (!wallCap && isExiting() && getTransitionProgress() > 0.78f) return;
        float zoom = wallCap ? 1.4f : getZoomDisplay();
        float far = event.getFarPlaneDistance();
        float boost = Mth.clamp(0.7f + zoom * 0.4f, 0.9f, 3.2f);
        event.setFarPlaneDistance(Math.max(far * boost, far + 40f * Math.max(0, zoom - 1f)));
        event.setNearPlaneDistance(Math.max(0.05f, event.getNearPlaneDistance() * 0.2f));
        boolean water = event.getType() == FogType.WATER
                || tipInWater
                || PeriscopeFeedCapture.isCaptureTipInWater();
        if (water) {
            event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), 56f * Math.min(zoom, 2.5f)));
        }
        if (tipInWater || PeriscopeFeedCapture.isCaptureTipInWater()) {
            event.setFarPlaneDistance(event.getFarPlaneDistance() * 0.88f);
            event.setNearPlaneDistance(event.getNearPlaneDistance() * 1.1f);
        }
    }

    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        boolean wallCap = PeriscopeFeedCapture.isCapturing();
        if ((!isActive || cameraReturned) && !wallCap) return;
        if (!wallCap && isExiting() && getTransitionProgress() > 0.78f) return;
        if (event.getCamera().getFluidInCamera() == FogType.WATER
                || tipInWater
                || PeriscopeFeedCapture.isCaptureTipInWater()) {
            event.setRed(event.getRed() * 0.42f + 0.05f);
            event.setGreen(event.getGreen() * 0.55f + 0.12f);
            event.setBlue(event.getBlue() * 0.68f + 0.14f);
            return;
        }
        float avg = (event.getRed() + event.getGreen() + event.getBlue()) / 3f;
        event.setRed(avg * 0.92f + 0.04f);
        event.setGreen(avg * 0.94f + 0.04f);
        event.setBlue(avg * 0.98f + 0.05f);
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!isActive || isTransitioning()) return;
        float step = 0.035f * Mth.lerp(smoothFovMul, 0.5f, 1f);
        targetFovMul = Mth.clamp(targetFovMul - (float) event.getScrollDelta() * step, MIN_FOV, MAX_FOV);
        playPeriscopeSound(ModSounds.PERISCOPE_ZOOM.get(), 0.45f, 0.9f + targetFovMul * 0.3f);
        event.setCanceled(true);
    }
}
