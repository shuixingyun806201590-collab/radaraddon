package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.LimbDriveNetwork;
import com.yourname.radaraddon.limb.LimbTentaclePacket;
import com.yourname.radaraddon.limb.LimbTentacleWheel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * LIMB-10 (user 11-18 「关于轮盘 我们有现成的轮盘系统 直接移植就行」): the tentacle wheel on the radio's commo-rose system
 * (RadioWheelOverlay): opened by LimbTentacleClient on the right button held {@link RadioRoseModel#TAP_TICKS} ticks on a
 * seat; the cursor follows the mouse every frame ({@link #captureMouse}, through the EoMouseInput chain: the view does not
 * move); letting go of the right button orders the sector under the cursor (LimbTentaclePacket), back in the middle = no
 * order; a left click orders too. Sectors: RadioRoseModel#sector (0 at the top, clockwise; the inner ring is the dead
 * middle); drawn with RadioWheelChrome. What the crosshair was on is taken when it opens. No grabMouse / releaseMouse (on a
 * VS ship letting go of GLFW throws the view to the shipyard). No inner records. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LimbTentacleOverlay {
	private static boolean open;
	private static int[] options = new int[0];
	private static int aim, face = -1, entity = -1, hover = -1;
	private static long block;
	private static Vec3 hit = Vec3.ZERO;
	private static double stickX, stickY;
	private static float holdYaw, holdPitch;
	private static long enterAt, lastClickMs;

	private LimbTentacleOverlay() {}

	/** Opens the wheel with these orders on what the crosshair is on (LimbTentacleClient, after its raycast). */
	static void open(Minecraft mc, int[] orders, int aimKind, Vec3 at, long blockPos, int faceId, int entityId) {
		if (mc.player == null) {
			return;
		}
		options = orders.clone();
		aim = aimKind;
		hit = at;
		block = blockPos;
		face = faceId;
		entity = entityId;
		stickX = 0.0;
		stickY = 0.0;
		hover = -1;
		holdYaw = mc.player.getYRot();
		holdPitch = mc.player.getXRot();
		enterAt = Util.getMillis();
		open = true;
	}

	public static boolean isOpen() {
		return open;
	}

	/** The orders on the wheel now (clockwise from the top). */
	public static int[] options() {
		return options.clone();
	}

	/** What the crosshair was on when it opened (LimbTentacleWheel AIM_*). */
	public static int aim() {
		return aim;
	}

	/**
	 * The cursor onto order {@code order}'s sector (its middle, half way out the ring) as the mouse would put it; false when
	 * the wheel is shut or does not offer it. Public: the real-game test picks with it, then lets go of the right button.
	 */
	public static boolean pointAt(int order) {
		Minecraft mc = Minecraft.getInstance();
		int n = options.length;
		for (int i = 0; open && i < n; i++) {
			if (options[i] == order) {
				int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
				double a = -Math.PI / 2 + (i + 0.5) * (Math.PI * 2 / n), r = (wheelInner(w, h) + wheelOuter(w, h)) * 0.5;
				stickX = Math.cos(a) * r;
				stickY = Math.sin(a) * r;
				return true;
			}
		}
		return false;
	}

	/** The wheel open: the mouse's turn only moves the cursor (EoMouseInput chain), the view stays. */
	public static boolean captureMouse(double dYawDeg, double dPitchDeg) {
		if (!open) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null) {
			return true;
		}
		double cap = Math.min(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()) * RadioRoseModel.CURSOR_CAP;
		double[] c = RadioRoseModel.cursor(stickX, stickY, dYawDeg, dPitchDeg, cap);
		stickX = c[0];
		stickY = c[1];
		return true;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onMouse(InputEvent.MouseButton.Pre e) {
		if (!open) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			if (e.getAction() == GLFW.GLFW_RELEASE) {
				release(mc);   // not cancelled: the use key lets go as well
			}
			return;
		}
		if (e.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			return;
		}
		e.setCanceled(true);   // no attack while the wheel is open
		long now = Util.getMillis();
		if (e.getAction() != GLFW.GLFW_PRESS || now - lastClickMs < 80L) {
			return;
		}
		lastClickMs = now;
		pick(mc);
		if (hover >= 0) {
			release(mc);
		}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !open) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen != null || !LimbTentacleClient.seated(mc)) {
			close();
			return;
		}
		if (!mc.options.keyUse.isDown()) {
			release(mc);   // the right button let go without a mouse event reaching here (focus lost, a key mapping set)
			return;
		}
		driveFreeze(mc);
	}

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent e) {
		if (open && e.phase == TickEvent.Phase.START) {
			pinLook(Minecraft.getInstance());
		}
	}

	@SubscribeEvent
	public static void onHud(RenderGuiOverlayEvent.Post e) {
		if (!open || e.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		GuiGraphics g = e.getGuiGraphics();
		Font font = mc.font;
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
		int cx = w / 2, cy = h / 2;
		pick(mc);
		float t = enterT();
		float s = 0.86F + 0.14F * t;
		g.pose().pushPose();
		g.pose().translate(cx, cy, 0);
		g.pose().scale(s, s, 1F);
		g.pose().translate(-cx, -cy, 0);
		drawWheel(g, font, cx, cy, w, h, t);
		String head = hover >= 0 ? label(options[hover]) : Component.translatable("message.radaraddon.limb_tentacle.aim." + aim).getString();
		String hint = hover >= 0 ? Component.translatable("message.radaraddon.limb_tentacle.hint.release").getString()
				: Component.translatable("message.radaraddon.limb_tentacle.hint.cancel", Math.round(mc.player.getEyePosition().distanceTo(hit))).getString();
		int boxW = Math.max(font.width(head), font.width(hint)) + 16;
		g.fill(cx - boxW / 2, cy - 16, cx + boxW / 2, cy + 18, withAlpha(0xAA000000, t));
		g.drawCenteredString(font, head, cx, cy - 12, withAlpha(hover >= 0 ? 0xFFFFFFFF : 0xFFC8C8C8, t));
		g.drawCenteredString(font, hint, cx, cy + 2, withAlpha(hover >= 0 ? 0xFFFFFFFF : 0xFF888888, t));
		g.pose().popPose();
		g.drawCenteredString(font, Component.translatable("message.radaraddon.limb_tentacle.hint.foot").getString(), cx, cy + wheelOuter(w, h) + 8,
				withAlpha(0xFF888888, t));
	}

	private static void drawWheel(GuiGraphics g, Font font, int cx, int cy, int w, int h, float fade) {
		int n = Math.max(1, options.length);
		float outer = wheelOuter(w, h), inner = wheelInner(w, h);
		RadioWheelChrome.annulus(g, cx, cy, inner, outer, withAlpha(0x66000000, fade));
		if (hover >= 0) {
			double a0 = -Math.PI / 2 + hover * (Math.PI * 2 / n), a1 = a0 + Math.PI * 2 / n;
			RadioWheelChrome.wedge(g, cx, cy, inner, outer, a0, a1, withAlpha(0x99FFFFFF, fade));
			RadioWheelChrome.spoke(g, cx, cy, inner, outer, a0, withAlpha(0xCCFFFFFF, fade));
			RadioWheelChrome.spoke(g, cx, cy, inner, outer, a1, withAlpha(0xCCFFFFFF, fade));
		}
		RadioWheelChrome.ring(g, cx, cy, outer, 1.4F, withAlpha(0x88FFFFFF, fade));
		RadioWheelChrome.ring(g, cx, cy, inner, 1.4F, withAlpha(0x66FFFFFF, fade));
		for (int i = 0; i < n; i++) {
			RadioWheelChrome.spoke(g, cx, cy, inner, outer, -Math.PI / 2 + i * (Math.PI * 2 / n), withAlpha(i == hover ? 0xAAFFFFFF : 0x44FFFFFF, fade));
		}
		GuiShaderSafeMesh.restoreAfterGuiMesh();
		g.flush();
		float r = (inner + outer) * 0.5F;
		for (int i = 0; i < options.length; i++) {
			double a = -Math.PI / 2 + (i + 0.5) * (Math.PI * 2 / n);
			int lx = cx + (int) (Math.cos(a) * r), ly = cy + (int) (Math.sin(a) * r);
			boolean hi = i == hover;
			String l = label(options[i]);
			int tw = font.width(l);
			g.fill(lx - tw / 2 - 4, ly - 1, lx + tw / 2 + 4, ly + 11, withAlpha(hi ? 0xCC000000 : 0x66000000, fade));
			if (hi) {
				g.fill(lx - tw / 2 - 4, ly - 1, lx + tw / 2 + 4, ly, withAlpha(0xFFFFFFFF, fade));
				g.fill(lx - tw / 2 - 4, ly + 10, lx + tw / 2 + 4, ly + 11, withAlpha(0xFFFFFFFF, fade));
			}
			g.drawCenteredString(font, l, lx, ly, withAlpha(hi ? 0xFFFFFFFF : 0xFFB8B8B8, fade));
		}
		int px = cx + (int) Math.round(stickX), py = cy + (int) Math.round(stickY);
		g.fill(px - 3, py - 3, px + 4, py + 4, withAlpha(0xCCFFFFFF, fade));
		g.fill(px - 1, py - 1, px + 2, py + 2, withAlpha(0xFF000000, fade));
	}

	private static String label(int order) {
		return Component.translatable("message.radaraddon.limb_tentacle.act." + LimbTentacleWheel.KEYS[order]).getString();
	}

	/** The sector under the cursor (-1: the dead middle). */
	private static void pick(Minecraft mc) {
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
		hover = RadioRoseModel.sector(stickX, stickY, options.length, wheelInner(w, h));
	}

	/** Lets go: the order under the cursor to the server (none in the middle), then shut. */
	private static void release(Minecraft mc) {
		pick(mc);
		if (hover >= 0 && hover < options.length) {
			LimbDriveNetwork.CHANNEL.sendToServer(new LimbTentaclePacket(options[hover], aim, hit.x, hit.y, hit.z, block, face, entity));
			if (mc.getSoundManager() != null) {
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15F));
			}
		}
		close();
	}

	private static void close() {
		open = false;
		hover = -1;
		// GLFW's mouse was never let go: no grabMouse
	}

	private static void pinLook(Minecraft mc) {
		if (mc.player == null) {
			return;
		}
		mc.player.setYRot(holdYaw);
		mc.player.setXRot(holdPitch);
		mc.player.yRotO = holdYaw;
		mc.player.xRotO = holdPitch;
		mc.player.yHeadRot = holdYaw;
		mc.player.yHeadRotO = holdYaw;
	}

	/** Back-up: when the mouse was not eaten by captureMouse (another mod's MouseHandler), the view's turn pushes the cursor. */
	private static void driveFreeze(Minecraft mc) {
		float dyaw = mc.player.getYRot() - holdYaw, dpitch = mc.player.getXRot() - holdPitch;
		pinLook(mc);
		if (dyaw == 0F && dpitch == 0F) {
			return;
		}
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
		double[] c = RadioRoseModel.cursor(stickX, stickY, dyaw, dpitch, Math.min(w, h) * RadioRoseModel.CURSOR_CAP);
		stickX = c[0];
		stickY = c[1];
	}

	private static int wheelOuter(int w, int h) {
		return (int) (Math.min(w, h) * 0.40);
	}

	private static int wheelInner(int w, int h) {
		return (int) (Math.min(w, h) * 0.18);
	}

	private static float enterT() {
		float t = Mth.clamp((Util.getMillis() - enterAt) / (float) RadioRoseModel.ENTER_MS, 0F, 1F);
		return 1F - (1F - t) * (1F - t);
	}

	private static int withAlpha(int argb, float fade) {
		int a = Mth.clamp((int) (((argb >>> 24) & 255) * Mth.clamp(fade, 0F, 1F)), 0, 255);
		return (a << 24) | (argb & 0x00FFFFFF);
	}
}
