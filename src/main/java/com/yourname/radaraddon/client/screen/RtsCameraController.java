package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.*;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.glfw.GLFW;

/**
 * RTS摄像机控制器——3D俯视模式
 *
 * 鼠标操作：
 * - 左键：选中中队 / 点击起飞按钮
 * - 右键雷达图：给选中中队添加航点
 * - Shift+右键：清除选中中队航点
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/client/RtsCameraController.java
 */
@OnlyIn(Dist.CLIENT)
public class RtsCameraController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final double MOVE_SPEED = 2.0;
    private static final double HEIGHT_CHANGE = 2.5;
    private static final double MIN_H = 100, MAX_H = 1000;

    public static double camX, camY, camZ;
    public static float camYaw = -180f;
    public static float camPitch = 60f; // 60°俯视（90°飞机会投影到屏幕外）

    private static double returnX, returnY, returnZ;
    private static float returnYaw, returnPitch;
    private static boolean wasEscDown = false;
    private static boolean isShiftDown = false;
    private static boolean wasLeftDown = false;
    private static boolean wasRightDown = false;
    /** RenderTick 每帧触发：同一 tick 只发一次相机包 */
    private static int lastCamSendTick = Integer.MIN_VALUE;

    public static void enterRtsMode(double px, double py, double pz, float pyaw) {
        if (mc.player == null || mc.level == null) return;
        RtsHudRenderer.rtsModeActive = true;

        returnX = mc.player.getX(); returnY = mc.player.getY(); returnZ = mc.player.getZ();
        returnYaw = mc.player.getYRot(); returnPitch = mc.player.getXRot();

        camX = px; camY = py + 400; camZ = pz;
        camYaw = -180f; camPitch = 90f;

        mc.player.setPos(camX, camY - mc.player.getEyeHeight(), camZ);
        mc.player.setYRot(camYaw); mc.player.setXRot(camPitch);
        mc.player.yRotO = camYaw; mc.player.xRotO = camPitch;
        mc.player.yHeadRot = camYaw; mc.player.yHeadRotO = camYaw;

        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(mc.player);
        mc.mouseHandler.releaseMouse();

        mc.player.getPersistentData().putBoolean("rts_mode", true);
        RadarAddonNetwork.sendToServer(new RtsCameraMovePacket(camX, camY, camZ, camYaw, camPitch));

        RtsHudRenderer.cameraPos = new Vec3(camX, camY, camZ);
        RtsHudRenderer.cameraYaw = camYaw;
    }

    public static void exitRtsMode() {
        if (!RtsHudRenderer.rtsModeActive) return;
        RtsHudRenderer.rtsModeActive = false;

        double rx = returnX, ry = returnY, rz = returnZ;
        float ryaw = returnYaw, rpitch = returnPitch;

        if (mc.player != null) {
            mc.player.setPos(rx, ry, rz);
            mc.player.setYRot(ryaw); mc.player.setXRot(rpitch);
            mc.player.yRotO = ryaw; mc.player.xRotO = rpitch;
            mc.player.yHeadRot = ryaw; mc.player.yHeadRotO = ryaw;
            mc.player.getPersistentData().putBoolean("rts_mode", false);
        }
        RadarAddonNetwork.sendToServer(new ExitRtsModePacket(rx, ry, rz, ryaw, rpitch));

        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(mc.player);
        if (mc.screen == null) mc.mouseHandler.grabMouse();

        RtsHudRenderer.clearSquadronData();
        wasEscDown = false;
    }

    /** 断线/退档：只清本地状态，不发包（重连后不能再每帧 setPos 劫持玩家）。 */
    public static void resetForDisconnect() {
        if (RtsHudRenderer.rtsModeActive) {
            RtsHudRenderer.rtsModeActive = false;
            if (mc.player != null) {
                mc.player.getPersistentData().putBoolean("rts_mode", false);
                mc.setCameraEntity(mc.player);
            }
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            RtsHudRenderer.clearSquadronData();
        }
        wasEscDown = false;
        wasLeftDown = false;
        wasRightDown = false;
        lastCamSendTick = Integer.MIN_VALUE;
    }

    // ── 事件 ──

    public static void registerClientEvents(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(RtsCameraController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(RtsHudRenderer.class);
    }

    @SubscribeEvent public static void onRenderGui(RenderGuiOverlayEvent.Pre event) {
        if (!RtsHudRenderer.rtsModeActive) return;
        String id = event.getOverlay().id().toString();
        if (!id.equals("minecraft:debug_text") && !id.equals("minecraft:fps_graph")) event.setCanceled(true);
    }

    @SubscribeEvent public static void onRenderHand(RenderHandEvent event) {
        if (RtsHudRenderer.rtsModeActive) event.setCanceled(true);
    }

    @SubscribeEvent public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!RtsHudRenderer.rtsModeActive) return;
        if (event.getEntity() instanceof AbstractClientPlayer p && mc.player != null && p.getUUID().equals(mc.player.getUUID())) {
            event.setCanceled(true);
        }
    }

    // ── 鼠标事件（只做cancel，实际处理在onClientTick中） ──

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton event) {
        if (!RtsHudRenderer.rtsModeActive) return;
        if (event.getButton() == 0 || event.getButton() == 1) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!RtsHudRenderer.rtsModeActive) return;
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
            mc.mouseHandler.releaseMouse();
        }
    }

    // ── ClientTick ──

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!RtsHudRenderer.rtsModeActive || event.phase != TickEvent.Phase.START || mc.player == null) return;

        boolean escDown = GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        if (escDown && !wasEscDown && mc.screen == null) { exitRtsMode(); return; }
        wasEscDown = escDown;

        // 缓存Shift状态（避免在鼠标事件回调中调用GLFW）
        isShiftDown = GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;

        if (mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.releaseMouse();
        if (mc.screen != null) return;

        // 鼠标点击处理（从onMouseButton事件移到这里，避免事件回调卡死）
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

        // WASD
        double dx = 0, dz = 0;
        if (mc.options.keyUp.isDown()) dz -= MOVE_SPEED;
        if (mc.options.keyDown.isDown()) dz += MOVE_SPEED;
        if (mc.options.keyLeft.isDown()) dx -= MOVE_SPEED;
        if (mc.options.keyRight.isDown()) dx += MOVE_SPEED;
        camX += dx; camZ += dz;

        RtsHudRenderer.cameraPos = new Vec3(camX, camY, camZ);
        RtsHudRenderer.cameraYaw = camYaw;
    }

    // ── RenderTick ──

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !RtsHudRenderer.rtsModeActive || mc.player == null) return;
        mc.player.setPos(camX, camY - mc.player.getEyeHeight(), camZ);
        mc.player.setYRot(camYaw); mc.player.setXRot(camPitch);
        mc.player.yRotO = camYaw; mc.player.xRotO = camPitch;
        mc.player.yHeadRot = camYaw; mc.player.yHeadRotO = camYaw;

        int tick = mc.player.tickCount;
        if (tick % 4 == 0 && tick != lastCamSendTick) {
            lastCamSendTick = tick;
            RadarAddonNetwork.sendToServer(new RtsCameraMovePacket(camX, camY, camZ, camYaw, camPitch));
        }
    }

    // ── 滚轮 ──

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!RtsHudRenderer.rtsModeActive) return;
        camY += event.getScrollDelta() * HEIGHT_CHANGE;
        camY = Math.max(MIN_H, Math.min(MAX_H, camY));
        event.setCanceled(true);
    }

    // ── 点击处理 ──

    private static void handleLeftClick(int mx, int my) {
        // 1. 检测起飞按钮
        if (RtsHudRenderer.handleTakeoffClick(mx, my)) return;

        // 2. 检测右侧面板中队选中
        int screenW = mc.getWindow().getGuiScaledWidth();
        int panelX = screenW - 180, panelY = 40;
        synchronized (RtsHudRenderer.clientSquadrons) {
            int y = panelY + 20;
            for (RtsHudRenderer.ClientSquadronData sq : RtsHudRenderer.clientSquadrons) {
                if (mx >= panelX + 5 && mx <= panelX + 165 && my >= y && my <= y + 55) {
                    RtsHudRenderer.selectSquadron(sq.id);
                    RadarAddonNetwork.sendToServer(new SquadronSelectPacket(sq.id));
                    return;
                }
                y += 65;
            }
        }

        // 3. 点击空白取消
        RtsHudRenderer.selectSquadron(null);
        RadarAddonNetwork.sendToServer(new SquadronSelectPacket(null));
    }

    private static void handleRightClick(int mx, int my) {
        if (RtsHudRenderer.selectedSquadronId == null) return;

        if (isShiftDown) {
            // Shift+右键：清除航点
            RadarAddonNetwork.sendToServer(
                    new SquadronCommandPacket(RtsHudRenderer.selectedSquadronId,
                            SquadronCommandPacket.CommandType.CLEAR_WAYPOINTS, 0, 0, 0));
            return;
        }

        // 右键雷达图：添加航点
        int rx = mx - (RADAR_X + 200), ry = my - (40 + 200); // 相对雷达中心
        if (Math.abs(rx) <= 200 && Math.abs(ry) <= 200) {
            // 雷达坐标→世界坐标
            float yawRad = (float) Math.toRadians(-camYaw);
            float fx = -((float) rx / 200f) * 500f;
            float fz = -((float) ry / 200f) * 500f;
            double wx = camX + fx * Math.cos(yawRad) + fz * Math.sin(yawRad);
            double wz = camZ - fx * Math.sin(yawRad) + fz * Math.cos(yawRad);

            RadarAddonNetwork.sendToServer(
                    new SquadronCommandPacket(RtsHudRenderer.selectedSquadronId,
                            SquadronCommandPacket.CommandType.ADD_WAYPOINT,
                            wx, camY, wz));
        } else {
            // 右键屏幕中心前方添加航点
            float yawRad = (float) Math.toRadians(camYaw);
            Vec3 target = new Vec3(camX, camY, camZ).add(
                    new Vec3(-Math.sin(yawRad), 0, Math.cos(yawRad)).scale(100));
            RadarAddonNetwork.sendToServer(
                    new SquadronCommandPacket(RtsHudRenderer.selectedSquadronId,
                            SquadronCommandPacket.CommandType.ADD_WAYPOINT,
                            target.x, target.y, target.z));
        }
    }

    private static final int RADAR_X = 20, RADAR_Y = 40, RADAR_SIZE = 400, RADAR_CENTER = 200;
}