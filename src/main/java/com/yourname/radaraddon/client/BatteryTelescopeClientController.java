package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.network.BatteryTelescopeAimPacket;
import com.yourname.radaraddon.network.BatteryTelescopeFirePacket;
import com.yourname.radaraddon.network.BatteryTelescopeSelectBankPacket;
import com.yourname.radaraddon.network.ExitBatteryTelescopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 炮队镜客户端：自由环视 + 密位零位；视线驱动整链齐转。
 * Ctrl+滚轮调环视灵敏度；退出时记住朝向，重进恢复。
 */
@OnlyIn(Dist.CLIENT)
public final class BatteryTelescopeClientController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final int LOCAL_ENTITY_ID = -880041;
    private static final float MIN_FOV = 0.12f;
    private static final float MAX_FOV = 1.0f;

    private static final float LOOK_SENS_DEFAULT = 1.0f;
    private static final float LOOK_SENS_MIN = 0.001f;
    private static final float LOOK_SENS_MAX = 2.0f;
    /** 滚轮每档倍率（对数调节，才能覆盖 2→0.001） */
    private static final float LOOK_SENS_SCROLL_MUL = 1.25f;
    /** 环视灵敏度（乘在鼠标增量上），跨进退镜保留。 */
    private static float lookSens = LOOK_SENS_DEFAULT;

    /** dim|posLong → [yaw, pitch, fovMul] */
    private static final java.util.concurrent.ConcurrentHashMap<String, float[]> SAVED_LOOK =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean isActive = false;
    public static BlockPos activePos = null;
    public static BlockPos controllerPos = null;

    private static PeriscopeCameraEntity cameraEntity;
    private static float lookYaw, lookPitch;
    private static float targetFovMul = 0.45f;
    private static float smoothFovMul = 1f;
    private static float bodyYaw, bodyPitch;
    private static boolean hasBodyLook;
    private static CameraType savedCameraType = CameraType.FIRST_PERSON;

    private static int rangeZero;
    private static double loadCharge = FireControlSolver.DEFAULT_CHARGE;
    private static double loadGravity = FireControlSolver.DEFAULT_GRAVITY;
    private static double loadDrag = FireControlSolver.DEFAULT_DRAG;
    private static boolean loadQuadratic = FireControlSolver.DEFAULT_QUADRATIC;
    private static String loadLabel = "";
    private static int loadVotes;
    private static float[] milTable = CannonScopeBallistics.buildMilTable(
            loadCharge, loadGravity, loadDrag, loadQuadratic);

    private static boolean lmbHeld;
    private static int fireCooldown;
    private static int syncTick;

    /** 同船炮组门数；数字键 1..n 切换（类似激光吊舱挂架）。 */
    private static java.util.List<Integer> bankGunCounts = java.util.List.of();
    private static int selectedBank = 0;
    private static final boolean[] wasDigitDown = new boolean[9];
    private static int frozenHotbarSlot = 0;
    private static boolean wasGDown;

    private BatteryTelescopeClientController() {}

    public static void registerClientEvents(FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(BatteryTelescopeClientController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(BatteryTelescopeHudRenderer.class);
    }

    public static void enter(BlockPos telescope, BlockPos controller, float facingYaw, float pitch,
                             int savedRangeZero, double charge, double gravity, double drag,
                             boolean quadratic, String label, int votes,
                             java.util.List<Integer> banks, int bankIndex) {
        if (mc.player == null || mc.level == null) return;
        if (isActive) forceExitFromServer();
        if (CannonScopeClientController.isActive) CannonScopeClientController.forceExitFromServer();

        isActive = true;
        activePos = telescope.immutable();
        controllerPos = controller.immutable();
        bankGunCounts = banks != null ? java.util.List.copyOf(banks) : java.util.List.of();
        selectedBank = Math.max(0, Math.min(bankIndex, Math.max(0, bankGunCounts.size() - 1)));
        java.util.Arrays.fill(wasDigitDown, false);
        frozenHotbarSlot = mc.player.getInventory().selected;

        float yaw = facingYaw;
        float pit = Mth.clamp(pitch, -85f, 85f);
        float fov = 0.45f;
        float[] saved = SAVED_LOOK.get(lookKey(activePos));
        if (saved != null && saved.length >= 2) {
            yaw = saved[0];
            pit = Mth.clamp(saved[1], -85f, 85f);
            if (saved.length >= 3) fov = Mth.clamp(saved[2], MIN_FOV, MAX_FOV);
        }
        lookYaw = yaw;
        lookPitch = pit;
        targetFovMul = fov;
        smoothFovMul = fov;

        rangeZero = CannonScopeBallistics.clampRange(savedRangeZero);
        applyLoadout(charge, gravity, drag, quadratic, label, votes);

        bodyYaw = mc.player.getYRot();
        bodyPitch = mc.player.getXRot();
        hasBodyLook = true;
        savedCameraType = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        lmbHeld = true;
        fireCooldown = 10;

        spawnCamera();
        refreshCamera();
        if (cameraEntity != null) mc.setCameraEntity(cameraEntity);
    }

    public static void applyLoadout(double charge, double gravity, double drag,
                                    boolean quadratic, String label, int votes) {
        loadCharge = charge;
        loadGravity = gravity;
        loadDrag = drag;
        loadQuadratic = quadratic;
        loadLabel = label == null ? "" : label;
        loadVotes = votes;
        milTable = CannonScopeBallistics.buildMilTable(loadCharge, loadGravity, loadDrag, loadQuadratic);
    }

    public static void applyBankSync(BlockPos controller, int bankIndex,
                                     java.util.List<Integer> banks,
                                     double charge, double gravity, double drag,
                                     boolean quadratic, String label, int votes) {
        if (controller != null) controllerPos = controller.immutable();
        if (banks != null) bankGunCounts = java.util.List.copyOf(banks);
        selectedBank = Math.max(0, Math.min(bankIndex, Math.max(0, bankGunCounts.size() - 1)));
        applyLoadout(charge, gravity, drag, quadratic, label, votes);
    }

    public static void exit() {
        if (!isActive) return;
        saveLook();
        BlockPos pos = activePos;
        float by = hasBodyLook ? bodyYaw : (mc.player != null ? mc.player.getYRot() : 0f);
        float bp = hasBodyLook ? bodyPitch : (mc.player != null ? mc.player.getXRot() : 0f);
        cleanupLocal();
        if (pos != null && mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(new ExitBatteryTelescopePacket(pos, by, bp));
        }
        if (mc.player != null) {
            mc.player.setYRot(by);
            mc.player.setXRot(bp);
        }
    }

    public static void forceExitFromServer() {
        saveLook();
        cleanupLocal();
    }

    private static void saveLook() {
        if (activePos == null) return;
        SAVED_LOOK.put(lookKey(activePos), new float[]{lookYaw, lookPitch, targetFovMul});
    }

    private static String lookKey(BlockPos pos) {
        String dim = mc.level != null ? mc.level.dimension().location().toString() : "";
        return dim + "|" + pos.asLong();
    }

    private static void cleanupLocal() {
        isActive = false;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        if (mc.options != null) mc.options.setCameraType(savedCameraType);
        activePos = null;
        controllerPos = null;
        hasBodyLook = false;
        loadLabel = "";
        bankGunCounts = java.util.List.of();
        selectedBank = 0;
        java.util.Arrays.fill(wasDigitDown, false);
    }

    private static void spawnCamera() {
        if (mc.level == null) return;
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        cameraEntity = new PeriscopeCameraEntity(mc.level);
        cameraEntity.setId(LOCAL_ENTITY_ID);
        refreshCamera();
        mc.setCameraEntity(cameraEntity);
    }

    private static void refreshCamera() {
        if (cameraEntity == null || activePos == null || mc.level == null) return;
        Vec3 tip = tipWorld();
        cameraEntity.snapTo(tip, lookYaw, lookPitch);
    }

    /** VS 安全：船坞 BlockPos → 世界眼点。 */
    private static Vec3 tipWorld() {
        if (activePos == null || mc.level == null) return Vec3.ZERO;
        Vec3 center = CannonScopeAttachments.blockCenterWorld(mc.level, activePos);
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, activePos);
        if (ship == null) ship = VSCompat.getShipAt(mc.level, activePos);
        Vec3 up = new Vec3(0, 1, 0);
        if (ship != null) {
            Vec3 wu = VS2ReflectionHelper.transformDirectionToWorld(ship, up);
            if (wu != null && wu.lengthSqr() > 1e-8) up = wu.normalize();
        }
        return center.add(up.scale(0.85));
    }

    private static Vec3 lookDir() {
        float yawRad = lookYaw * ((float) Math.PI / 180f);
        float pitchRad = lookPitch * ((float) Math.PI / 180f);
        float cosP = Mth.cos(pitchRad);
        return new Vec3(-Mth.sin(yawRad) * cosP, -Mth.sin(pitchRad), Mth.cos(yawRad) * cosP).normalize();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !isActive) return;
        if (mc.player == null || mc.level == null) {
            forceExitFromServer();
            return;
        }
        if (activePos != null) {
            Vec3 tip = tipWorld();
            if (mc.player.distanceToSqr(tip) > 12 * 12) {
                exit();
                return;
            }
        }

        // 偷鼠标转向：玩家仍会转，立刻写回身体并按灵敏度累加到炮队镜
        float dy = Mth.wrapDegrees(mc.player.getYRot() - bodyYaw);
        float dp = mc.player.getXRot() - bodyPitch;
        if (Math.abs(dy) > 1e-4f || Math.abs(dp) > 1e-4f) {
            lookYaw = Mth.wrapDegrees(lookYaw + dy * lookSens);
            lookPitch = Mth.clamp(lookPitch + dp * lookSens, -85f, 85f);
        }
        mc.player.setYRot(bodyYaw);
        mc.player.setXRot(bodyPitch);
        mc.player.yRotO = bodyYaw;
        mc.player.xRotO = bodyPitch;
        mc.player.yHeadRot = bodyYaw;
        mc.player.yHeadRotO = bodyYaw;

        smoothFovMul = Mth.lerp(0.25f, smoothFovMul, targetFovMul);
        refreshCamera();
        if (cameraEntity != null && mc.getCameraEntity() != cameraEntity) {
            mc.setCameraEntity(cameraEntity);
        }

        if (mc.player != null) {
            mc.player.getInventory().selected = frozenHotbarSlot;
        }

        tickFire();
        tickBankSelect();
        tickMark();
        syncTick++;
        if (syncTick % 2 == 0 && activePos != null && mc.getConnection() != null) {
            Vec3 d = lookDir();
            float elev = (float) CannonScopeBallistics.elevationDeg(
                    loadCharge, loadGravity, loadDrag, loadQuadratic, rangeZero);
            RadarAddonNetwork.sendToServer(new BatteryTelescopeAimPacket(
                    activePos, (float) d.x, (float) d.y, (float) d.z, elev, rangeZero));
        }
    }

    private static void tickBankSelect() {
        if (activePos == null || mc.getConnection() == null) return;
        long win = mc.getWindow().getWindow();
        int n = Math.min(9, bankGunCounts.size());
        for (int i = 0; i < n; i++) {
            int key = GLFW.GLFW_KEY_1 + i;
            boolean down = GLFW.glfwGetKey(win, key) == GLFW.GLFW_PRESS;
            if (down && !wasDigitDown[i] && i != selectedBank) {
                RadarAddonNetwork.sendToServer(new BatteryTelescopeSelectBankPacket(activePos, i));
            }
            wasDigitDown[i] = down;
        }
        for (int i = n; i < wasDigitDown.length; i++) {
            wasDigitDown[i] = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_1 + i) == GLFW.GLFW_PRESS;
        }
    }

    private static void tickFire() {
        if (mc.getConnection() == null) return;
        if (fireCooldown > 0) fireCooldown--;
        long win = mc.getWindow().getWindow();
        boolean down = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        if (down && (!lmbHeld || fireCooldown <= 0)) {
            RadarAddonNetwork.sendToServer(new BatteryTelescopeFirePacket());
            fireCooldown = 4;
        }
        lmbHeld = down;
    }

    private static void tickMark() {
        if (mc.getConnection() == null) return;
        long win = mc.getWindow().getWindow();
        boolean down = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_G) == GLFW.GLFW_PRESS;
        if (down && !wasGDown) {
            Vec3 d = lookDir();
            RadarAddonNetwork.sendToServer(new com.yourname.radaraddon.network.BatteryTelescopeMarkPacket(
                    (float) d.x, (float) d.y, (float) d.z, rangeZero));
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        net.minecraft.network.chat.Component.literal("§a推点 → 射击计算机"), true);
            }
        }
        wasGDown = down;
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
        event.getInput().shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!isActive) return;
        double d = event.getScrollDelta();
        if (d == 0) return;
        if (isCtrlDown()) {
            stepLookSens(d > 0 ? 1 : -1);
        } else if (isXDown()) {
            rangeZero = CannonScopeBallistics.stepRange(rangeZero, d > 0 ? 1 : -1);
        } else {
            float next = targetFovMul * (d > 0 ? 0.9f : 1.1f);
            targetFovMul = Mth.clamp(next, MIN_FOV, MAX_FOV);
        }
        event.setCanceled(true);
    }

    private static void stepLookSens(int dir) {
        float next = dir > 0 ? lookSens * LOOK_SENS_SCROLL_MUL : lookSens / LOOK_SENS_SCROLL_MUL;
        lookSens = Mth.clamp(next, LOOK_SENS_MIN, LOOK_SENS_MAX);
        if (mc.player != null) {
            String shown = lookSens < 0.01f
                    ? String.format("%.3f", lookSens)
                    : String.format("%.2f", lookSens);
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("§a环视灵敏度 ×" + shown), true);
        }
    }

    private static boolean isCtrlDown() {
        long win = mc.getWindow().getWindow();
        return InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT_CONTROL);
    }

    private static boolean isXDown() {
        return InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_X);
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (!isActive) return;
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

    public static float zoomMul() { return smoothFovMul; }

    public static float effectiveFovDeg() {
        if (mc.options == null) return 70f * smoothFovMul;
        return (float) (mc.options.fov().get() * smoothFovMul);
    }

    public static float currentMagnification() {
        return 1f / Math.max(0.12f, smoothFovMul);
    }

    public static String reticle() {
        return CannonScopeSettings.RETICLE_DE_TZF;
    }

    public static int rangeZero() { return rangeZero; }

    public static float[] milTable() { return milTable; }

    public static float zeroMil() {
        return CannonScopeBallistics.milAt(milTable, rangeZero);
    }

    public static String loadLabel() { return loadLabel; }

    public static int loadVotes() { return loadVotes; }

    public static float lookSensitivity() { return lookSens; }

    public static String lookSensitivityLabel() {
        return lookSens < 0.01f ? String.format("%.3f", lookSens) : String.format("%.2f", lookSens);
    }

    public static int selectedBank() { return selectedBank; }

    public static java.util.List<Integer> bankGunCounts() { return bankGunCounts; }

    public static int bankCount() { return bankGunCounts.size(); }
}
