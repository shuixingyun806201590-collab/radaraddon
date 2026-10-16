package com.yourname.radaraddon.client;

import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.network.DesignatorRtsCameraMovePacket;
import com.yourname.radaraddon.network.ExitDesignatorRtsPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;

/**
 * 坐标指示器 RTS：镜头用独立实体，玩家身体留在原船，避免抽搐/卸船/退出错位。
 */
@OnlyIn(Dist.CLIENT)
public class DesignatorRtsController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final double MOVE_SPEED = 2.0;
    private static final double HEIGHT_CHANGE = 2.5;
    private static final double MIN_H = 100, MAX_H = 1000;
    public static final double LOCK_CAM_ALT = 200.0;
    private static final int LOCAL_CAM_ID = -771102;

    public static double camX, camY, camZ;
    public static float camYaw = -180f;
    public static float camPitch = 89f;

    public static BlockPos activeDesignatorPos = null;
    private static long lastSnapShipId = Long.MIN_VALUE;
    private static boolean lastSnapManual = false;
    private static Vec3 lastSnapPos = Vec3.ZERO;

    private static float returnYaw, returnPitch;
    private static boolean wasEscDown = false;
    private static boolean wasLeftDown = false;
    private static boolean wasRightDown = false;
    private static PeriscopeCameraEntity cameraEntity = null;
    private static long lastCamSyncMs = 0;

    public static void enterRtsMode(double px, double py, double pz, float pyaw, BlockPos designatorPos) {
        enterRtsMode(px, py, pz, pyaw, designatorPos, null);
    }

    public static void enterRtsMode(double px, double py, double pz, float pyaw, BlockPos designatorPos,
                                    Vec3 lockFocus) {
        if (mc.player == null || mc.level == null) return;
        DesignatorRtsHudRenderer.rtsModeActive = true;
        activeDesignatorPos = designatorPos;

        // 只记朝向；身体坐标不挪，退出时无需传送回去
        returnYaw = mc.player.getYRot();
        returnPitch = mc.player.getXRot();

        camYaw = -180f;
        camPitch = 89f;
        if (lockFocus != null && lockFocus.lengthSqr() > 0) {
            snapCameraToLock(lockFocus);
        } else {
            camX = px;
            camY = Math.max(MIN_H, Math.min(MAX_H, py + 400));
            camZ = pz;
        }

        if (MissileChaseCamController.isActive()) MissileChaseCamController.exit();
        if (PeriscopeClientController.isActive) PeriscopeClientController.exitPeriscopeMode();

        // 钉死身体朝向，避免 WASD/视角带动玩家转身离船
        mc.player.setYRot(returnYaw);
        mc.player.setXRot(returnPitch);
        mc.player.yRotO = returnYaw;
        mc.player.xRotO = returnPitch;
        mc.player.setDeltaMovement(Vec3.ZERO);

        mc.options.setCameraType(CameraType.FIRST_PERSON);
        spawnCamera();
        mc.mouseHandler.releaseMouse();

        mc.player.getPersistentData().putBoolean("designator_rts_mode", true);
        // 仅通知服务端「在 RTS」，不再传送玩家
        RadarAddonNetwork.sendToServer(new DesignatorRtsCameraMovePacket(camX, camY, camZ, camYaw, camPitch));

        DesignatorRtsHudRenderer.cameraPos = new Vec3(camX, camY, camZ);
        DesignatorRtsHudRenderer.cameraYaw = camYaw;
        lastSnapShipId = Long.MIN_VALUE;
        lastSnapManual = false;
        lastSnapPos = Vec3.ZERO;
        lastCamSyncMs = 0;
    }

    public static void snapCameraToLock(Vec3 focus) {
        if (focus == null || focus.lengthSqr() <= 0) return;
        camX = focus.x;
        camZ = focus.z;
        camY = Math.max(MIN_H, Math.min(MAX_H, focus.y + LOCK_CAM_ALT));
        DesignatorRtsHudRenderer.cameraPos = new Vec3(camX, camY, camZ);
        updateCameraEntity();
    }

    public static void onLockSynced(long shipId, Vec3 pos, boolean manual) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        boolean identityChanged = shipId != lastSnapShipId || manual != lastSnapManual;
        if (!identityChanged) return;
        lastSnapShipId = shipId;
        lastSnapManual = manual;
        if (shipId == 0 && !manual) {
            lastSnapPos = Vec3.ZERO;
            return;
        }
        if (pos == null || pos.lengthSqr() <= 0) return;
        snapCameraToLock(pos);
        lastSnapPos = pos;
    }

    public static void exitRtsMode() {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        DesignatorRtsHudRenderer.rtsModeActive = false;
        activeDesignatorPos = null;

        discardCamera();
        if (mc.player != null) {
            mc.player.setYRot(returnYaw);
            mc.player.setXRot(returnPitch);
            mc.player.yRotO = returnYaw;
            mc.player.xRotO = returnPitch;
            mc.player.yHeadRot = returnYaw;
            mc.player.yHeadRotO = returnYaw;
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.getPersistentData().putBoolean("designator_rts_mode", false);
            // 身体从未离开，传当前真实坐标即可（服务端也不再 teleport）
            RadarAddonNetwork.sendToServer(new ExitDesignatorRtsPacket(
                    mc.player.getX(), mc.player.getY(), mc.player.getZ(), returnYaw, returnPitch));
        }

        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(mc.player);
        if (mc.screen == null) mc.mouseHandler.grabMouse();

        DesignatorRtsHudRenderer.clearData();
        wasEscDown = false;
    }

    /** 断线/退档：只清本地状态，不发包（重连后不能再重生本地相机实体劫持视角）。 */
    public static void resetForDisconnect() {
        boolean was = DesignatorRtsHudRenderer.rtsModeActive;
        DesignatorRtsHudRenderer.rtsModeActive = false;
        activeDesignatorPos = null;
        discardCamera();
        if (was) {
            if (mc.player != null) {
                mc.player.getPersistentData().putBoolean("designator_rts_mode", false);
            }
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            DesignatorRtsHudRenderer.clearData();
        }
        lastSnapShipId = Long.MIN_VALUE;
        lastSnapManual = false;
        lastSnapPos = Vec3.ZERO;
        wasEscDown = false;
        wasLeftDown = false;
        wasRightDown = false;
    }

    private static void spawnCamera() {
        discardCamera();
        if (mc.level == null) return;
        cameraEntity = new PeriscopeCameraEntity(mc.level);
        cameraEntity.setId(LOCAL_CAM_ID);
        cameraEntity.snapTo(new Vec3(camX, camY, camZ), camYaw, camPitch);
        mc.setCameraEntity(cameraEntity);
    }

    private static void updateCameraEntity() {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        if (cameraEntity == null || cameraEntity.level() != mc.level) {
            spawnCamera();
            return;
        }
        cameraEntity.snapTo(new Vec3(camX, camY, camZ), camYaw, camPitch);
        if (mc.getCameraEntity() != cameraEntity) {
            mc.setCameraEntity(cameraEntity);
        }
    }

    private static void discardCamera() {
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        if (mc.player != null) {
            mc.setCameraEntity(mc.player);
        }
    }

    public static void registerClientEvents(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(DesignatorRtsController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(DesignatorRtsHudRenderer.class);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        event.setYaw(camYaw);
        event.setPitch(camPitch);
        trySetPositionVS(event.getCamera(), new Vec3(camX, camY, camZ));
    }

    private static void trySetPositionVS(net.minecraft.client.Camera camera, Vec3 tip) {
        if (camera == null || tip == null) return;
        try {
            Method m = camera.getClass().getMethod("setPositionVS", Vec3.class);
            m.invoke(camera, tip);
            return;
        } catch (Throwable ignored) {}
        try {
            Method m = camera.getClass().getMethod("setPositionVS", double.class, double.class, double.class);
            m.invoke(camera, tip.x, tip.y, tip.z);
            return;
        } catch (Throwable ignored) {}
        try {
            var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                    "setPosition", double.class, double.class, double.class);
            setPos.setAccessible(true);
            setPos.invoke(camera, tip.x, tip.y, tip.z);
        } catch (Throwable ignored) {}
    }

    /** 冻结身体移动/蹲下，WASD 只控镜头 */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        if (event.getEntity() != mc.player) return;
        event.getInput().leftImpulse = 0;
        event.getInput().forwardImpulse = 0;
        event.getInput().jumping = false;
        event.getInput().shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiOverlayEvent.Pre event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        String id = event.getOverlay().id().toString();
        if (!id.equals("minecraft:debug_text") && !id.equals("minecraft:fps_graph")) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (DesignatorRtsHudRenderer.rtsModeActive) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        if (event.getEntity() instanceof AbstractClientPlayer p && mc.player != null
                && p.getUUID().equals(mc.player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        if (event.getButton() == 0 || event.getButton() == 1) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
            mc.mouseHandler.releaseMouse();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive || event.phase != TickEvent.Phase.START || mc.player == null) return;

        boolean escDown = GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        if (escDown && !wasEscDown && mc.screen == null) {
            exitRtsMode();
            return;
        }
        wasEscDown = escDown;

        if (mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.releaseMouse();

        // 身体钉在原位（VS/物理偶发推移时拉回本帧起点无意义；只清速度）
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.setYRot(returnYaw);
        mc.player.setXRot(returnPitch);

        if (mc.screen != null) {
            updateCameraEntity();
            return;
        }

        long window = mc.getWindow().getWindow();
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

        DesignatorRtsHudRenderer.cameraPos = new Vec3(camX, camY, camZ);
        DesignatorRtsHudRenderer.cameraYaw = camYaw;
        updateCameraEntity();

        long now = System.currentTimeMillis();
        if (now - lastCamSyncMs > 500) {
            lastCamSyncMs = now;
            RadarAddonNetwork.sendToServer(new DesignatorRtsCameraMovePacket(camX, camY, camZ, camYaw, camPitch));
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !DesignatorRtsHudRenderer.rtsModeActive) return;
        updateCameraEntity();
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!DesignatorRtsHudRenderer.rtsModeActive) return;
        camY += event.getScrollDelta() * HEIGHT_CHANGE;
        camY = Math.max(MIN_H, Math.min(MAX_H, camY));
        DesignatorRtsHudRenderer.cameraPos = new Vec3(camX, camY, camZ);
        updateCameraEntity();
        event.setCanceled(true);
    }

    private static void handleLeftClick(int mx, int my) {
        if (activeDesignatorPos == null) return;

        int rx = DesignatorRtsRadarLayout.RADAR_X;
        int ry = DesignatorRtsRadarLayout.RADAR_Y;
        int rc = DesignatorRtsRadarLayout.RADAR_CENTER;
        int rs = DesignatorRtsRadarLayout.RADAR_SIZE;
        if (mx >= rx && mx <= rx + rs && my >= ry && my <= ry + rs) {
            int cx = rx + rc, cy = ry + rc;
            double dist = Math.hypot(mx - cx, my - cy);
            if (dist <= rc) {
                long bestShip = DesignatorRtsHudRenderer.findShipAtRadar(mx, my);
                if (bestShip != 0) {
                    RadarAddonNetwork.sendToServer(new com.yourname.radaraddon.network.DesignatorSelectPacket(activeDesignatorPos, bestShip));
                    synchronized (DesignatorRtsHudRenderer.scanResults) {
                        for (var s : DesignatorRtsHudRenderer.scanResults) {
                            if (s.shipId == bestShip) {
                                snapCameraToLock(s.center);
                                lastSnapShipId = bestShip;
                                lastSnapManual = false;
                                lastSnapPos = s.center;
                                break;
                            }
                        }
                    }
                    return;
                }
                Vec3 worldPos = DesignatorRtsRadarLayout.radarToWorld(mx, my, camX, camZ, camY - LOCK_CAM_ALT);
                if (worldPos == null) {
                    worldPos = DesignatorRtsRadarLayout.radarToWorld(mx, my, camX, camZ, 70);
                }
                if (worldPos != null) {
                    // heightOffset=0 → 服务端取表层，与 F 锁定一致
                    RadarAddonNetwork.sendToServer(new com.yourname.radaraddon.network.DesignatorManualTargetPacket(
                            activeDesignatorPos, worldPos.x, worldPos.z, 0.0));
                    double surfaceGuess = worldPos.y; // 仅用于镜头预瞄；真正 Y 由服务端表层决定
                    Vec3 aim = new Vec3(worldPos.x, surfaceGuess, worldPos.z);
                    snapCameraToLock(aim);
                    lastSnapShipId = 0;
                    lastSnapManual = true;
                    lastSnapPos = aim;
                }
            }
        }
    }

    private static void handleRightClick(int mx, int my) {
        if (activeDesignatorPos == null) return;
        RadarAddonNetwork.sendToServer(new com.yourname.radaraddon.network.DesignatorSelectPacket(activeDesignatorPos, 0L));
        lastSnapShipId = 0;
        lastSnapManual = false;
    }
}
