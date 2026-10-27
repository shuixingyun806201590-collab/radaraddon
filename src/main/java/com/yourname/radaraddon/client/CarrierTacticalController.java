package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.CarrierSquadronCommandPacket;
import com.yourname.radaraddon.network.CarrierTacticalCameraMovePacket;
import com.yourname.radaraddon.network.EnterCarrierTacticalPacket;
import com.yourname.radaraddon.network.ExitCarrierTacticalPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 航母战术俯视：中队选中 / 右键盘旋 / 准星出击。
 */
@OnlyIn(Dist.CLIENT)
public final class CarrierTacticalController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final double MOVE_SPEED = 2.8;
    private static final double HEIGHT_CHANGE = 5.0;
    private static final double MIN_H = 80, MAX_H = 900;

    public static boolean active;
    public static BlockPos carrierPos;
    public static double deckY;
    public static double camX, camY, camZ;
    public static float camYaw = -180f;
    public static float camPitch = 88.5f;

    private static double returnX, returnY, returnZ;
    private static float returnYaw, returnPitch;
    private static boolean wasEscDown;
    private static boolean wasLeftDown;
    private static boolean wasRightDown;
    private static final boolean[] wasDigit = new boolean[5];

    /** 相机平滑 */
    private static double smoothX, smoothY, smoothZ;
    private static float enterFade;
    /** 退出后延迟抓鼠，避免按住的点击变成对方块交互 */
    private static boolean pendingGrabMouse;
    private static int exitGuardTicks;
    /** RenderTick 每帧触发：同一 tick 只发一次相机心跳 */
    private static int lastCamSendTick = Integer.MIN_VALUE;

    private CarrierTacticalController() {}

    public static void enter(EnterCarrierTacticalPacket pkt) {
        if (mc.player == null || mc.level == null) return;
        // 退出冷却仅拦“松手误触”回弹；若客户端已不在俯视，允许重新进入（修不同步）
        if (shouldIgnoreEnter() && active) return;
        if (shouldIgnoreEnter() && !active) {
            exitGuardTicks = 0;
        }
        // 已在俯视：只刷新指挥台/HUD，绝不覆盖甲板返回点（否则 ESC 会掉到天上）
        if (active) {
            carrierPos = pkt.carrierPos.immutable();
            deckY = pkt.y;
            CarrierTacticalHud.onEnter(pkt);
            return;
        }
        if (RtsHudRenderer.rtsModeActive) RtsCameraController.exitRtsMode();
        if (DesignatorRtsHudRenderer.rtsModeActive) DesignatorRtsController.exitRtsMode();
        if (MissileChaseCamController.isActive()) MissileChaseCamController.exit();

        active = true;
        pendingGrabMouse = false;
        exitGuardTicks = 0;
        carrierPos = pkt.carrierPos.immutable();
        deckY = pkt.y;

        returnX = mc.player.getX();
        returnY = mc.player.getY();
        returnZ = mc.player.getZ();
        returnYaw = mc.player.getYRot();
        returnPitch = mc.player.getXRot();

        camX = pkt.x;
        camY = pkt.y + 180;
        camZ = pkt.z;
        camYaw = -180f;
        camPitch = 88.5f;
        smoothX = camX;
        smoothY = camY;
        smoothZ = camZ;
        enterFade = 0f;

        applyPlayerCam(true);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(mc.player);
        mc.mouseHandler.releaseMouse();
        if (mc.screen != null) mc.setScreen(null);

        mc.player.getPersistentData().putBoolean("carrier_rts_mode", true);
        // 心跳：仅维持指挥台区块加载，不移动服务端玩家
        RadarAddonNetwork.INSTANCE.sendToServer(
                new CarrierTacticalCameraMovePacket(camX, camY, camZ, camYaw, camPitch));

        CarrierTacticalHud.onEnter(pkt);
    }

    public static void exit() {
        if (!active) return;
        active = false;
        CarrierTacticalHud.onExit();

        // 客户端不按进入时绝对坐标瞎传（船一开就过时，还可能落到船坞/别的航母）。
        // 只发退出包，由服务端按「当前指挥台世界坐标 + 偏移」送回。
        if (mc.player != null) {
            mc.player.getPersistentData().putBoolean("carrier_rts_mode", false);
        }
        RadarAddonNetwork.INSTANCE.sendToServer(
                new ExitCarrierTacticalPacket(0, 0, 0, returnYaw, returnPitch));

        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(mc.player);
        pendingGrabMouse = true;
        exitGuardTicks = 15;
        wasEscDown = false;
        wasLeftDown = true;
        wasRightDown = true;
        carrierPos = null;
        enterFade = 0;
    }

    /** 断线/退档：只清本地状态，不发包（连接已断，重连后不能再劫持相机）。 */
    public static void resetForDisconnect() {
        if (active) {
            active = false;
            CarrierTacticalHud.onExit();
            if (mc.player != null) {
                mc.player.getPersistentData().putBoolean("carrier_rts_mode", false);
                mc.setCameraEntity(mc.player);
            }
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        pendingGrabMouse = false;
        exitGuardTicks = 0;
        wasEscDown = false;
        wasLeftDown = false;
        wasRightDown = false;
        carrierPos = null;
        enterFade = 0;
        lastCamSendTick = Integer.MIN_VALUE;
    }

    /** 退出冷却中忽略服务端再次下发的进入包 */
    public static boolean shouldIgnoreEnter() {
        return exitGuardTicks > 0;
    }

    public static void registerClientEvents() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(CarrierTacticalController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(CarrierTacticalHud.class);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!active) return;
        // 略收 FOV，俯视更「战术图」
        event.setFOV(event.getFOV() * 0.92);
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        if (!active) return;
        // 远雾略拉远，高空看海更通透
        event.setNearPlaneDistance(event.getNearPlaneDistance() * 0.5f);
        event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), 512f));
        event.setCanceled(false);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiOverlayEvent.Pre event) {
        if (!active) return;
        String id = event.getOverlay().id().toString();
        if (!id.equals("minecraft:debug_text") && !id.equals("minecraft:fps_graph")) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (active) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!active) return;
        if (event.getEntity() instanceof AbstractClientPlayer p
                && mc.player != null && p.getUUID().equals(mc.player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton event) {
        if (!active) return;
        if (event.getButton() == 0 || event.getButton() == 1) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (exitGuardTicks > 0 && event.isUseItem()) {
            event.setCanceled(true);
            return;
        }
        if (!active) return;
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
            mc.mouseHandler.releaseMouse();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START || mc.player == null) return;

        if (exitGuardTicks > 0) exitGuardTicks--;

        if (!active) {
            if (pendingGrabMouse) {
                long window = mc.getWindow().getWindow();
                boolean l = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
                boolean r = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
                if (!l && !r) {
                    if (mc.screen == null) mc.mouseHandler.grabMouse();
                    pendingGrabMouse = false;
                }
            }
            return;
        }

        if (enterFade < 1f) enterFade = Math.min(1f, enterFade + 0.08f);

        boolean escDown = GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        if (escDown && !wasEscDown && mc.screen == null) {
            if (CarrierTacticalHud.mergePickMode) {
                CarrierTacticalHud.mergePickMode = false;
            } else {
                exit();
                return;
            }
        }
        wasEscDown = escDown;

        if (mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.releaseMouse();
        if (mc.screen != null) return;

        long window = mc.getWindow().getWindow();
        // 数字键 1-4 选中队
        for (int i = 1; i <= 4; i++) {
            int key = GLFW.GLFW_KEY_1 + (i - 1);
            boolean down = GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS;
            if (down && !wasDigit[i]) CarrierTacticalHud.selectSquad(i);
            wasDigit[i] = down;
        }

        double guiScale = mc.getWindow().getGuiScale();
        int mx = (int) (mc.mouseHandler.xpos() / guiScale);
        int my = (int) (mc.mouseHandler.ypos() / guiScale);

        boolean leftDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean rightDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;

        if (leftDown && !wasLeftDown) handleLeftClick(mx, my);
        if (rightDown && !wasRightDown) handleRightClick(mx, my);
        wasLeftDown = leftDown;
        wasRightDown = rightDown;

        double strafe = 0, forward = 0;
        if (mc.options.keyLeft.isDown()) strafe += 1;
        if (mc.options.keyRight.isDown()) strafe -= 1;
        if (mc.options.keyUp.isDown()) forward += 1;
        if (mc.options.keyDown.isDown()) forward -= 1;
        float yawRad = (float) Math.toRadians(camYaw);
        double moveX = strafe * Math.cos(yawRad) - forward * Math.sin(yawRad);
        double moveZ = forward * Math.cos(yawRad) + strafe * Math.sin(yawRad);
        camX += moveX * MOVE_SPEED;
        camZ += moveZ * MOVE_SPEED;

        // 平滑跟随
        smoothX = Mth.lerp(0.35, smoothX, camX);
        smoothY = Mth.lerp(0.25, smoothY, camY);
        smoothZ = Mth.lerp(0.35, smoothZ, camZ);

        CarrierTacticalHud.cameraPos = new Vec3(smoothX, smoothY, smoothZ);
        CarrierTacticalHud.cameraYaw = camYaw;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !active || mc.player == null) return;
        // 仅客户端挪视角实体；服务端玩家钉在甲板（见 CameraMovePacket）
        applyPlayerCam(false);
        int tick = mc.player.tickCount;
        if (tick % 10 == 0 && tick != lastCamSendTick) {
            lastCamSendTick = tick;
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new CarrierTacticalCameraMovePacket(camX, camY, camZ, camYaw, camPitch));
        }
    }

    /** 供 HUD / 准星使用的平滑相机位置 */
    public static Vec3 sampleCameraPos() {
        return new Vec3(smoothX, smoothY, smoothZ);
    }

    private static void applyPlayerCam(boolean snap) {
        double x = snap ? camX : smoothX;
        double y = snap ? camY : smoothY;
        double z = snap ? camZ : smoothZ;
        mc.player.setPos(x, y - mc.player.getEyeHeight(), z);
        mc.player.setYRot(camYaw);
        mc.player.setXRot(camPitch);
        mc.player.yRotO = camYaw;
        mc.player.xRotO = camPitch;
        mc.player.yHeadRot = camYaw;
        mc.player.yHeadRotO = camYaw;
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!active) return;
        camY += event.getScrollDelta() * HEIGHT_CHANGE;
        camY = Math.max(MIN_H, Math.min(MAX_H, camY));
        event.setCanceled(true);
    }

    private static void handleLeftClick(int mx, int my) {
        if (CarrierTacticalHud.handleHudClick(mx, my)) return;
        int squad = CarrierTacticalHud.findSquadAtScreen(mx, my);
        if (squad > 0) {
            CarrierTacticalHud.selectSquad(squad);
            return;
        }
    }

    private static void handleRightClick(int mx, int my) {
        if (carrierPos == null) return;
        if (CarrierTacticalHud.isOverHud(mx, my)) return;
        Vec3 ground = screenToGround(mx, my);
        if (ground == null) return;
        int sq = CarrierTacticalHud.selectedSquad;
        RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                carrierPos, CarrierSquadronCommandPacket.Action.ORBIT, sq,
                ground.x, ground.y, ground.z, 0, 0));
    }

    /** 出击按钮：准星中心地面；附近有船则由服务端吸附并持续跟踪 */
    public static void fireStrikeAtCrosshair() {
        if (carrierPos == null) return;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        Vec3 ground = screenToGround(sw / 2, sh / 2);
        if (ground == null) {
            ground = new Vec3(camX, deckY, camZ);
        }
        int sq = CarrierTacticalHud.selectedSquad;
        RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                carrierPos, CarrierSquadronCommandPacket.Action.STRIKE, sq,
                ground.x, ground.y, ground.z, 0L, 0));
    }

    public static Vec3 screenToGround(int guiMx, int guiMy) {
        if (mc.level == null) return null;
        double guiScale = mc.getWindow().getGuiScale();
        double mx = guiMx * guiScale;
        double my = guiMy * guiScale;
        double sw = mc.getWindow().getWidth();
        double sh = mc.getWindow().getHeight();
        if (sw < 1 || sh < 1) return null;

        double fovDeg = mc.options.fov().get() * 0.92;
        double fov = Math.toRadians(fovDeg);
        double aspect = sw / sh;
        double nx = (2.0 * mx / sw - 1.0) * Math.tan(fov / 2.0) * aspect;
        double ny = (1.0 - 2.0 * my / sh) * Math.tan(fov / 2.0);

        Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = look.cross(worldUp);
        if (right.lengthSqr() < 1e-8) right = new Vec3(1, 0, 0);
        else right = right.normalize();
        Vec3 up = right.cross(look).normalize();
        Vec3 dir = look.add(right.scale(nx)).add(up.scale(ny)).normalize();

        Vec3 origin = new Vec3(smoothX, smoothY, smoothZ);
        if (Math.abs(dir.y) < 1e-5) return null;
        double t = (deckY - origin.y) / dir.y;
        if (t < 1 || t > 2000) return null;
        return origin.add(dir.scale(t));
    }

    /**
     * 与 {@link #screenToGround} 同一套俯视相机（smooth + camYaw/Pitch + FOV×0.92），
     * 保证中队标签与点击落点对齐；勿用主摄像机矩阵（俯视时易把低空机投到屏幕顶外）。
     */
    public static int[] projectWorldToGui(double wx, double wy, double wz) {
        if (!active) return null;
        double guiScale = mc.getWindow().getGuiScale();
        double sw = mc.getWindow().getWidth();
        double sh = mc.getWindow().getHeight();
        if (sw < 1 || sh < 1 || guiScale < 1e-6) return null;

        double fovDeg = mc.options.fov().get() * 0.92;
        double tanHalf = Math.tan(Math.toRadians(fovDeg) / 2.0);
        double aspect = sw / sh;

        Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = look.cross(worldUp);
        if (right.lengthSqr() < 1e-8) right = new Vec3(1, 0, 0);
        else right = right.normalize();
        Vec3 up = right.cross(look).normalize();

        Vec3 to = new Vec3(wx - smoothX, wy - smoothY, wz - smoothZ);
        double depth = to.dot(look);
        if (depth < 0.5) return null;

        double rx = to.dot(right);
        double ry = to.dot(up);
        double ndcX = rx / (depth * tanHalf * aspect);
        double ndcY = ry / (depth * tanHalf);
        if (Math.abs(ndcX) > 2.5 || Math.abs(ndcY) > 2.5) return null;

        double px = (ndcX + 1.0) * 0.5 * sw;
        double py = (1.0 - ndcY) * 0.5 * sh;
        return new int[]{(int) Math.round(px / guiScale), (int) Math.round(py / guiScale)};
    }
}
