package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * 登陆仓仓内镜头：自由环视、坐垫上可见身体、FOV/抖动。顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class NavalLandingPodCabinClient {

	public static final int PHASE_TUBE = 0;
	public static final int PHASE_FLY = 1;
	public static final int PHASE_LAND = 2;

	private static final float FOV_TUBE = 52.0f;
	private static final float FOV_FLY = 62.0f;
	private static final float FOV_LAND = 68.0f;
	private static final int MUZZLE_TICKS = 6;
	private static final int LAND_TICKS = 10;
	private static final float ROLL_MAX = 8.0f;

	private static boolean camForced;
	private static CameraType savedCam = CameraType.FIRST_PERSON;
	private static int lastPodId = -1;
	private static int lastPhase = -1;
	private static int muzzleLeft;
	private static int landLeft;
	private static Vec3 lastVel = Vec3.ZERO;
	private static float gLoad;
	private static float gRoll;
	private static float headingDeg;
	private static float altitude;
	private static float vsMps;
	private static float speedMps;
	private static boolean impactWarn;
	private static float lookYaw;
	private static float lookPitch;
	private static boolean savedHead = true;
	private static boolean savedHat = true;
	private static boolean hidHead;

	private NavalLandingPodCabinClient() {}

	@Nullable
	public static NavalLandingPodProjectile pod() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return null;
		}
		Entity v = mc.player.getVehicle();
		return v instanceof NavalLandingPodProjectile p ? p : null;
	}

	public static boolean inside() {
		return pod() != null;
	}

	public static boolean hideOwnShell(@Nullable NavalLandingPodProjectile entity) {
		return false;
	}

	public static boolean showOwnBody() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.options == null || !inside()) {
			return false;
		}
		return mc.options.getCameraType() == CameraType.FIRST_PERSON;
	}

	public static int phase() {
		return phase(pod());
	}

	/** Reuse an already resolved pod during the same HUD/camera callback. */
	public static int phase(@Nullable NavalLandingPodProjectile p) {
		if (p == null) {
			return PHASE_FLY;
		}
		if (p.isCradled()) {
			return PHASE_LAND;
		}
		if (p.isLanded()) {
			return PHASE_LAND;
		}
		return PHASE_FLY;
	}

	public static float headingDeg() {
		return headingDeg;
	}

	public static float altitude() {
		return altitude;
	}

	public static float vsMps() {
		return vsMps;
	}

	public static float speedMps() {
		return speedMps;
	}

	public static float gLoad() {
		return gLoad;
	}

	public static boolean impactWarn() {
		return impactWarn;
	}

	public static float lookYaw() {
		return lookYaw;
	}

	public static float lookPitch() {
		return lookPitch;
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		updateForceCam(mc);
		tickState(mc);
	}

	@SubscribeEvent
	public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		NavalLandingPodProjectile p = pod();
		if (player == null || p == null) {
			return;
		}
		float pt = (float) event.getPartialTick();
		float podYaw = Mth.rotLerp(pt, p.yRotO, p.getYRot());
		lookYaw = Mth.wrapDegrees(player.getYRot() - podYaw);
		lookPitch = player.getXRot();
		player.yHeadRot = player.getYRot();

		float shake = rumble(p, pt);
		float punchPitch = 0.0f;
		if (muzzleLeft > 0) {
			float k = (muzzleLeft - pt) / MUZZLE_TICKS;
			k = Mth.clamp(k, 0.0f, 1.0f);
			punchPitch = -7.0f * k * k;
			shake += 2.4f * k;
		}
		if (landLeft > 0) {
			float k = (landLeft - pt) / LAND_TICKS;
			k = Mth.clamp(k, 0.0f, 1.0f);
			punchPitch += 5.5f * k;
			shake += 3.2f * k;
		}
		float t = (p.tickCount + pt) * 0.73f;
		event.setYaw(player.getViewYRot(pt) + Mth.sin(t * 11.3f) * shake * 0.16f);
		event.setPitch(player.getViewXRot(pt) + punchPitch + Mth.sin(t * 13.1f) * shake * 0.13f);
		event.setRoll(Mth.clamp(gRoll, -ROLL_MAX, ROLL_MAX) + Mth.sin(t * 7.7f) * shake * 0.22f);
	}

	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		if (!inside()) {
			return;
		}
		float base = switch (phase()) {
			case PHASE_TUBE -> FOV_TUBE;
			case PHASE_LAND -> FOV_LAND;
			default -> FOV_FLY;
		};
		float pt = (float) event.getPartialTick();
		if (muzzleLeft > 0) {
			float k = Mth.clamp((muzzleLeft - pt) / MUZZLE_TICKS, 0.0f, 1.0f);
			base += 8.0f * k;
		}
		if (landLeft > 0) {
			float k = Mth.clamp((landLeft - pt) / LAND_TICKS, 0.0f, 1.0f);
			base -= 6.0f * k;
		}
		event.setFOV(base);
	}

	@SubscribeEvent
	public static void onRenderHand(RenderHandEvent event) {
		if (showOwnBody()) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
		hidHead = false;
		if (event.getEntity() == null) {
			return;
		}
		if (!(event.getEntity().getVehicle() instanceof NavalLandingPodProjectile)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != event.getEntity() || mc.options == null
				|| mc.options.getCameraType() != CameraType.FIRST_PERSON) {
			return;
		}
		PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
		savedHead = model.head.visible;
		savedHat = model.hat.visible;
		model.head.visible = false;
		model.hat.visible = false;
		hidHead = true;
	}

	@SubscribeEvent
	public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
		if (!hidHead || event.getRenderer() == null) {
			hidHead = false;
			return;
		}
		PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
		model.head.visible = savedHead;
		model.hat.visible = savedHat;
		hidHead = false;
	}

	@SubscribeEvent
	public static void onNameTag(RenderNameTagEvent event) {
		if (!inside() || event.getEntity() == null) {
			return;
		}
		if (event.getEntity().getVehicle() instanceof NavalLandingPodProjectile) {
			event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void hideCrosshair(RenderGuiOverlayEvent.Pre event) {
		if (event.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type()) {
			return;
		}
		if (inside()) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onBlockOverlay(net.minecraftforge.client.event.RenderBlockScreenEffectEvent event) {
		if (event.getPlayer() != null && event.getPlayer().getVehicle() instanceof NavalLandingPodProjectile) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		try {
			releaseCam(Minecraft.getInstance());
		} catch (Throwable ignored) {
		}
	}

	private static void updateForceCam(Minecraft mc) {
		if (mc == null || mc.player == null || mc.options == null) {
			return;
		}
		boolean on = inside();
		if (on) {
			if (!camForced) {
				savedCam = mc.options.getCameraType();
				camForced = true;
				try {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
				} catch (Throwable ignored) {
				}
			}
			return;
		}
		releaseCam(mc);
	}

	private static void releaseCam(Minecraft mc) {
		if (!camForced) {
			lastPodId = -1;
			lastPhase = -1;
			return;
		}
		if (mc != null && mc.options != null) {
			try {
				mc.options.setCameraType(savedCam);
			} catch (Throwable ignored) {
			}
		}
		camForced = false;
		lastPodId = -1;
		lastPhase = -1;
		muzzleLeft = 0;
		landLeft = 0;
		gLoad = 0.0f;
		gRoll = 0.0f;
		impactWarn = false;
	}

	private static void tickState(Minecraft mc) {
		NavalLandingPodProjectile p = pod();
		if (p == null || mc.level == null) {
			impactWarn = false;
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
			return;
		}
		int id = p.getId();
		int ph = phase();
		if (id != lastPodId) {
			lastPodId = id;
			lastPhase = ph;
			lastVel = p.getDeltaMovement();
			muzzleLeft = ph == PHASE_FLY ? MUZZLE_TICKS : 0;
			landLeft = 0;
			LocalPlayer player = mc.player;
			if (player != null) {
				player.setYRot(p.getYRot());
				player.setXRot(-p.getXRot());
			}
		} else if (ph != lastPhase) {
			if (lastPhase == PHASE_TUBE && ph == PHASE_FLY) {
				muzzleLeft = MUZZLE_TICKS;
			}
			if (ph == PHASE_LAND) {
				landLeft = LAND_TICKS;
			}
			lastPhase = ph;
		}
		if (muzzleLeft > 0) {
			muzzleLeft--;
		}
		if (landLeft > 0) {
			landLeft--;
		}

		Vec3 vel = p.getDeltaMovement();
		Vec3 acc = vel.subtract(lastVel);
		lastVel = vel;
		float instG = (float) (acc.length() * 20.0 * 20.0 / 9.81);
		if (ph == PHASE_TUBE || ph == PHASE_LAND) {
			instG = 1.0f;
		} else {
			instG = 1.0f + instG;
		}
		gLoad = Mth.lerp(0.28f, gLoad, Mth.clamp(instG, 0.0f, 12.0f));
		Vec3 fwd = lookVec(p);
		Vec3 right = new Vec3(fwd.z, 0.0, -fwd.x);
		if (right.lengthSqr() > 1.0e-8) {
			right = right.normalize();
			float lat = (float) acc.dot(right) * 180.0f;
			gRoll = Mth.lerp(0.35f, gRoll, Mth.clamp(lat, -ROLL_MAX, ROLL_MAX));
		} else {
			gRoll = Mth.lerp(0.35f, gRoll, 0.0f);
		}

		headingDeg = Mth.wrapDegrees(p.getYRot());
		if (headingDeg < 0.0f) {
			headingDeg += 360.0f;
		}
		altitude = (float) p.getY();
		vsMps = (float) (vel.y * 20.0);
		speedMps = (float) (vel.length() * 20.0);
		impactWarn = false;
		if (ph == PHASE_FLY && vel.y < -0.12 && mc.level.hasChunkAt(p.blockPosition())) {
			int gy = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ());
			float agl = (float) (p.getY() - gy);
			impactWarn = agl < 40.0f && agl > -8.0f;
		}
	}

	private static float rumble(NavalLandingPodProjectile p, float pt) {
		int ph = phase();
		if (ph == PHASE_LAND) {
			if (!p.isLanded()) {
				return 0.08f;
			}
			return landLeft > 0 ? 1.8f * ((landLeft - pt) / LAND_TICKS) : 0.12f;
		}
		if (ph == PHASE_TUBE) {
			return 0.55f;
		}
		return 0.18f + (float) p.getDeltaMovement().length() * 0.55f;
	}

	private static Vec3 lookVec(NavalLandingPodProjectile p) {
		float yaw = p.getYRot() * ((float) Math.PI / 180.0f);
		float pitch = p.getXRot() * ((float) Math.PI / 180.0f);
		float cp = Mth.cos(pitch);
		return new Vec3(Mth.sin(yaw) * cp, Mth.sin(pitch), Mth.cos(yaw) * cp);
	}
}
