package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.block.entity.CannonScopeBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.cannon.CannonScopeAimSample;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.cannon.GunnerSeatOps;
import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.network.ExitCannonScopePacket;
import com.yourname.radaraddon.network.CannonScopeFirePacket;
import com.yourname.radaraddon.network.CannonScopeRangeZeroPacket;
import com.yourname.radaraddon.network.CannonScopeSteerPacket;
import com.yourname.radaraddon.network.ModernCannonScopeActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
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
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

import java.util.Collections;
import java.util.List;

/**
 * 炮镜客户端：镜头锁 CBC 炮轴；滚轮变焦；X+滚轮调射程零位；认领后 WASD 转炮。
 */
@OnlyIn(Dist.CLIENT)
public final class CannonScopeClientController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final int LOCAL_ENTITY_ID = -880031;
    /** WASD 舵控灵敏度（°/tick），Ctrl+滚轮调节；跨进退镜保留。 */
    private static final float STEER_SENS_DEFAULT = 0.4f;
    private static final float STEER_SENS_MIN = 0.05f;
    private static final float STEER_SENS_MAX = 4.0f;
    private static final float STEER_SENS_STEP = 0.05f;
    private static float steerSens = STEER_SENS_DEFAULT;

    public static boolean isActive = false;
    public static BlockPos activeScopePos = null;
    public static BlockPos activeMountPos = null;

    private static PeriscopeCameraEntity cameraEntity = null;
    private static float targetFovMul = 0.5f;
    private static float smoothFovMul = 1.0f;
    private static float lookYaw, lookPitch;
    private static Vec3 tipPos = Vec3.ZERO;
    private static float bodyYaw, bodyPitch;
    private static boolean hasBodyLook = false;
    private static CameraType savedCameraType = CameraType.FIRST_PERSON;

    private static List<Float> magSteps = List.of(2f);
    private static int magIndex = 0;
    private static float currentMag = 2f;
    private static String reticleId = CannonScopeSettings.RETICLE_DE_TZF;

    private static int rangeZero = 0;
    private static double loadCharge = FireControlSolver.DEFAULT_CHARGE;
    private static double loadGravity = FireControlSolver.DEFAULT_GRAVITY;
    private static double loadDrag = FireControlSolver.DEFAULT_DRAG;
    private static boolean loadQuadratic = FireControlSolver.DEFAULT_QUADRATIC;
    private static String loadLabel = "";
    private static float[] milTable = CannonScopeBallistics.buildMilTable(
            loadCharge, loadGravity, loadDrag, loadQuadratic);

    public static final int VIEW_DAY = 0;
    public static final int VIEW_NV = 1;
    public static final int VIEW_TIS = 2;

    private static boolean modern = false;
    private static int camFwd = 0;
    private static int camSide = 1;
    private static int viewMode = VIEW_DAY;
    private static int laseRange = 0;
    private static boolean laseHit = false;
    private static boolean modernReady = false;
    private static boolean taovSteer = false;
    private static float steerYaw;
    private static float steerPitch;
    private static boolean steerInited = false;
    private static boolean lmbHeld = false;
    private static int fireCooldown = 0;
    private static int cameraRestoreTicks = 0;
    private static int exitGuardTicks = 0;
    private static boolean seatedGunner = false;
    private static boolean enteredFromSeat = false;
    private static boolean wasSeatedForEnter = false;
    private static boolean pendingSeatEnter = false;

    private CannonScopeClientController() {}

    public static void registerClientEvents(FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(CannonScopeClientController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(CannonScopeHudRenderer.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(CannonScopeEnterClient.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(ModernCannonScopeNvEffects.class);
    }

    public static void enter(BlockPos scopePos, BlockPos mountPos,
                             float defaultMag, float maxMag, String reticle, int savedRangeZero,
                             boolean enableTaovSteer) {
        if (mc.player == null || mc.level == null) return;
        if (isActive) forceExitFromServer();

        CannonScopeSettings.Data settings = new CannonScopeSettings.Data(defaultMag, maxMag, reticle).sanitized();
        magSteps = settings.zoomSteps();
        if (magSteps.isEmpty()) magSteps = List.of(settings.defaultMag());
        magIndex = 0;
        currentMag = magSteps.get(0);
        reticleId = settings.reticle();
        targetFovMul = settings.fovMulFor(currentMag);
        smoothFovMul = 1.0f;
        rangeZero = CannonScopeBallistics.clampRange(savedRangeZero);
        rebuildMilTable();

        isActive = true;
        exitGuardTicks = 0;
        cameraRestoreTicks = 0;
        seatedGunner = mc.player.isPassenger() && GunnerSeatOps.isGunnerVehicle(mc.player.getVehicle());
        enteredFromSeat = seatedGunner;
        modern = false;
        viewMode = VIEW_DAY;
        laseHit = false;
        laseRange = 0;
        modernReady = false;
        activeScopePos = scopePos.immutable();
        activeMountPos = mountPos.immutable();
        taovSteer = enableTaovSteer;
        steerInited = false;
        bodyYaw = mc.player.getYRot();
        bodyPitch = mc.player.getXRot();
        hasBodyLook = true;
        savedCameraType = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);

        spawnCamera();
        refreshAim(1f);
        if (taovSteer) {
            float[] ang = ScopeTaovBridge.readMountAngles(mc.level, activeMountPos, 1f);
            if (ang != null) {
                steerYaw = ang[0];
                steerPitch = ang[1];
            } else {
                steerYaw = lookYaw;
                steerPitch = lookPitch;
            }
            steerInited = true;
        }
        if (cameraEntity != null) {
            mc.setCameraEntity(cameraEntity);
        }
    }

    public static void enter(BlockPos scopePos, BlockPos mountPos,
                             float defaultMag, float maxMag, String reticle, int savedRangeZero) {
        enter(scopePos, mountPos, defaultMag, maxMag, reticle, savedRangeZero, false);
    }

    public static void enter(BlockPos scopePos, BlockPos mountPos,
                             float defaultMag, float maxMag, String reticle) {
        enter(scopePos, mountPos, defaultMag, maxMag, reticle, 0, false);
    }

    public static void enterModern(BlockPos mountPos, float defaultMag, float maxMag, int savedRangeZero,
                                   boolean enableTaovSteer, int fwd, int side) {
        enter(mountPos, mountPos, defaultMag, maxMag, CannonScopeSettings.RETICLE_US_M70,
                savedRangeZero, enableTaovSteer);
        modern = true;
        modernLastGood = com.yourname.radaraddon.crew.CrewLaser.BATTLESIGHT;   // SCOPE-M1: battlesight until a good lase
        modernLaseAt = Long.MIN_VALUE / 2;
        camFwd = fwd < 0 ? -1 : (fwd > 0 ? 1 : 0);
        camSide = side < 0 ? -1 : (side > 0 ? 1 : 0);
        if (camFwd == 0 && camSide == 0) camSide = 1;
        viewMode = VIEW_DAY;
        laseHit = false;
        laseRange = 0;
        modernReady = true;
        refreshAim(1f);
    }

    public static void applyModernRange(BlockPos mountPos, boolean hit, int range) {
        if (!isActive || !modern) return;
        modernLaseAt = mc.level == null ? 0 : mc.level.getGameTime();          // SCOPE-M1: the readout's blink timing
        if (hit) modernLastGood = Math.max(0, range);
        if (activeMountPos != null && mountPos != null && !activeMountPos.equals(mountPos)) return;
        laseHit = hit;
        laseRange = Math.max(0, range);
    }

    public static void applyLoadout(BlockPos mountPos, double charge, double gravity, double drag,
                                    boolean quadratic, String label) {
        if (!isActive) return;
        if (activeMountPos != null && mountPos != null && !activeMountPos.equals(mountPos)) return;
        loadCharge = charge;
        loadGravity = gravity;
        loadDrag = drag;
        loadQuadratic = quadratic;
        loadLabel = label == null ? "" : label;
        rebuildMilTable();
    }

    private static void rebuildMilTable() {
        milTable = CannonScopeBallistics.buildMilTable(loadCharge, loadGravity, loadDrag, loadQuadratic);
    }

    public static void exit() {
        if (!isActive) return;
        BlockPos scope = activeScopePos;
        float by = hasBodyLook ? bodyYaw : (mc.player != null ? mc.player.getYRot() : 0f);
        float bp = hasBodyLook ? bodyPitch : (mc.player != null ? mc.player.getXRot() : 0f);
        cleanupLocal();
        if (scope != null && mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(new ExitCannonScopePacket(scope, by, bp));
        }
        if (mc.player != null) {
            mc.player.setYRot(by);
            mc.player.setXRot(bp);
        }
    }

    public static void forceExitFromServer() {
        cleanupLocal();
    }

    private static void cleanupLocal() {
        boolean was = isActive;
        isActive = false;
        exitGuardTicks = 12;
        cameraRestoreTicks = 25;
        seatedGunner = false;
        enteredFromSeat = false;
        pendingSeatEnter = false;
        restoreCameraNow(was);
        if (mc.player != null) mc.player.stopUsingItem();
        if (!was) return;
        activeScopePos = null;
        activeMountPos = null;
        hasBodyLook = false;
        taovSteer = false;
        steerInited = false;
        lmbHeld = false;
        fireCooldown = 0;
        magSteps = Collections.emptyList();
        magIndex = 0;
        currentMag = 1f;
        reticleId = CannonScopeSettings.RETICLE_DE_TZF;
        rangeZero = 0;
        loadLabel = "";
        boolean wasThermal = modern && viewMode == VIEW_TIS;
        boolean wasNv = modern && viewMode == VIEW_NV;
        modern = false;
        camFwd = 0;
        camSide = 1;
        viewMode = VIEW_DAY;
        laseHit = false;
        laseRange = 0;
        modernReady = false;
        M1_KEYS.reset(true, true, true);                         // SCOPE-M1: keys held on exit do not press next time
        if (wasThermal) LaserPodFlirEffects.onFlirChanged(false);
        if (wasNv) ModernCannonScopeNvEffects.onNvChanged(false);
    }

    private static void restoreCameraNow(boolean restoreType) {
        if (mc.player != null) {
            mc.setCameraEntity(mc.player);
        }
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        if (restoreType && mc.options != null) {
            mc.options.setCameraType(savedCameraType);
        }
        try {
            KeyMapping.setAll();
        } catch (Throwable ignored) {
        }
    }

    public static boolean exitGuarded() {
        return exitGuardTicks > 0;
    }

    public static boolean modernSeated() {
        return isActive && modern && isSeatedGunner();
    }

    private static boolean isSeatedGunner() {
        return mc.player != null && mc.player.isPassenger()
                && GunnerSeatOps.isGunnerVehicle(mc.player.getVehicle());
    }

    private static void tryEnterFromGunnerSeat() {
        boolean seated = isSeatedGunner();
        boolean justSat = seated && !wasSeatedForEnter;
        wasSeatedForEnter = seated;
        if (!seated) {
            pendingSeatEnter = false;
            return;
        }
        if (justSat) pendingSeatEnter = true;
        if (!pendingSeatEnter) return;
        if (exitGuardTicks > 0) return;
        if (mc.player == null || mc.getConnection() == null) return;
        ItemStack stack = GunnerSeatOps.boundScopeInHands(mc.player);
        if (stack == null) {
            pendingSeatEnter = false;
            return;
        }
        InteractionHand hand = ModernCannonScopeBind.isScopeItem(mc.player.getMainHandItem())
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        RadarAddonNetwork.sendToServer(ModernCannonScopeActionPacket.enter(hand));
        pendingSeatEnter = false;
    }

    private static void spawnCamera() {
        if (mc.level == null) return;
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        cameraEntity = new PeriscopeCameraEntity(mc.level);
        cameraEntity.setId(LOCAL_ENTITY_ID);
        cameraEntity.snapTo(tipPos, lookYaw, lookPitch);
        mc.setCameraEntity(cameraEntity);
    }

    private static void refreshAim(float partialTick) {
        if (activeMountPos == null || mc.level == null) return;
        CannonScopeAimSample s;
        if (modern && taovSteer && steerInited) {
            s = CannonScopeAim.sampleModernSight(mc.level, activeMountPos, partialTick, camSide, camFwd,
                    steerYaw, steerPitch);
        } else if (modern) {
            s = CannonScopeAim.sampleModern(mc.level, activeMountPos, partialTick, camSide, camFwd);
        } else {
            s = CannonScopeAim.sample(mc.level, activeMountPos, partialTick);
        }
        if (s == null) return;
        modernReady = s.assembled();
        tipPos = s.tip();
        lookYaw = s.yawDeg();
        lookPitch = s.pitchDeg();
        if (cameraEntity != null) {
            cameraEntity.snapTo(tipPos, lookYaw, lookPitch);
        }
    }

    private static void stepZoom(int dir) {
        if (magSteps.isEmpty()) return;
        magIndex = Mth.clamp(magIndex + dir, 0, magSteps.size() - 1);
        currentMag = magSteps.get(magIndex);
        targetFovMul = 1f / Math.max(CannonScopeSettings.MAG_MIN, currentMag);
    }

    private static void stepRangeZero(int dir) {
        rangeZero = CannonScopeBallistics.stepRange(rangeZero, dir);
        if (activeMountPos != null && mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(new CannonScopeRangeZeroPacket(activeMountPos, rangeZero));
        }
    }

    private static boolean isXDown() {
        long win = mc.getWindow().getWindow();
        return InputConstants.isKeyDown(win, GLFW.GLFW_KEY_X);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (exitGuardTicks > 0) exitGuardTicks--;
        if (cameraRestoreTicks > 0) {
            cameraRestoreTicks--;
            if (!isActive && mc.player != null) {
                mc.setCameraEntity(mc.player);
            }
        }
        if (!isActive) {
            tryEnterFromGunnerSeat();
            return;
        }
        if (mc.player == null || mc.level == null) {
            forceExitFromServer();
            return;
        }
        boolean seated = isSeatedGunner();
        if (modern && enteredFromSeat && !seated) {
            exit();
            return;
        }
        seatedGunner = seated;
        if (activeScopePos != null) {
            if (modern) {
                Vec3 console = CannonScopeAttachments.blockCenterWorld(mc.level, activeScopePos);
                if (mc.player.distanceToSqr(console) > 24.0 * 24.0) {
                    exit();
                    return;
                }
            } else {
                Vec3 console = CannonScopeBlockEntity.worldPos(mc.level, activeScopePos);
                if (mc.player.distanceToSqr(console) > 16.0 * 16.0) {
                    exit();
                    return;
                }
                boolean okAttach = CannonScopeAttachments.has(mc.level, activeScopePos);
                boolean okBlock = mc.level.getBlockEntity(activeScopePos) instanceof CannonScopeBlockEntity;
                if (!okAttach && !okBlock) {
                    forceExitFromServer();
                    return;
                }
            }
        }
        if (modern) tickModernKeys();
        smoothFovMul = Mth.lerp(0.25f, smoothFovMul, targetFovMul);
        tickSteer();
        tickFire();
        refreshAim(1f);
        if (cameraEntity != null && mc.getCameraEntity() != cameraEntity) {
            mc.setCameraEntity(cameraEntity);
        }
    }

    private static void tickSteer() {
        if (!taovSteer || activeMountPos == null || mc.getConnection() == null || mc.level == null) return;
        if (!steerInited) {
            float[] ang = ScopeTaovBridge.readMountAngles(mc.level, activeMountPos, 1f);
            if (ang != null) {
                steerYaw = ang[0];
                steerPitch = ang[1];
            }
            steerInited = true;
        }
        long win = mc.getWindow().getWindow();
        float step = steerSens;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_A)) steerYaw -= step;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_D)) steerYaw += step;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_W)) steerPitch += step;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_S)) steerPitch -= step;
        steerPitch = Mth.clamp(steerPitch, -85f, 60f);
        RadarAddonNetwork.sendToServer(new CannonScopeSteerPacket(activeMountPos, steerYaw, steerPitch));
    }

    private static void tickFire() {
        if (activeMountPos == null || mc.getConnection() == null) return;
        if (fireCooldown > 0) fireCooldown--;
        long win = mc.getWindow().getWindow();
        boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        if (down && (!lmbHeld || fireCooldown <= 0)) {
            RadarAddonNetwork.sendToServer(new CannonScopeFirePacket(activeMountPos));
            fireCooldown = 4;
        }
        lmbHeld = down;
    }

    /**
     * SCOPE-M1 (card 3.1.5 / 3.5, user 11-18 Q2 / Q3): the lone modern scope's keys are the M1 sight's mappings, read by their
     * held edge - E lase, T thermal (II type only; the old night-vision step is gone), LCtrl+T white / black hot. The vanilla
     * inventory / chat clicks on the same keys are eaten by {@link ScopeKeySwallow} while this scope is open.
     */
    private static void tickModernKeys() {
        boolean l = com.yourname.radaraddon.crew.client.CrewGunKeys.LASE.isDown();
        boolean t = com.yourname.radaraddon.crew.client.CrewGunKeys.THERMAL.isDown();
        int a = M1_KEYS.step(l, t, false, net.minecraft.client.gui.screens.Screen.hasControlDown());
        if (mc.screen != null) return;
        if (com.yourname.radaraddon.crew.client.ScopeM1Keys.has(a, com.yourname.radaraddon.crew.client.ScopeM1Keys.THERMAL)) {
            if (loneThermalType()) {
                int prev = viewMode;
                viewMode = viewMode == VIEW_TIS ? VIEW_DAY : VIEW_TIS;
                LaserPodFlirEffects.onFlirChanged(viewMode == VIEW_TIS);
                if (prev == VIEW_NV) ModernCannonScopeNvEffects.onNvChanged(false);
            } else if (mc.player != null) {
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("crew.radaraddon.m1_no_thermal"), true);
            }
        }
        if (com.yourname.radaraddon.crew.client.ScopeM1Keys.has(a, com.yourname.radaraddon.crew.client.ScopeM1Keys.POLARITY) && viewMode == VIEW_TIS) {
            loneBlackHot = !loneBlackHot;
        }
        if (com.yourname.radaraddon.crew.client.ScopeM1Keys.has(a, com.yourname.radaraddon.crew.client.ScopeM1Keys.LASE) && mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(ModernCannonScopeActionPacket.lase(
                    net.minecraft.world.InteractionHand.MAIN_HAND, camFwd, camSide));
        }
    }

    private static final com.yourname.radaraddon.crew.client.ScopeM1Keys M1_KEYS = new com.yourname.radaraddon.crew.client.ScopeM1Keys();
    /** SCOPE-M1: the lone M1 scope's black-hot choice (M1c applies it). */
    private static boolean loneBlackHot;

    public static boolean loneBlackHot() {
        return loneBlackHot;
    }

    /** SCOPE-M1: a lone modern scope (M1 sight) is open now. */
    public static boolean isModernOpen() {
        return isActive && modern;
    }

    /**
     * SCOPE-M1 (card 7 Q3): the lone scope is the II type (thermal) - the scope block it was entered from, else the bound modern
     * scope item in hand (the server does not send the type; the main channel is not changed).
     */
    static boolean loneThermalType() {
        if (mc.level != null && activeScopePos != null) {
            net.minecraft.resources.ResourceLocation k = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                    mc.level.getBlockState(activeScopePos).getBlock());
            if (k != null && ("cannonscope_2".equals(k.getPath()) || "cannonscope_1".equals(k.getPath()))) return "cannonscope_2".equals(k.getPath());
        }
        if (mc.player == null) return false;
        for (net.minecraft.world.item.ItemStack st : new net.minecraft.world.item.ItemStack[]{mc.player.getMainHandItem(), mc.player.getOffhandItem()}) {
            net.minecraft.resources.ResourceLocation k = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem());
            if (k != null && "cannonscope_2".equals(k.getPath())) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !isActive) return;
        refreshAim(event.renderTickTime);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!isActive) return;
        event.setFOV(event.getFOV() * smoothFovMul);
    }

    @SubscribeEvent
    public static void onMovement(MovementInputUpdateEvent event) {
        if (!isActive || event.getEntity() != mc.player) return;
        event.getInput().forwardImpulse = 0;
        event.getInput().leftImpulse = 0;
        event.getInput().jumping = false;
        event.getInput().shiftKeyDown = modern && isSeatedGunner() && event.getInput().shiftKeyDown;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!isActive) return;
        double d = event.getScrollDelta();
        if (d == 0) return;
        if (isCtrlDown()) {
            stepSteerSens(d > 0 ? 1 : -1);
        } else if (isXDown() && !modern) {
            stepRangeZero(d > 0 ? 1 : -1);
        } else {
            stepZoom(d > 0 ? 1 : -1);
        }
        event.setCanceled(true);
    }

    private static void stepSteerSens(int dir) {
        float next = Mth.clamp(
                Math.round((steerSens + dir * STEER_SENS_STEP) / STEER_SENS_STEP) * STEER_SENS_STEP,
                STEER_SENS_MIN, STEER_SENS_MAX);
        steerSens = next;
        if (mc.player != null) {
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal(
                            String.format("§a舵控灵敏度 %.2f°/t", steerSens)), true);
        }
    }

    private static boolean isCtrlDown() {
        long win = mc.getWindow().getWindow();
        return InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT_CONTROL);
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (!isActive) return;
        // 左键开火由 tickFire 处理；右键退出
        if (event.getButton() == 0) {
            event.setCanceled(true);
            return;
        }
        if (event.getButton() == 1 && event.getAction() == 1) {
            exit();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!isActive) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (isActive) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (isActive && event.getEntity() == mc.player) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiOverlayEvent.Pre event) {
    }

    public static float zoomMul() {
        return smoothFovMul;
    }

    /** 进镜后的有效垂直 FOV（度），用于密位→像素。 */
    public static float effectiveFovDeg() {
        if (mc.options == null) return 70f * smoothFovMul;
        return (float) (mc.options.fov().get() * smoothFovMul);
    }

    public static float currentMagnification() {
        return currentMag;
    }

    public static String reticle() {
        return reticleId;
    }

    public static int rangeZero() {
        return rangeZero;
    }

    public static float[] milTable() {
        return milTable;
    }

    public static float zeroMil() {
        return CannonScopeBallistics.milAt(milTable, rangeZero);
    }

    public static float getLookYaw() {
        return lookYaw;
    }

    public static float getLookPitch() {
        return lookPitch;
    }

    public static boolean taovSteerEnabled() {
        return taovSteer;
    }

    /** 当前 WASD 舵控灵敏度（°/tick）。 */
    public static float steerSensitivity() {
        return steerSens;
    }

    public static boolean isModern() {
        return modern;
    }

    public static int modernViewMode() {
        return viewMode;
    }

    public static boolean isModernThermal() {
        return modern && isActive && viewMode == VIEW_TIS;
    }

    public static int modernLaseRange() {
        return laseRange;
    }

    /** SCOPE-M1: client game time of the last lase answer; the last good reading (battlesight 200 until one). */
    private static long modernLaseAt = Long.MIN_VALUE / 2;
    private static int modernLastGood = com.yourname.radaraddon.crew.CrewLaser.BATTLESIGHT;

    public static long modernLaseAt() {
        return modernLaseAt;
    }

    public static int modernLastGood() {
        return modernLastGood;
    }

    public static boolean modernLaseHit() {
        return laseHit;
    }

    public static boolean modernReady() {
        return modernReady;
    }
}
