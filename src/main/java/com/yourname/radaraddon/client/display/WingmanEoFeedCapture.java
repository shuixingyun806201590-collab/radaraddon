package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.client.CannonScopeClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.screen.DroneStationScreen;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.wingman.DroneStationMenu;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 站台吊舱画面：偷本帧世界镜头（不嵌套 renderLevel），AFTER_LEVEL blit 小 RT。
 * 独立顶层类，禁止内部类型。不给吊舱发票。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WingmanEoFeedCapture {

	private static final boolean HARD_PIPE = net.minecraftforge.fml.ModList.get().isLoaded("oculus")
			|| net.minecraftforge.fml.ModList.get().isLoaded("iris");

	public static final int FEED_W = 256;
	public static final int FEED_H = 144;
	private static final long CAPTURE_INTERVAL_MS = HARD_PIPE ? 900 : 350;
	private static final long ERROR_COOLDOWN_MS = 5000;
	private static final float FOV_MIN = 12f;
	private static final float FOV_MAX = 70f;
	private static final float SLEW_SENS_MIN = 0.20f;
	private static final float SLEW_SENS_MAX = 3.00f;

	private static final ResourceLocation TEX =
			new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/wingman_eo_feed");

	@Nullable private static TextureTarget feed;
	@Nullable private static PeriscopeCameraEntity camEntity;
	private static boolean textureRegistered;
	private static boolean hasFrame;
	private static boolean capturing;
	private static boolean applyFov;
	private static boolean everyFrame;
	private static long lastCaptureMs;
	private static long pauseUntilMs;
	@Nullable private static Vec3 wantTip;
	private static float wantYaw;
	private static float wantPitch;
	private static float captureFov = 48f;
	private static float slewYaw;
	private static float slewPitch;
	private static boolean followLock = true;
	private static float acHdg;
	private static float acPitch;
	private static float acBank;
	private static float acIas;
	private static float acAlt;
	private static float acX;
	private static float acZ;
	private static boolean hasAcPose;
	private static float bodyYaw;
	private static float bodyPitch;
	private static float slewSensMul = 1.0f;
	@Nullable private static Vec3 stabPoint;
	private static int stabSlewIdle = 8;
	private static final int STAB_SETTLE = 3;
	@Nullable private static String failMsg;
	private static int lastRangeM = -1;
	@Nullable private static Entity savedCam;
	private static boolean savedHide;
	private static long followAfterSeq = -1L;
	private static Vec3 mountForward = new Vec3(0, 0, 1), mountRight = new Vec3(1, 0, 0), mountUp = new Vec3(0, 1, 0);

	private WingmanEoFeedCapture() {}

	public static boolean isCapturing() { return capturing; }
	public static boolean hasFrame() { return hasFrame && colorTextureId() > 0; }
	public static int colorTextureId() { return feed != null ? feed.getColorTextureId() : 0; }

	public static void clear() {
		Minecraft mc = Minecraft.getInstance();
		if (capturing) finishHijack(mc, false);
		wantTip = null;
		hasFrame = false;
		failMsg = null;
		lastRangeM = -1;
		everyFrame = false;
		slewYaw = 0f;
		slewPitch = 0f;
		slewSensMul = 1.0f;
		stabPoint = null;
		stabSlewIdle = 8;
		followLock = true;
		captureFov = 48f;
		hasAcPose = false;
	}

	public static float lookYaw() { return wantYaw; }
	public static float lookPitch() { return wantPitch; }
	public static Vec3 lookDir() { return fromYawPitch(wantYaw, wantPitch); }
	public static float slewSens() { return slewSensMul; }
	public static float fovDeg() { return captureFov; }
	public static int rangeM() { return lastRangeM; }
	public static boolean followLock() { return followLock; }
	public static boolean hasAcPose() { return hasAcPose; }
	public static float acHdg() { return acHdg; }
	public static float acPitch() { return acPitch; }
	public static float acBank() { return acBank; }
	public static float acIas() { return acIas; }
	public static float acAlt() { return acAlt; }
	public static float acX() { return acX; }
	public static float acZ() { return acZ; }
	@Nullable public static String failMsg() { return failMsg; }
	@Nullable public static Vec3 tip() { return wantTip; }

	public static float gimbalYaw() {
		Vec3 look = lookDir();
		return Mth.clamp((float) Math.toDegrees(Math.atan2(-look.dot(mountRight), look.dot(mountForward))),
				-LaserTargetingPodBlockEntity.MAX_YAW, LaserTargetingPodBlockEntity.MAX_YAW);
	}

	public static float gimbalPitch() {
		return Mth.clamp((float) Math.toDegrees(Math.asin(Mth.clamp(-lookDir().dot(mountUp), -1, 1))),
				LaserTargetingPodBlockEntity.MIN_PITCH, LaserTargetingPodBlockEntity.MAX_PITCH);
	}

	public static float zoomMul() {
		return Mth.clamp(captureFov / 70f, 0.05f, 1.0f);
	}

	public static boolean hasStab() {
		return stabPoint != null;
	}

	public static void setStab(@Nullable Vec3 world) {
		stabPoint = world;
		stabSlewIdle = 8;
		if (world != null) followLock = false;
	}

	public static void clearStab() {
		stabPoint = null;
		stabSlewIdle = 8;
	}

	public static float nudgeSlewSens(double scrollDelta) {
		float step = scrollDelta > 0 ? 0.12f : -0.12f;
		slewSensMul = Mth.clamp(slewSensMul + step, SLEW_SENS_MIN, SLEW_SENS_MAX);
		return slewSensMul;
	}

	public static void armFollowLock() {
		slewYaw = gimbalYaw(); slewPitch = gimbalPitch();
		followLock = true;
		followAfterSeq = com.yourname.radaraddon.client.eo.EoClientSession.ready()
				? com.yourname.radaraddon.client.eo.EoClientSession.lastSentSequence() : Long.MAX_VALUE;
		stabPoint = null;
	}

	public static void markTrackRequest(long sequence) { followAfterSeq = sequence; }

	public static void holdLookAsGimbal() {
		followLock = false;
		slewYaw = gimbalYaw();
		slewPitch = gimbalPitch();
	}

	public static void lookDirAsGimbal(Vec3 dir) {
		if (dir == null || dir.lengthSqr() < 1.0e-8) {
			holdLookAsGimbal();
			return;
		}
		Vec3 n = dir.normalize();
		if (stabPoint != null && wantTip != null) {
			double range = Math.max(8.0, stabPoint.distanceTo(wantTip));
			stabPoint = wantTip.add(n.scale(range));
			stabSlewIdle = STAB_SETTLE;
		}
		wantYaw = CannonScopeAim.yawFromLook(n);
		wantPitch = CannonScopeAim.pitchFromLook(n);
		holdLookAsGimbal();
	}

	public static void slewPixels(double dx, double dy, int pipW, int pipH) {
		followLock = false;
		float fov = captureFov;
		float aspect = pipW / Math.max(1f, (float) pipH);
		float sens = slewSensMul;
		float dYaw = (float) (dx / Math.max(1, pipW) * fov * aspect * sens);
		float dPitch = (float) (dy / Math.max(1, pipH) * fov * sens);
		if (stabPoint != null && wantTip != null) {
			Vec3 base = stabPoint.subtract(wantTip);
			double range = Math.max(8.0, base.length());
			if (base.lengthSqr() < 1.0e-8) base = lookDir();
			else base = base.normalize();
			Vec3 next = slewDir(base, dYaw, dPitch);
			stabPoint = wantTip.add(next.scale(range));
			stabSlewIdle = STAB_SETTLE;
			return;
		}
		Vec3 next = slewDir(lookDir(), dYaw, dPitch);
		wantYaw = CannonScopeAim.yawFromLook(next); wantPitch = CannonScopeAim.pitchFromLook(next);
		slewYaw = gimbalYaw(); slewPitch = gimbalPitch();
	}

	private static Vec3 slewDir(Vec3 dir, float dYawDeg, float dPitchDeg) {
		if (dir == null || dir.lengthSqr() < 1.0e-8) dir = new Vec3(0, 0, 1);
		var angles = com.yourname.radaraddon.client.eo.EoCameraMath.slewScreenIntent(
				CannonScopeAim.yawFromLook(dir), CannonScopeAim.pitchFromLook(dir), dYawDeg, dPitchDeg);
		return fromYawPitch((float) angles.yaw(), (float) angles.pitch());
	}

	private static Vec3 rotateAround(Vec3 v, Vec3 axis, float deg) {
		Vec3 a = axis.normalize();
		double rad = Math.toRadians(deg);
		double c = Math.cos(rad);
		double s = Math.sin(rad);
		return v.scale(c).add(a.cross(v).scale(s)).add(a.scale(a.dot(v) * (1.0 - c)));
	}

	public static void zoom(double delta) {
		captureFov *= delta > 0 ? 0.85f : 1.15f;
		captureFov = Mth.clamp(captureFov, FOV_MIN, FOV_MAX);
	}

	public static Vec3 pixelDir(double mx, double my, int x, int y, int w, int h) {
		Vec3 look = fromYawPitch(wantYaw, wantPitch);
		if (w < 2 || h < 2) return look;
		float ndcX = Mth.clamp((float) ((mx - (x + w * 0.5)) / (w * 0.5)), -1f, 1f);
		float ndcY = Mth.clamp((float) (((y + h * 0.5) - my) / (h * 0.5)), -1f, 1f);
		float tan = (float) Math.tan(Math.toRadians(captureFov * 0.5));
		float aspect = w / (float) h;
		Vec3 worldUp = new Vec3(0, 1, 0);
		Vec3 right = look.cross(worldUp);
		if (right.lengthSqr() < 1.0e-8) right = new Vec3(1, 0, 0);
		else right = right.normalize();
		Vec3 up = right.cross(look).normalize();
		Vec3 dir = look.add(right.scale(ndcX * tan * aspect)).add(up.scale(ndcY * tan));
		if (dir.lengthSqr() < 1.0e-8) return look;
		return dir.normalize();
	}

	/** 世界点投到 TGP 画面；出画返回夹边坐标。int[2]=px,py，null=无镜头。 */
	@Nullable
	public static int[] worldToPip(Vec3 world, int x, int y, int w, int h) {
		if (world == null || wantTip == null || w < 2 || h < 2) return null;
		Vec3 look = fromYawPitch(wantYaw, wantPitch);
		Vec3 d = world.subtract(wantTip);
		if (d.lengthSqr() < 1.0e-8) return new int[]{x + w / 2, y + h / 2};
		d = d.normalize();
		Vec3 worldUp = new Vec3(0, 1, 0);
		Vec3 right = look.cross(worldUp);
		if (right.lengthSqr() < 1.0e-8) right = new Vec3(1, 0, 0);
		else right = right.normalize();
		Vec3 up = right.cross(look).normalize();
		float tan = (float) Math.tan(Math.toRadians(captureFov * 0.5));
		float aspect = w / (float) h;
		float ahead = (float) d.dot(look);
		if (ahead < 0.05f) ahead = 0.05f;
		float ndcX = (float) (d.dot(right) / (tan * aspect * ahead));
		float ndcY = (float) (d.dot(up) / (tan * ahead));
		ndcX = Mth.clamp(ndcX, -1.05f, 1.05f);
		ndcY = Mth.clamp(ndcY, -1.05f, 1.05f);
		int px = x + (int) ((ndcX * 0.5f + 0.5f) * w);
		int py = y + (int) ((0.5f - ndcY * 0.5f) * h);
		return new int[]{px, py};
	}

	@Nullable
	public static Vec3 stabWorld() {
		return stabPoint;
	}

	private static Vec3 fromYawPitch(float yawDeg, float pitchDeg) {
		float yaw = (float) Math.toRadians(yawDeg);
		float pitch = (float) Math.toRadians(pitchDeg);
		float cp = Mth.cos(pitch);
		return new Vec3(-Mth.sin(yaw) * cp, -Mth.sin(pitch), Mth.cos(yaw) * cp);
	}

	private static Vec3 gimbalToWorld(float yaw, float pitch) {
		Vec3 local = fromYawPitch(yaw, pitch);
		return mountRight.scale(local.x).add(mountUp.scale(local.y)).add(mountForward.scale(local.z)).normalize();
	}

	/** 无锁沿机头 BODY；有锁朝船。实体不在 NO SIGNAL，无吊舱 NO OPTIC。 */
	public static void pulse(DroneStationMenu menu, float partial, boolean live) {
		everyFrame = live;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || menu == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
			wantTip = null;
			failMsg = null;
			return;
		}
		if (!(mc.screen instanceof DroneStationScreen)) {
			wantTip = null;
			return;
		}
		int sel = menu.selected;
		WingmanStripSnap snap = sel >= 0 && sel < menu.strips.size() ? menu.strips.get(sel) : null;
		if (snap == null || !snap.alive || snap.entityId == 0) {
			failPose("无信号");
			return;
		}
		Entity e = mc.level.getEntity(snap.entityId);
		if (!(e instanceof LoyalWingmanEntity wm) || !wm.isAlive() || wm.getContraption() == null) {
			failPose("无信号");
			return;
		}
		BlockPos local = wm.firstLocalPod();
		if (local == null) {
			failPose("无吊舱");
			return;
		}
		BlockState state = null;
		var info = wm.getContraption().getBlocks().get(local);
		if (info != null) state = info.state();
		Vec3 mount = wm.toCameraGlobal(Vec3.atCenterOf(local), partial);
		var rawPod = wm.getContraption().presentBlockEntities.get(local);
		if (rawPod instanceof LaserTargetingPodBlockEntity mountedPod) {
			Vec3 shift = new Vec3(mountedPod.getShiftX() / 16.0, mountedPod.getShiftY() / 16.0, mountedPod.getShiftZ() / 16.0);
			mount = mount.add(wm.applyRotation(shift, partial));
		}
		Vec3 localForward = state != null && state.hasProperty(com.yourname.radaraddon.block.LaserTargetingPodBlock.FACING)
				? Vec3.atLowerCornerOf(state.getValue(com.yourname.radaraddon.block.LaserTargetingPodBlock.FACING).getNormal())
				: new Vec3(0, 0, 1);
		Vec3 worldFwd = wm.applyRotation(localForward, partial);
		if (worldFwd.lengthSqr() < 1.0e-8) worldFwd = new Vec3(0, 0, 1);
		else worldFwd = worldFwd.normalize();
		mountForward = worldFwd;
		mountRight = wm.applyRotation(new Vec3(0, 1, 0), partial).cross(mountForward).normalize();
		mountUp = mountForward.cross(mountRight).normalize();
		hasAcPose = true;
		acHdg = wm.getYRot();
		acPitch = wm.getXRot();
		acBank = Mth.rotLerp(partial, wm.prevBank, wm.bank);
		acIas = (float) (wm.getDeltaMovement().horizontalDistance() * 20.0);
		acAlt = (float) wm.getY();
		acX = (float) wm.getX();
		acZ = (float) wm.getZ();
		float bodyYawNow = CannonScopeAim.yawFromLook(worldFwd);
		float bodyPitchNow = CannonScopeAim.pitchFromLook(worldFwd);
		bodyYaw = bodyYawNow;
		bodyPitch = bodyPitchNow;
		Vec3 look = gimbalToWorld(slewYaw, slewPitch);
		lastRangeM = -1;
		var observation = com.yourname.radaraddon.client.eo.EoClientSession.state();
		if (followLock && observation != null && observation.pos.equals(menu.getBlockPos())
				&& observation.ackSeq >= followAfterSeq
				&& ("TRACKING".equals(observation.trackState) || "MEMORY".equals(observation.trackState)
				) && observation.target != null) {
			Vec3 observedPoint = observation.aim;
			if (observedPoint != null) {
				look = observedPoint.subtract(mount);
				if (look.lengthSqr() < 1.0e-8) look = worldFwd;
				else look = look.normalize();
				lastRangeM = (int) Math.round(mount.distanceTo(observedPoint));
			}
		}
		boolean stabHold = stabPoint != null;
		if (stabHold) {
			Vec3 d = stabPoint.subtract(mount);
			if (d.lengthSqr() > 1.0e-8) {
				look = d.normalize();
				followLock = false;
			}
		}
		Vec3 tip = EoOptics.opticalTip(state, mount, look, null, worldFwd);
		wantTip = tip;
		wantYaw = CannonScopeAim.yawFromLook(look);
		wantPitch = CannonScopeAim.pitchFromLook(look);
		if (stabPoint != null) {
			if (stabSlewIdle < STAB_SETTLE) {
				stabSlewIdle++;
				if (stabSlewIdle >= STAB_SETTLE) {
					recaptureStab(mc, tip, look);
				}
			} else {
				slewYaw = gimbalYaw();
				slewPitch = gimbalPitch();
			}
		}
		failMsg = null;
	}

	private static void recaptureStab(Minecraft mc, Vec3 tip, Vec3 look) {
		if (mc.level == null || tip == null || look == null || look.lengthSqr() < 1.0e-8) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, tip,
				tip.add(look.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), 0L);
		if (hit != null && !hit.miss()) {
			stabPoint = hit.location();
			return;
		}
		stabPoint = null;
	}

	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		if (applyFov) event.setFOV(captureFov);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
		if (!capturing || wantTip == null) return;
		event.setYaw(wantYaw);
		event.setPitch(wantPitch);
		try {
			var camera = event.getCamera();
			var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
					"setPosition", double.class, double.class, double.class);
			setPos.setAccessible(true);
			setPos.invoke(camera, wantTip.x, wantTip.y, wantTip.z);
			var m = camera.getClass().getMethod("setPositionVS", Vec3.class);
			m.invoke(camera, wantTip);
		} catch (Throwable ignored) {}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRenderTick(TickEvent.RenderTickEvent event) {
		Minecraft mc = Minecraft.getInstance();
		if (event.phase == TickEvent.Phase.END) {
			if (capturing) finishHijack(mc, false);
			return;
		}
		if (event.phase != TickEvent.Phase.START) return;
		if (capturing) finishHijack(mc, false);
		if (!(mc.screen instanceof DroneStationScreen ds)) return;
		if (PeriscopeFeedCapture.isCapturing()
				|| DesignatorFeedCapture.isCapturing()
				|| MissileChaseFeedCapture.isCapturing()
				|| FcrBarrelFeedCapture.isCapturing()
				|| com.yourname.radaraddon.client.PeekCamClient.isCapturing()) return;
		if (MissileChaseCamController.isActive() || CannonScopeClientController.isActive) return;
		if (mc.level == null || mc.player == null || mc.gameRenderer == null) return;
		pulse(ds.getMenu(), event.renderTickTime, ds.isEoFocus() || ds.eoSlewing());
		if (wantTip == null) return;
		if (OptClientSettings.quality() == OptClientSettings.Quality.OFF) {
			failMsg = "GPU关闭";
			return;
		}
		long now = System.currentTimeMillis();
		if (now < pauseUntilMs) return;
		if (!everyFrame && now - lastCaptureMs < CAPTURE_INTERVAL_MS) return;
		beginHijack(mc);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
		if (!capturing) return;
		finishHijack(Minecraft.getInstance(), true);
	}

	private static void beginHijack(Minecraft mc) {
		try {
			ensureFeed(mc);
			ensureCam(mc);
			ensureTexture(mc);
			if (feed == null || camEntity == null || wantTip == null) return;
			savedCam = mc.getCameraEntity();
			savedHide = mc.options.hideGui;
			capturing = true;
			applyFov = true;
			lastCaptureMs = System.currentTimeMillis();
			FeedCaptureEyeFix.beginCapture(mc, "wingman_eo");
			camEntity.snapTo(wantTip, wantYaw, wantPitch);
			mc.setCameraEntity(camEntity);
			mc.options.hideGui = true;
			FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
			forcePose(mc);
		} catch (Throwable t) {
			System.err.println("[radaraddon] wingman eo hijack: " + t.getMessage());
			pauseUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS;
			finishHijack(mc, false);
		}
	}

	private static void finishHijack(Minecraft mc, boolean blit) {
		if (!capturing && savedCam == null) {
			applyFov = false;
			return;
		}
		try {
			if (blit) {
				RenderTarget main = mc.getMainRenderTarget();
				if (main != null) {
					ensureFeed(mc);
					blitToFeed(main);
					hasFrame = true;
					failMsg = null;
				}
			}
		} catch (Throwable t) {
			System.err.println("[radaraddon] wingman eo blit: " + t.getMessage());
			pauseUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS;
		}
		try {
			mc.setCameraEntity(savedCam != null ? savedCam : mc.player);
			mc.options.hideGui = savedHide;
			FeedCaptureEyeFix.restoreAfterCapture(mc, savedCam);
		} catch (Throwable ignored) {}
		savedCam = null;
		applyFov = false;
		capturing = false;
		try {
			RenderTarget main = mc.getMainRenderTarget();
			if (main != null) {
				main.bindWrite(true);
				RenderSystem.viewport(0, 0, main.width, main.height);
			}
		} catch (Throwable ignored) {}
	}


	public static void draw(GuiGraphics g, int x, int y, int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		boolean off = OptClientSettings.quality() == OptClientSettings.Quality.OFF;
		if (!off && failMsg == null && hasFrame() && textureRegistered) {
			com.yourname.radaraddon.client.GuiShaderSafeMesh.blit(g, TEX, x, y, w, h, 0f, 1f, 1f, 0f);
			com.yourname.radaraddon.client.GuiShaderSafeMesh.restoreAfterGuiMesh();
			return;
		}
		g.fill(x, y, x + w, y + h, 0xFF040A06);
		String msg = failMsg;
		if (off) msg = "GPU关闭";
		else if (msg == null || msg.isEmpty()) msg = "搜索中";
		g.drawCenteredString(mc.font, msg, x + w / 2, y + h / 2 - 4, 0xFF668866);
	}

	private static void failPose(String msg) {
		failMsg = msg;
		wantTip = null;
		hasFrame = false;
		lastRangeM = -1;
		hasAcPose = false;
	}

	private static void ensureFeed(Minecraft mc) {
		if (feed == null || feed.width != FEED_W || feed.height != FEED_H) {
			if (feed != null) feed.destroyBuffers();
			feed = new TextureTarget(FEED_W, FEED_H, true, Minecraft.ON_OSX);
			FeedCaptureGlState.afterAuxTargetTouch(mc);
			hasFrame = false;
		}
	}

	private static void ensureTexture(Minecraft mc) {
		if (textureRegistered || mc.getTextureManager() == null) return;
		mc.getTextureManager().register(TEX, new AbstractTexture() {
			@Override public void load(ResourceManager m) {}
			@Override public int getId() {
				int id = colorTextureId();
				return id > 0 ? id : super.getId();
			}
			@Override public void bind() {
				int id = getId();
				if (id > 0) RenderSystem.bindTexture(id);
				else super.bind();
			}
		});
		textureRegistered = true;
	}

	private static void ensureCam(Minecraft mc) {
		if (camEntity == null || camEntity.level() != mc.level) {
			camEntity = new PeriscopeCameraEntity(mc.level);
		}
	}

	private static void blitToFeed(RenderTarget src) {
		if (feed == null || src == null) return;
		int fullW = src.width;
		int fullH = src.height;
		float aspect = FEED_W / (float) FEED_H;
		int vw = fullW;
		int vh = fullH;
		if (fullW / (float) fullH > aspect) vw = Math.round(fullH * aspect);
		else vh = Math.round(fullW / aspect);
		int x0 = (fullW - vw) / 2;
		int y0 = (fullH - vh) / 2;
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, feed.frameBufferId);
		GL30.glBlitFramebuffer(x0, y0, x0 + vw, y0 + vh, 0, 0, FEED_W, FEED_H,
				GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, src.frameBufferId);
	}

	private static void forcePose(Minecraft mc) {
		if (wantTip == null || camEntity == null) return;
		try {
			camEntity.snapTo(wantTip, wantYaw, wantPitch);
			mc.setCameraEntity(camEntity);
			var camera = mc.gameRenderer.getMainCamera();
			var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
					"setPosition", double.class, double.class, double.class);
			setPos.setAccessible(true);
			setPos.invoke(camera, wantTip.x, wantTip.y, wantTip.z);
			var setRot = net.minecraft.client.Camera.class.getDeclaredMethod(
					"setRotation", float.class, float.class);
			setRot.setAccessible(true);
			setRot.invoke(camera, wantYaw, wantPitch);
			FeedCaptureEyeFix.forceEyeHeight(mc, PeriscopeCameraEntity.LENS_EYE);
			try {
				var m = camera.getClass().getMethod("setPositionVS", Vec3.class);
				m.invoke(camera, wantTip);
			} catch (Throwable ignored) {}
		} catch (Throwable ignored) {}
	}
}
