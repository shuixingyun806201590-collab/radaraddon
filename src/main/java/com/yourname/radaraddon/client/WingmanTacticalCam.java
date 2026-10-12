package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.WingmanTacticalClickPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanBehaviorKind;
import com.yourname.radaraddon.wingman.WingmanMode;
import com.yourname.radaraddon.wingman.WingmanOrbit;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;

/**
 * 僚机战术俯视：点地盘旋、点舰前出。不挪服务端玩家。相机锚船体。
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class WingmanTacticalCam {

	private static final Minecraft mc = Minecraft.getInstance();
	private static final double MOVE = 2.6;
	private static final double MIN_H = 40, MAX_H = 420;

	public static boolean active;
	public static BlockPos stationPos;
	public static double camX, camY, camZ;
	public static float camYaw = -180f;
	public static float camPitch = 88.5f;
	public static Vec3 lastOrbit;
	private static double smoothX, smoothY, smoothZ;
	private static Vec3 lastStationWorld;
	private static boolean wasEsc;

	private WingmanTacticalCam() {}

	public static void enter(BlockPos station) {
		if (mc.player == null || mc.level == null || station == null) return;
		if (CarrierTacticalController.active) return;
		active = true;
		stationPos = station.immutable();
		Vec3 w = worldOf(station);
		lastStationWorld = w;
		camX = w.x;
		camY = w.y + 90.0;
		camZ = w.z;
		smoothX = camX;
		smoothY = camY;
		smoothZ = camZ;
		camYaw = -180f;
		camPitch = 88.5f;
		lastOrbit = null;
		mc.options.hideGui = false;
	}

	public static void exit() {
		active = false;
		stationPos = null;
		lastOrbit = null;
		lastStationWorld = null;
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		try {
			exit();
			WingmanHudClient.clear();
		} catch (Throwable ignored) {
		}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !active || mc.player == null) return;
		long win = mc.getWindow().getWindow();
		boolean esc = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
		if (esc && !wasEsc) exit();
		wasEsc = esc;
		if (!active) return;
		if (stationPos != null) {
			Vec3 now = worldOf(stationPos);
			if (lastStationWorld != null) {
				camX += now.x - lastStationWorld.x;
				camY += now.y - lastStationWorld.y;
				camZ += now.z - lastStationWorld.z;
			}
			lastStationWorld = now;
		}
		double dx = 0, dz = 0;
		if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_W) == GLFW.GLFW_PRESS) dz -= 1;
		if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_S) == GLFW.GLFW_PRESS) dz += 1;
		if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_A) == GLFW.GLFW_PRESS) dx -= 1;
		if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_D) == GLFW.GLFW_PRESS) dx += 1;
		camX += dx * MOVE;
		camZ += dz * MOVE;
		smoothX = Mth.lerp(0.35, smoothX, camX);
		smoothY = Mth.lerp(0.25, smoothY, camY);
		smoothZ = Mth.lerp(0.35, smoothZ, camZ);
	}

	@SubscribeEvent
	public static void onScroll(InputEvent.MouseScrollingEvent event) {
		if (!active) return;
		camY += event.getScrollDelta() * 6.0;
		camY = Math.max(MIN_H, Math.min(MAX_H, camY));
		event.setCanceled(true);
	}

	@SubscribeEvent
	public static void onMouse(InputEvent.MouseButton.Pre event) {
		if (!active || mc.player == null) return;
		boolean lmb = event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && event.getAction() == GLFW.GLFW_PRESS;
		boolean rmb = event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && event.getAction() == GLFW.GLFW_PRESS;
		if (!lmb && !rmb) return;
		event.setCanceled(true);
		int mx = (int) (mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
		int my = (int) (mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / Math.max(1, mc.getWindow().getScreenHeight()));
		Vec3 ground = screenToGround(mx, my);
		if (ground == null || stationPos == null) return;
		if (lmb) lastOrbit = ground;
		RadarAddonNetwork.INSTANCE.sendToServer(new WingmanTacticalClickPacket(
				stationPos, ground.x, ground.y, ground.z, rmb));
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
		if (!active) return;
		event.setYaw(camYaw);
		event.setPitch(camPitch);
		trySetPos(event.getCamera(), new Vec3(smoothX, smoothY, smoothZ));
	}

	@SubscribeEvent
	public static void onHud(RenderGuiOverlayEvent.Post event) {
		if (!active || mc.font == null || mc.level == null) return;
		var g = event.getGuiGraphics();
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		g.drawString(mc.font, "僚机俯视  WASD移动  滚轮高度  左键盘旋  右键前出  ESC退出",
				8, 8, 0xFF50E0FF, false);
		g.fill(sw / 2 - 4, sh / 2, sw / 2 + 5, sh / 2 + 1, 0xFF50E0FF);
		g.fill(sw / 2, sh / 2 - 4, sw / 2 + 1, sh / 2 + 5, 0xFF50E0FF);
		paintAircraft(g, sw, sh);
		paintOrbitHud(g, sw, sh);
		paintStrip(g, sw, sh);
	}

	private static void paintAircraft(GuiGraphics g, int sw, int sh) {
		int n = 0;
		for (LoyalWingmanEntity wm : mc.level.getEntitiesOfClass(LoyalWingmanEntity.class,
				mc.player.getBoundingBox().inflate(400), e -> e != null && e.isAlive())) {
			if (n++ > 12) break;
			int[] xy = project(wm.position());
			if (xy == null) continue;
			boolean sel = wm.getId() == WingmanHudClient.selectedEntityId;
			int col = sel ? 0xFFFFD060 : 0xFF50E0FF;
			diamond(g, xy[0], xy[1], sel ? 7 : 5, col);
			if (sel) {
				g.fill(xy[0] - 9, xy[1] - 9, xy[0] + 10, xy[1] - 8, col);
				g.fill(xy[0] - 9, xy[1] + 8, xy[0] + 10, xy[1] + 9, col);
				g.fill(xy[0] - 9, xy[1] - 9, xy[0] - 8, xy[1] + 9, col);
				g.fill(xy[0] + 8, xy[1] - 9, xy[0] + 9, xy[1] + 9, col);
			}
			g.drawString(mc.font, String.valueOf(wm.slotIndex + 1), xy[0] + 8, xy[1] - 4, col, false);
		}
	}

	private static void paintOrbitHud(GuiGraphics g, int sw, int sh) {
		if (lastOrbit == null) return;
		int[] prev = null;
		int segs = 48;
		for (int i = 0; i <= segs; i++) {
			double a = i * (Math.PI * 2.0 / segs);
			Vec3 q = new Vec3(lastOrbit.x + Math.cos(a) * WingmanOrbit.RADIUS,
					lastOrbit.y + WingmanOrbit.HEIGHT,
					lastOrbit.z + Math.sin(a) * WingmanOrbit.RADIUS);
			int[] xy = project(q);
			if (xy != null && prev != null) {
				g.fill(Math.min(prev[0], xy[0]), Math.min(prev[1], xy[1]),
						Math.max(prev[0], xy[0]) + 1, Math.max(prev[1], xy[1]) + 1, 0x8850E0FF);
			}
			prev = xy;
		}
	}

	private static void paintStrip(GuiGraphics g, int sw, int sh) {
		WingmanStripSnap snap = null;
		if (WingmanHudClient.strips != null && !WingmanHudClient.strips.isEmpty()) {
			int i = Math.floorMod(WingmanHudClient.selected, WingmanHudClient.strips.size());
			snap = WingmanHudClient.strips.get(i);
		}
		String line;
		if (snap != null && snap.alive) {
			line = String.format("IAS %.0f  ALT %.0f  HDG %03.0f  %s  %s",
					(double) snap.ias, (double) snap.alt, (double) snap.hdg,
					WingmanMode.byOrdinal(snap.modeOrd).labelZh(),
					WingmanBehaviorKind.byOrdinal(snap.behaviorOrd).labelZh());
		} else {
			line = "IAS --  ALT --  MODE --";
		}
		int y = sh - 16;
		g.fill(0, y - 4, sw, sh, 0xCC101820);
		g.drawString(mc.font, line, 8, y, 0xFF50E0FF, false);
	}

	private static void diamond(GuiGraphics g, int x, int y, int r, int col) {
		g.fill(x - 1, y - r, x + 2, y + r + 1, col);
		g.fill(x - r, y - 1, x + r + 1, y + 2, col);
	}

	private static int[] project(Vec3 world) {
		if (world == null) return null;
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		int[] p = HudWorldProjector.projectOnScreen(mc, world, sw, sh);
		if (p != null) return p;
		return projectNadir(world, sw, sh);
	}

	private static int[] projectNadir(Vec3 world, int sw, int sh) {
		Vec3 origin = new Vec3(smoothX, smoothY, smoothZ);
		Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
		Vec3 worldUp = new Vec3(0, 1, 0);
		Vec3 right = look.cross(worldUp);
		if (right.lengthSqr() < 1.0e-8) right = new Vec3(1, 0, 0);
		else right = right.normalize();
		Vec3 up = right.cross(look).normalize();
		Vec3 to = world.subtract(origin);
		double depth = to.dot(look);
		if (depth < 1.0) return null;
		double fov = Math.toRadians(mc.options.fov().get() * 0.92);
		double tan = Math.tan(fov / 2.0);
		double aspect = (double) sw / Math.max(1, sh);
		double nx = to.dot(right) / depth / (tan * aspect);
		double ny = to.dot(up) / depth / tan;
		int gx = (int) ((nx * 0.5 + 0.5) * sw);
		int gy = (int) ((0.5 - ny * 0.5) * sh);
		if (gx < -40 || gy < -40 || gx > sw + 40 || gy > sh + 40) return null;
		return new int[]{gx, gy};
	}

	private static void trySetPos(Camera camera, Vec3 tip) {
		if (camera == null || tip == null) return;
		try {
			Method m = camera.getClass().getMethod("setPositionVS", Vec3.class);
			m.invoke(camera, tip);
			return;
		} catch (Throwable ignored) {}
		try {
			var setPos = Camera.class.getDeclaredMethod("setPosition", double.class, double.class, double.class);
			setPos.setAccessible(true);
			setPos.invoke(camera, tip.x, tip.y, tip.z);
		} catch (Throwable ignored) {}
	}

	public static Vec3 screenToGround(int guiMx, int guiMy) {
		if (mc.level == null) return null;
		double guiScale = mc.getWindow().getGuiScale();
		double mx = guiMx * guiScale;
		double my = guiMy * guiScale;
		double sw = mc.getWindow().getWidth();
		double sh = mc.getWindow().getHeight();
		if (sw < 1 || sh < 1) return null;
		double fov = Math.toRadians(mc.options.fov().get() * 0.92);
		double aspect = sw / sh;
		double nx = (2.0 * mx / sw - 1.0) * Math.tan(fov / 2.0) * aspect;
		double ny = (1.0 - 2.0 * my / sh) * Math.tan(fov / 2.0);
		Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
		Vec3 worldUp = new Vec3(0, 1, 0);
		Vec3 right = look.cross(worldUp);
		if (right.lengthSqr() < 1.0e-8) right = new Vec3(0, 0, 1);
		else right = right.normalize();
		Vec3 up = right.cross(look).normalize();
		Vec3 dir = look.add(right.scale(nx)).add(up.scale(ny)).normalize();
		Vec3 origin = new Vec3(smoothX, smoothY, smoothZ);
		if (Math.abs(dir.y) < 1.0e-5) return null;
		double deckY = origin.y - 90.0;
		if (stationPos != null) {
			Vec3 w = worldOf(stationPos);
			deckY = w.y;
		}
		double t = (deckY - origin.y) / dir.y;
		if (t < 1 || t > 2500) return null;
		return origin.add(dir.scale(t));
	}

	private static Vec3 worldOf(BlockPos p) {
		if (mc.level == null || p == null) return Vec3.ZERO;
		Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, p);
		if (ship != null) {
			Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
			if (w != null) return w;
		}
		return Vec3.atCenterOf(p);
	}
}
